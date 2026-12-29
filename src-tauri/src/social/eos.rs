//! The few parts of the Epic Online Services C SDK that Soul uses: an
//! anonymous device login, one lobby per player (their public card), lobby
//! search, and private packets between two players. The SDK wants all calls from one thread, so it gets its own and
//! everything else talks to it through a channel.
//!
//! The structs follow eos_*_types.h of SDK 1.20.

use libloading::Library;
use std::collections::{HashMap, HashSet};
use std::ffi::{c_char, c_void, CStr, CString};
use std::path::{Path, PathBuf};
use std::ptr::null;
use std::sync::mpsc::{channel, Receiver, RecvTimeoutError, Sender};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use tokio::sync::oneshot;

type Ptr = *mut c_void;
type Str = *const c_char;

/// Keys are compiled in from src-tauri/secrets.env, which is never committed.
pub fn configured() -> bool {
    keys().is_some()
}

struct Keys {
    product: CString,
    sandbox: CString,
    deployment: CString,
    client: CString,
    secret: CString,
}

fn keys() -> Option<Keys> {
    let c = |v: Option<&str>| v.filter(|s| !s.is_empty()).and_then(|s| CString::new(s).ok());
    Some(Keys {
        product: c(option_env!("EOS_PRODUCT_ID"))?,
        sandbox: c(option_env!("EOS_SANDBOX_ID"))?,
        deployment: c(option_env!("EOS_DEPLOYMENT_ID"))?,
        client: c(option_env!("EOS_CLIENT_ID"))?,
        secret: c(option_env!("EOS_CLIENT_SECRET"))?,
    })
}

const TOO_MANY_REQUESTS: i32 = 8;
const NOT_FOUND: i32 = 18;
const DUPLICATE: i32 = 24;
const AT_STRING: i32 = 3;
pub const OP_ANY_OF: i32 = 7;
pub const OP_CONTAINS: i32 = 11;
const BUCKET: &CStr = c"soul1";

#[repr(C)]
struct InitOptions {
    v: i32,
    alloc: [Ptr; 3],
    name: Str,
    version: Str,
    reserved: Ptr,
    system: Ptr,
    affinity: Ptr,
}
#[repr(C)]
struct PlatformOptions {
    v: i32,
    reserved: Ptr,
    product: Str,
    sandbox: Str,
    client: Str,
    secret: Str,
    is_server: i32,
    encryption_key: Str,
    country: Str,
    locale: Str,
    deployment: Str,
    flags: u64,
    cache_dir: Str,
    tick_budget_ms: u32,
    rtc: *const c_void,
    integrated: Ptr,
    system: *const c_void,
    timeout: *mut f64,
}
#[repr(C)]
struct Credentials {
    v: i32,
    token: Str,
    kind: i32,
}
#[repr(C)]
struct UserInfo {
    v: i32,
    name: Str,
    nsa: Str,
}
#[repr(C)]
struct LoginOptions {
    v: i32,
    credentials: *const Credentials,
    user: *const UserInfo,
}
/// `{ version, one pointer }`: a dozen option structs look like this.
#[repr(C)]
struct OnePtr {
    v: i32,
    p: *const c_void,
}
#[repr(C)]
struct OneInt {
    v: i32,
    n: u32,
}
#[repr(C)]
struct CreateLobby {
    v: i32,
    user: Ptr,
    max_members: u32,
    permission: i32,
    presence: i32,
    invites: i32,
    bucket: Str,
    no_host_migration: i32,
    rtc: i32,
    rtc_options: *const c_void,
    lobby_id: Str,
    join_by_id: i32,
    rejoin_needs_invite: i32,
    platforms: *const u32,
    platform_count: u32,
    crossplay_opt_out: i32,
    rtc_join: i32,
}
#[repr(C)]
struct UserLobby {
    v: i32,
    user: Ptr,
    lobby: Str,
}
#[repr(C)]
struct AttributeData {
    v: i32,
    key: Str,
    value: Str,
    kind: i32,
}
#[repr(C)]
struct AddAttribute {
    v: i32,
    data: *const AttributeData,
    visibility: i32,
}
#[repr(C)]
struct Attribute {
    v: i32,
    data: *const AttributeData,
    visibility: i32,
}
#[repr(C)]
struct SearchParameter {
    v: i32,
    data: *const AttributeData,
    op: i32,
}
const MAX_PACKET: usize = 1170;
const FORCE_RELAYS: u32 = 2;

#[repr(C)]
struct SocketId {
    v: i32,
    name: [u8; 33],
}
fn socket() -> SocketId {
    let mut name = [0; 33];
    name[..4].copy_from_slice(b"soul");
    SocketId { v: 1, name }
}
#[repr(C)]
struct SendPacket {
    v: i32,
    user: Ptr,
    to: Ptr,
    socket: *const SocketId,
    channel: u8,
    len: u32,
    data: *const u8,
    allow_delay: i32,
    reliability: i32,
    no_auto_accept: i32,
}
#[repr(C)]
struct ReceivePacket {
    v: i32,
    user: Ptr,
    max: u32,
    channel: *const u8,
}
/// Accept, close and the request notification share this start.
#[repr(C)]
struct Peer {
    v: i32,
    user: Ptr,
    other: *const c_void,
    socket: *const SocketId,
}
#[repr(C)]
struct IncomingRequest {
    client_data: *mut Vec<usize>,
    user: Ptr,
    from: Ptr,
    socket: *const SocketId,
}
extern "C" fn on_request(info: *const IncomingRequest) {
    unsafe { (*(*info).client_data).push((*info).from as usize) }
}

/// A private message to or from one player.
pub struct Packet {
    /// EOS user id, vouched for by Epic.
    pub peer: String,
    pub channel: u8,
    pub data: Vec<u8>,
}
pub type OnPacket = Box<dyn Fn(Packet) + Send>;

/// Every completion callback starts like this; what follows depends on the call.
#[repr(C)]
struct Completed {
    rc: i32,
    client_data: *mut Slot,
    a: *mut c_void,
    b: *mut c_void,
}

#[derive(Default)]
struct Slot {
    done: bool,
    rc: i32,
    a: usize,
    b: usize,
    text: String,
}

type Callback = extern "C" fn(*const Completed);

extern "C" fn on_plain(info: *const Completed) {
    unsafe {
        let slot = &mut *(*info).client_data;
        slot.rc = (*info).rc;
        slot.done = true;
    }
}
extern "C" fn on_user(info: *const Completed) {
    unsafe {
        let slot = &mut *(*info).client_data;
        slot.a = (*info).a as usize;
    }
    on_plain(info);
}
extern "C" fn on_login(info: *const Completed) {
    unsafe {
        let slot = &mut *(*info).client_data;
        slot.b = (*info).b as usize;
    }
    on_user(info);
}
extern "C" fn on_lobby(info: *const Completed) {
    unsafe {
        let slot = &mut *(*info).client_data;
        if !(*info).a.is_null() {
            slot.text = CStr::from_ptr((*info).a as Str).to_string_lossy().into_owned();
        }
    }
    on_plain(info);
}

/// One player's lobby as found by a search.
#[derive(Debug, Clone)]
pub struct Card {
    /// The EOS user who owns the lobby. Comes from Epic, not from the player.
    pub owner: String,
    pub attrs: HashMap<String, String>,
}

type Reply<T> = oneshot::Sender<Result<T, String>>;

enum Cmd {
    Login(Reply<String>),
    Publish(Vec<(String, String)>, Reply<()>),
    Search { key: String, value: String, op: i32, want: Vec<&'static str>, reply: Reply<Vec<Card>> },
    Leave(Reply<()>),
    Stop(Reply<()>),
    #[cfg(test)]
    ForgetDevice(Reply<()>),
}

#[derive(Clone)]
pub struct Eos {
    cmds: Sender<Cmd>,
    packets: Sender<Packet>,
    /// Only these players can reach us.
    allowed: Arc<Mutex<HashSet<String>>>,
}

impl Eos {
    pub fn start(dll: PathBuf, cache: PathBuf, on_packet: OnPacket) -> Eos {
        let (tx, rx) = channel();
        let (packets, out) = channel();
        let allowed = Arc::new(Mutex::new(HashSet::new()));
        let allow2 = allowed.clone();
        std::thread::Builder::new()
            .name("eos".into())
            .spawn(move || match Sdk::open(&dll, &cache) {
                Ok(mut sdk) => {
                    sdk.mail = Some(Mail { out, allowed: allow2, on_packet, waiting: Box::default(), listening: false });
                    sdk.run(rx)
                }
                Err(e) => {
                    for cmd in rx {
                        cmd.fail(&e);
                    }
                }
            })
            .expect("eos thread");
        Eos { cmds: tx, packets, allowed }
    }

    pub fn allow(&self, peers: HashSet<String>) {
        *self.allowed.lock().unwrap_or_else(|e| e.into_inner()) = peers;
    }

    /// Up to 1170 bytes, delivered in order.
    pub fn send(&self, packet: Packet) {
        let _ = self.packets.send(packet);
    }

    async fn ask<T>(&self, make: impl FnOnce(Reply<T>) -> Cmd) -> Result<T, String> {
        let (tx, rx) = oneshot::channel();
        self.cmds.send(make(tx)).map_err(|_| "Epic services stopped")?;
        rx.await.map_err(|_| "Epic services stopped".to_string())?
    }

    /// Returns this installation's EOS user id.
    pub async fn login(&self) -> Result<String, String> {
        self.ask(Cmd::Login).await
    }
    pub async fn publish(&self, attrs: Vec<(String, String)>) -> Result<(), String> {
        self.ask(|r| Cmd::Publish(attrs, r)).await
    }
    pub async fn search(&self, key: &str, value: String, op: i32, want: Vec<&'static str>) -> Result<Vec<Card>, String> {
        let key = key.to_string();
        self.ask(|reply| Cmd::Search { key, value, op, want, reply }).await
    }
    /// Go offline now instead of when Epic notices the connection is gone.
    pub async fn leave(&self) -> Result<(), String> {
        self.ask(Cmd::Leave).await
    }
    /// Go offline and shut the SDK down, so its threads don't keep the program open.
    pub async fn stop(&self) -> Result<(), String> {
        self.ask(Cmd::Stop).await
    }
    #[cfg(test)]
    pub async fn forget_device(&self) -> Result<(), String> {
        self.ask(Cmd::ForgetDevice).await
    }
}

impl Cmd {
    fn fail(self, e: &str) {
        let e = e.to_string();
        match self {
            Cmd::Login(r) => drop(r.send(Err(e))),
            Cmd::Publish(_, r) | Cmd::Leave(r) | Cmd::Stop(r) => drop(r.send(Err(e))),
            Cmd::Search { reply, .. } => drop(reply.send(Err(e))),
            #[cfg(test)]
            Cmd::ForgetDevice(r) => drop(r.send(Err(e))),
        }
    }
}

struct Mail {
    out: Receiver<Packet>,
    allowed: Arc<Mutex<HashSet<String>>>,
    on_packet: OnPacket,
    /// Players who want to connect. Boxed: the SDK keeps a pointer to it.
    #[allow(clippy::box_collection)]
    waiting: Box<Vec<usize>>,
    listening: bool,
}

struct Sdk {
    mail: Option<Mail>,
    p2p: Ptr,
    lib: Library,
    platform: Ptr,
    connect: Ptr,
    lobbies: Ptr,
    user: Ptr,
    puid: String,
    logged_in_at: Option<Instant>,
    lobby: Option<CString>,
}

/// Look up an SDK function by name and call it.
macro_rules! sdk {
    ($lib:expr, $name:ident ( $($arg:expr => $ty:ty),* ) -> $ret:ty) => {{
        let f: libloading::Symbol<unsafe extern "C" fn($($ty),*) -> $ret> =
            $lib.get(concat!(stringify!($name), "\0").as_bytes()).map_err(|e| format!("Epic SDK: {e}"))?;
        f($($arg),*)
    }};
}

fn p<T>(v: &T) -> *const c_void {
    v as *const T as *const c_void
}

impl Sdk {
    fn open(dll: &Path, cache: &Path) -> Result<Sdk, String> {
        let keys = keys().ok_or("This build has no online services")?;
        let _ = std::fs::create_dir_all(cache);
        let cache = CString::new(cache.to_string_lossy().as_bytes()).map_err(|e| e.to_string())?;
        unsafe {
            let lib = Library::new(dll).map_err(|e| format!("Couldn't load Epic Online Services: {e}"))?;
            let name = c"Soul Launcher";
            let version = CString::new(env!("CARGO_PKG_VERSION")).unwrap_or_default();
            let init = InitOptions {
                v: 5,
                alloc: [std::ptr::null_mut(); 3],
                name: name.as_ptr(),
                version: version.as_ptr(),
                reserved: std::ptr::null_mut(),
                system: std::ptr::null_mut(),
                affinity: std::ptr::null_mut(),
            };
            let rc = sdk!(lib, EOS_Initialize(p(&init) => *const c_void) -> i32);
            // 15: already initialized, when a test runs two players in one process.
            if rc != 0 && !(cfg!(test) && rc == 15) {
                return Err(format!("Epic Online Services didn't start ({})", name_of(&lib, rc)));
            }
            let options = PlatformOptions {
                v: 15,
                reserved: std::ptr::null_mut(),
                product: keys.product.as_ptr(),
                sandbox: keys.sandbox.as_ptr(),
                client: keys.client.as_ptr(),
                secret: keys.secret.as_ptr(),
                is_server: 0,
                encryption_key: null(),
                country: null(),
                locale: null(),
                deployment: keys.deployment.as_ptr(),
                flags: 0x2, // no Epic overlay
                cache_dir: cache.as_ptr(),
                tick_budget_ms: 0,
                rtc: null(),
                integrated: std::ptr::null_mut(),
                system: null(),
                timeout: std::ptr::null_mut(),
            };
            let platform = sdk!(lib, EOS_Platform_Create(p(&options) => *const c_void) -> Ptr);
            if platform.is_null() {
                return Err("Epic Online Services refused the configuration".into());
            }
            let connect = sdk!(lib, EOS_Platform_GetConnectInterface(platform => Ptr) -> Ptr);
            let lobbies = sdk!(lib, EOS_Platform_GetLobbyInterface(platform => Ptr) -> Ptr);
            let p2p = sdk!(lib, EOS_Platform_GetP2PInterface(platform => Ptr) -> Ptr);
            // Packets go through Epic, so players never learn each other's IP address.
            let relays = OneInt { v: 1, n: FORCE_RELAYS };
            sdk!(lib, EOS_P2P_SetRelayControl(p2p => Ptr, p(&relays) => *const c_void) -> i32);
            Ok(Sdk {
                mail: None,
                p2p,
                lib,
                platform,
                connect,
                lobbies,
                user: std::ptr::null_mut(),
                puid: String::new(),
                logged_in_at: None,
                lobby: None,
            })
        }
    }

    fn run(mut self, rx: Receiver<Cmd>) {
        // The SDK isn't thread-safe; only the live test has two of these.
        #[cfg(test)]
        static TURN: std::sync::Mutex<()> = std::sync::Mutex::new(());
        loop {
            let next = rx.recv_timeout(Duration::from_millis(100));
            #[cfg(test)]
            let _turn = TURN.lock();
            match next {
                Ok(Cmd::Login(r)) => drop(r.send(self.login())),
                Ok(Cmd::Publish(attrs, r)) => drop(r.send(self.publish(&attrs))),
                Ok(Cmd::Search { key, value, op, want, reply }) => {
                    let _ = reply.send(self.search(&key, &value, op, &want));
                }
                Ok(Cmd::Leave(r)) => drop(r.send(self.leave())),
                Ok(Cmd::Stop(r)) => {
                    let _ = self.leave();
                    let _ = r.send(self.shut_down());
                    return;
                }
                #[cfg(test)]
                Ok(Cmd::ForgetDevice(r)) => drop(r.send(self.forget_device())),
                Err(RecvTimeoutError::Timeout) => {
                    let _ = self.tick();
                }
                Err(RecvTimeoutError::Disconnected) => {
                    let _ = self.leave();
                    return;
                }
            }
            // The login is good for an hour; renew it well before that.
            if self.logged_in_at.is_some_and(|t| t.elapsed() > Duration::from_secs(45 * 60)) && self.login().is_err() {
                self.logged_in_at = Some(Instant::now() - Duration::from_secs(44 * 60));
            }
        }
    }

    fn tick(&mut self) -> Result<(), String> {
        unsafe { sdk!(self.lib, EOS_Platform_Tick(self.platform => Ptr) -> ()) };
        if !self.user.is_null() {
            if let Some(mut mail) = self.mail.take() {
                let done = self.deliver(&mut mail);
                self.mail = Some(mail);
                done?;
            }
        }
        Ok(())
    }

    /// Hand over private packets in both directions.
    fn deliver(&mut self, mail: &mut Mail) -> Result<(), String> {
        let socket = socket();
        let allowed = mail.allowed.lock().unwrap_or_else(|e| e.into_inner()).clone();
        unsafe {
            if !mail.listening {
                let options = Peer { v: 1, user: self.user, other: p(&socket), socket: null() };
                let data: *mut Vec<usize> = &mut *mail.waiting;
                let id = sdk!(self.lib, EOS_P2P_AddNotifyPeerConnectionRequest(self.p2p => Ptr, p(&options) => *const c_void, data => *mut Vec<usize>, on_request => extern "C" fn(*const IncomingRequest)) -> u64);
                mail.listening = id != 0;
            }
            let mut still = vec![];
            for from in mail.waiting.drain(..) {
                if self.name_user(from as Ptr).is_ok_and(|n| allowed.contains(&n)) {
                    let options = Peer { v: 1, user: self.user, other: from as _, socket: &socket };
                    sdk!(self.lib, EOS_P2P_AcceptConnection(self.p2p => Ptr, p(&options) => *const c_void) -> i32);
                } else if !still.contains(&from) && still.len() < 64 {
                    // Maybe we just haven't looked them up yet.
                    still.push(from);
                }
            }
            *mail.waiting = still;
            while let Ok(packet) = mail.out.try_recv() {
                if !allowed.contains(&packet.peer) || packet.data.len() > MAX_PACKET {
                    continue;
                }
                let Ok(name) = CString::new(packet.peer) else { continue };
                let to = sdk!(self.lib, EOS_ProductUserId_FromString(name.as_ptr() => Str) -> Ptr);
                let options = SendPacket {
                    v: 3,
                    user: self.user,
                    to,
                    socket: &socket,
                    channel: packet.channel,
                    len: packet.data.len() as u32,
                    data: packet.data.as_ptr(),
                    allow_delay: 1,
                    reliability: 2,
                    no_auto_accept: 0,
                };
                sdk!(self.lib, EOS_P2P_SendPacket(self.p2p => Ptr, p(&options) => *const c_void) -> i32);
            }
            for _ in 0..200 {
                let options = ReceivePacket { v: 2, user: self.user, max: MAX_PACKET as u32, channel: null() as _ };
                let (mut from, mut on, mut channel, mut len): (Ptr, SocketId, u8, u32) = (std::ptr::null_mut(), SocketId { v: 1, name: [0; 33] }, 0, 0);
                let mut data = vec![0u8; MAX_PACKET];
                let rc = sdk!(self.lib, EOS_P2P_ReceivePacket(self.p2p => Ptr, p(&options) => *const c_void, &mut from => *mut Ptr, &mut on => *mut SocketId, &mut channel => *mut u8, data.as_mut_ptr() => *mut u8, &mut len => *mut u32) -> i32);
                if rc != 0 {
                    break;
                }
                data.truncate(len as usize);
                let peer = self.name_user(from)?;
                if allowed.contains(&peer) {
                    (mail.on_packet)(Packet { peer, channel, data });
                }
            }
        }
        Ok(())
    }

    fn error(&self, what: &str, rc: i32) -> String {
        if rc == TOO_MANY_REQUESTS {
            return "Too many requests, trying again soon".into();
        }
        format!("{what} ({})", unsafe { name_of(&self.lib, rc) })
    }

    /// Start an async SDK call and keep the SDK ticking until it answers.
    fn call(&mut self, func: &str, handle: Ptr, options: *const c_void, cb: Callback) -> Result<Slot, String> {
        let slot = Box::into_raw(Box::<Slot>::default());
        unsafe {
            {
                let f: libloading::Symbol<unsafe extern "C" fn(Ptr, *const c_void, *mut Slot, Callback)> =
                    self.lib.get(func.as_bytes()).map_err(|e| format!("Epic SDK: {e}"))?;
                f(handle, options, slot, cb);
            }
            let start = Instant::now();
            // Read through the pointer each time: the callback writes to it.
            while !std::ptr::read_volatile(&raw const (*slot).done) {
                if start.elapsed() > Duration::from_secs(30) {
                    // Leaked on purpose: a late answer would still write to it.
                    return Err("Epic Online Services didn't answer".into());
                }
                self.tick()?;
                std::thread::sleep(Duration::from_millis(15));
            }
            Ok(*Box::from_raw(slot))
        }
    }

    fn login(&mut self) -> Result<String, String> {
        let device = OnePtr { v: 1, p: c"PC".as_ptr() as _ };
        let made = self.call("EOS_Connect_CreateDeviceId", self.connect, p(&device), on_plain)?;
        if made.rc != 0 && made.rc != DUPLICATE {
            return Err(self.error("Couldn't reach Epic Online Services", made.rc));
        }
        let credentials = Credentials { v: 1, token: null(), kind: 10 };
        let user = UserInfo { v: 2, name: c"Soul".as_ptr(), nsa: null() };
        let options = LoginOptions { v: 2, credentials: &credentials, user: &user };
        let mut got = self.call("EOS_Connect_Login", self.connect, p(&options), on_login)?;
        if got.rc != 0 && got.b != 0 {
            let create = OnePtr { v: 1, p: got.b as *const c_void };
            got = self.call("EOS_Connect_CreateUser", self.connect, p(&create), on_user)?;
        }
        if got.rc != 0 {
            return Err(self.error("Couldn't sign in to Epic Online Services", got.rc));
        }
        self.user = got.a as Ptr;
        self.puid = self.name_user(self.user)?;
        self.logged_in_at = Some(Instant::now());
        Ok(self.puid.clone())
    }

    fn name_user(&self, user: Ptr) -> Result<String, String> {
        let mut buf = [0 as c_char; 40];
        let mut len = buf.len() as i32;
        let rc = unsafe {
            sdk!(self.lib, EOS_ProductUserId_ToString(user => Ptr, buf.as_mut_ptr() => *mut c_char, &mut len => *mut i32) -> i32)
        };
        if rc != 0 {
            return Err(self.error("Bad user id", rc));
        }
        Ok(unsafe { CStr::from_ptr(buf.as_ptr()) }.to_string_lossy().into_owned())
    }

    fn publish(&mut self, attrs: &[(String, String)]) -> Result<(), String> {
        if self.user.is_null() {
            return Err("Not signed in".into());
        }
        if self.lobby.is_some() {
            match self.update(attrs) {
                Ok(()) => return Ok(()),
                Err((TOO_MANY_REQUESTS, e)) => return Err(e),
                // The lobby is gone (sleep, network change): open a new one.
                Err(_) => self.lobby = None,
            }
        }
        let options = CreateLobby {
            v: 10,
            user: self.user,
            max_members: 2, // a full lobby doesn't show up in searches
            permission: 0,
            presence: 0,
            invites: 0,
            bucket: BUCKET.as_ptr(),
            no_host_migration: 1,
            rtc: 0,
            rtc_options: null(),
            lobby_id: null(),
            join_by_id: 0,
            rejoin_needs_invite: 0,
            platforms: null(),
            platform_count: 0,
            crossplay_opt_out: 0,
            rtc_join: 0,
        };
        let made = self.call("EOS_Lobby_CreateLobby", self.lobbies, p(&options), on_lobby)?;
        if made.rc != 0 {
            return Err(self.error("Couldn't go online", made.rc));
        }
        self.lobby = CString::new(made.text).ok();
        self.update(attrs).map_err(|(_, e)| e)
    }

    fn update(&mut self, attrs: &[(String, String)]) -> Result<(), (i32, String)> {
        let mut inner = || -> Result<i32, String> {
            let lobby = self.lobby.clone().ok_or("No lobby")?;
            let options = UserLobby { v: 1, user: self.user, lobby: lobby.as_ptr() };
            let mut change: Ptr = std::ptr::null_mut();
            unsafe {
                let rc = sdk!(self.lib, EOS_Lobby_UpdateLobbyModification(self.lobbies => Ptr, p(&options) => *const c_void, &mut change => *mut Ptr) -> i32);
                if rc != 0 {
                    return Ok(rc);
                }
                for (key, value) in attrs {
                    let key = CString::new(key.as_str()).map_err(|e| e.to_string())?;
                    let value = CString::new(value.as_str()).map_err(|e| e.to_string())?;
                    let data = AttributeData { v: 1, key: key.as_ptr(), value: value.as_ptr(), kind: AT_STRING };
                    let add = AddAttribute { v: 2, data: &data, visibility: 0 };
                    let rc = sdk!(self.lib, EOS_LobbyModification_AddAttribute(change => Ptr, p(&add) => *const c_void) -> i32);
                    if rc != 0 {
                        sdk!(self.lib, EOS_LobbyModification_Release(change => Ptr) -> ());
                        return Ok(rc);
                    }
                }
                let update = OnePtr { v: 1, p: change };
                let done = self.call("EOS_Lobby_UpdateLobby", self.lobbies, p(&update), on_lobby);
                sdk!(self.lib, EOS_LobbyModification_Release(change => Ptr) -> ());
                Ok(done?.rc)
            }
        };
        match inner() {
            Ok(0) => Ok(()),
            Ok(rc) => Err((rc, self.error("Couldn't update your profile", rc))),
            Err(e) => Err((-1, e)),
        }
    }

    fn shut_down(&mut self) -> Result<(), String> {
        unsafe {
            let options = Peer { v: 1, user: self.user, other: p(&socket()), socket: null() };
            if !self.user.is_null() {
                sdk!(self.lib, EOS_P2P_CloseConnections(self.p2p => Ptr, p(&options) => *const c_void) -> i32);
            }
            sdk!(self.lib, EOS_Platform_Release(self.platform => Ptr) -> ());
            #[cfg(not(test))] // the live test has a second player
            sdk!(self.lib, EOS_Shutdown() -> i32);
        }
        Ok(())
    }

    fn leave(&mut self) -> Result<(), String> {
        let Some(lobby) = self.lobby.take() else { return Ok(()) };
        let options = UserLobby { v: 1, user: self.user, lobby: lobby.as_ptr() };
        self.call("EOS_Lobby_DestroyLobby", self.lobbies, p(&options), on_lobby).map(|_| ())
    }

    fn search(&mut self, key: &str, value: &str, op: i32, want: &[&str]) -> Result<Vec<Card>, String> {
        if self.user.is_null() {
            return Err("Not signed in".into());
        }
        let key = CString::new(key).map_err(|e| e.to_string())?;
        let value = CString::new(value).map_err(|e| e.to_string())?;
        unsafe {
            let mut search: Ptr = std::ptr::null_mut();
            let options = OneInt { v: 1, n: 100 };
            let rc = sdk!(self.lib, EOS_Lobby_CreateLobbySearch(self.lobbies => Ptr, p(&options) => *const c_void, &mut search => *mut Ptr) -> i32);
            if rc != 0 {
                return Err(self.error("Search failed", rc));
            }
            let found = self.search_with(search, &key, &value, op, want);
            sdk!(self.lib, EOS_LobbySearch_Release(search => Ptr) -> ());
            found
        }
    }

    unsafe fn search_with(&mut self, search: Ptr, key: &CStr, value: &CStr, op: i32, want: &[&str]) -> Result<Vec<Card>, String> {
        let data = AttributeData { v: 1, key: key.as_ptr(), value: value.as_ptr(), kind: AT_STRING };
        let param = SearchParameter { v: 1, data: &data, op };
        let rc = sdk!(self.lib, EOS_LobbySearch_SetParameter(search => Ptr, p(&param) => *const c_void) -> i32);
        if rc != 0 {
            return Err(self.error("Search failed", rc));
        }
        let find = OnePtr { v: 1, p: self.user };
        let done = self.call("EOS_LobbySearch_Find", search, p(&find), on_plain)?;
        if done.rc == NOT_FOUND {
            return Ok(vec![]);
        }
        if done.rc != 0 {
            return Err(self.error("Search failed", done.rc));
        }
        let one = OneInt { v: 1, n: 0 };
        let count = sdk!(self.lib, EOS_LobbySearch_GetSearchResultCount(search => Ptr, p(&one) => *const c_void) -> u32);
        let mut out = Vec::new();
        for n in 0..count {
            let mut details: Ptr = std::ptr::null_mut();
            let at = OneInt { v: 1, n };
            let rc = sdk!(self.lib, EOS_LobbySearch_CopySearchResultByIndex(search => Ptr, p(&at) => *const c_void, &mut details => *mut Ptr) -> i32);
            if rc != 0 {
                continue;
            }
            let owner = sdk!(self.lib, EOS_LobbyDetails_GetLobbyOwner(details => Ptr, p(&one) => *const c_void) -> Ptr);
            let mut attrs = HashMap::new();
            for name in want {
                let c_name = CString::new(*name).map_err(|e| e.to_string())?;
                let by_key = OnePtr { v: 1, p: c_name.as_ptr() as _ };
                let mut attr: *mut Attribute = std::ptr::null_mut();
                let rc = sdk!(self.lib, EOS_LobbyDetails_CopyAttributeByKey(details => Ptr, p(&by_key) => *const c_void, &mut attr => *mut *mut Attribute) -> i32);
                if rc != 0 || attr.is_null() {
                    continue;
                }
                let data = (*attr).data;
                // Another program could store a number here: only read real strings.
                if !data.is_null() && (*data).kind == AT_STRING && !(*data).value.is_null() {
                    attrs.insert(name.to_string(), CStr::from_ptr((*data).value).to_string_lossy().into_owned());
                }
                sdk!(self.lib, EOS_Lobby_Attribute_Release(attr => *mut Attribute) -> ());
            }
            if let Ok(owner) = self.name_user(owner) {
                out.push(Card { owner, attrs });
            }
            sdk!(self.lib, EOS_LobbyDetails_Release(details => Ptr) -> ());
        }
        Ok(out)
    }

    #[cfg(test)]
    fn forget_device(&mut self) -> Result<(), String> {
        let options = OneInt { v: 1, n: 0 };
        self.call("EOS_Connect_DeleteDeviceId", self.connect, p(&options), on_plain).map(|_| ())
    }
}

unsafe fn name_of(lib: &Library, rc: i32) -> String {
    let get = || -> Result<String, String> {
        let s = sdk!(lib, EOS_EResult_ToString(rc => i32) -> Str);
        Ok(CStr::from_ptr(s).to_string_lossy().into_owned())
    };
    get().unwrap_or_else(|_| rc.to_string())
}
