//! Cosmetics, friends and online status.
//!
//! There is no Soul server. Every signed-in launcher shows one public card
//! (an Epic Online Services lobby) and searches for the cards of the players
//! it cares about: friends, and whoever is near in the game. `identity` makes
//! sure a card really belongs to the player it names.

mod bridge;
mod eos;
mod identity;
mod locker;
#[cfg(test)]
mod live;

pub use identity::now_ms;
use identity::{game_uuid, inbox_tag, is_offline, pair_tag, plain_uuid, read_uid, uid, Card, Certificate, Key, Mailbox, OfflineKey, Roots};
use locker::{known_look, Activity, Locker, Person, Played, WHEEL};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::{Duration, Instant};
use tokio::sync::Notify;

const FRIENDS_EVERY: Duration = Duration::from_secs(15);
/// Epic allows about 30 searches a minute: 8 go to friends, the rest here.
const LOOKUP_GAP: Duration = Duration::from_millis(3500);
const CARD_FRESH: Duration = Duration::from_secs(45);
const NO_CARD_FRESH: Duration = Duration::from_secs(75);
const KEEP_ALIVE: Duration = Duration::from_secs(120);
const PUBLISH_GAP: Duration = Duration::from_secs(3);
const INVITE_LASTS_MS: u64 = 3 * 60_000;
const BATCH: usize = 60;
const FIELDS: [&str; 10] = ["d", "d1", "d2", "d3", "d4", "z", "k", "m", "e", "g"];
const NEWS: u8 = 0;
const SPACE: u8 = 1;
const PIECE: usize = 1100;
/// Pieces one message may have.
const MAX_PIECES: usize = 60;

/// The switches in Settings plus the account in use.
#[derive(Clone, Default)]
pub struct Prefs {
    pub account: Option<crate::accounts::Account>,
    pub on: bool,
    pub share_look: bool,
    pub show_online: bool,
    pub accept_requests: bool,
    pub show_others: bool,
    /// Friends see the server, game and scores.
    pub share_activity: bool,
    pub accounts: Vec<crate::accounts::Account>,
}

/// Makes another account the active one and returns what the game needs to play as it.
pub type Switch = Box<dyn Fn(String) -> std::pin::Pin<Box<dyn std::future::Future<Output = Result<Value, String>> + Send>> + Send + Sync>;
/// Puts an official cape, or none, on the Microsoft account with this UUID. Everybody sees those.
pub type OfficialCape = Box<dyn Fn(String, Option<String>) -> std::pin::Pin<Box<dyn std::future::Future<Output = Result<(), String>> + Send>> + Send + Sync>;
type Emit = Box<dyn Fn(&str, Value) + Send + Sync>;

/// What the rest of the launcher provides.
pub struct Host {
    pub root: PathBuf,
    pub http: reqwest::Client,
    pub dll: PathBuf,
    pub prefs: Box<dyn Fn() -> Prefs + Send + Sync>,
    pub emit: Emit,
    pub switch: Switch,
    pub official_cape: OfficialCape,
}

#[derive(Debug, Deserialize)]
#[serde(tag = "do", rename_all = "lowercase")]
pub enum Action {
    Equip { slot: String, id: Option<String> },
    Add { name: String },
    Accept { uuid: String },
    Decline { uuid: String },
    Remove { uuid: String },
    Invite { uuid: String, server: Option<String> },
    /// Follow an invite.
    Join { uuid: String },
    /// Say no to an invite.
    Dismiss { uuid: String },
    Buy { id: String },
    /// Buy it for a friend.
    Gift { uuid: String, id: String },
    /// Look at a gift that arrived.
    Open { n: String },
    /// Send a friend a Space: its name, version and list of mods.
    Share { uuid: String, space: String },
    /// Say no to a Space.
    Refuse { uuid: String },
    Spin,
    /// Only from the game: the answer has the login in it.
    Switch { account: String },
    /// Only from the game: an official cape of the account that plays.
    Official { id: Option<String> },
}

#[derive(Default)]
struct State {
    me: Option<Person>,
    online: bool,
    error: String,
    locker: Locker,
    /// Last known card per player, with the time it was looked up.
    people: HashMap<String, (Instant, Option<Card>)>,
    /// Friends whose card didn't list us, and how many times in a row.
    strikes: HashMap<String, u8>,
    /// Cards of players near us in the game, by the UUID they have there.
    near: HashMap<String, (Instant, Option<Card>)>,
    /// Our own UUID in the game. Offline players have another one than on Soul Online.
    game_uuid: String,
    invites_out: HashMap<String, (String, u64)>,
    /// uuid -> server, time sent
    invites_in: HashMap<String, (String, u64)>,
    invites_no: HashMap<String, u64>,
    /// Spaces friends sent, checked, until they are answered.
    spaces_in: HashMap<String, (String, crate::spaces::ExportedSpace)>,
    /// Online since (ms).
    since: u64,
    games: HashMap<u64, bridge::Game>,
    /// Friends at the last look, and whether they were online.
    online_before: HashMap<String, bool>,
    counted: Option<Instant>,
    saved: Option<Instant>,
}

/// What friends tell each other: activity, and the gifts between the two.
#[derive(Default, Serialize, Deserialize)]
#[serde(default)]
struct News {
    #[serde(flatten)]
    activity: Activity,
    /// (name of the gift, item)
    gifts: Vec<(String, String)>,
    /// Names of the gifts that arrived.
    got: Vec<String>,
}

pub struct Social {
    host: Host,
    state: Mutex<State>,
    wake: Notify,
    mailbox: Mailbox,
    /// (their key, text) -> sealed text
    sealed: Mutex<HashMap<(String, String), String>>,
    eos: Mutex<Option<eos::Eos>>,
    /// News from friends on its way to the main loop.
    post: tokio::sync::mpsc::UnboundedSender<eos::Packet>,
    bridge: Mutex<String>,
}

/// Who an account is on Soul Online: its Minecraft UUID, or for offline
/// accounts with a password the identity made from it.
pub fn identity_of(a: &crate::accounts::Account) -> Option<String> {
    if a.kind == "microsoft" { plain_uuid(&a.uuid) } else { a.soul_id.clone() }
}

/// Turns an offline login into (identity, key). Takes a moment on purpose.
pub fn offline_login(name: &str, password: &str) -> Result<(String, [u8; 32]), String> {
    let seed = identity::offline_seed(name, password)?;
    Ok((OfflineKey::new(&seed)?.id(), seed))
}

fn person_view(p: &Person) -> Value {
    json!({ "uuid": p.uuid, "name": p.name, "uid": uid(&p.uuid), "offline": is_offline(&p.uuid) })
}

pub fn available() -> bool {
    cfg!(windows) && eos::configured()
}

/// Host names and addresses only: this ends up in a connect call.
fn valid_server(s: &str) -> bool {
    (3..=120).contains(&s.len()) && s.contains(['.', ':']) && s.chars().all(|c| c.is_ascii_alphanumeric() || ".-_:".contains(c))
}

/// Everything the main loop remembers between rounds.
#[derive(Default)]
struct Session {
    puid: Option<String>,
    key: Option<Key>,
    roots: Option<Roots>,
    retry_at: Option<Instant>,
    failures: u32,
    published: Option<(Card, Instant)>,
    publish_after: Option<Instant>,
    friends_at: Option<Instant>,
    first_poll_done: bool,
    lookup_at: Option<Instant>,
    search_after: Option<Instant>,
    /// What each friend was told last.
    told: HashMap<String, (String, Instant)>,
    /// Messages that came in more than one piece.
    pieces: HashMap<(String, u8), Vec<u8>>,
}

fn passed(at: Option<Instant>, gap: Duration) -> bool {
    at.is_none_or(|t| t.elapsed() >= gap)
}

impl Social {
    pub fn start(host: Host) -> Arc<Social> {
        let (post, mail) = tokio::sync::mpsc::unbounded_channel();
        let s = Arc::new(Social {
            host,
            state: Mutex::default(),
            wake: Notify::new(),
            mailbox: Mailbox::new(),
            sealed: Mutex::default(),
            eos: Mutex::new(None),
            post,
            bridge: Mutex::default(),
        });
        if available() {
            tauri::async_runtime::spawn(bridge::listen(s.clone()));
            tauri::async_runtime::spawn(s.clone().run(mail));
        }
        s
    }

    fn state(&self) -> MutexGuard<'_, State> {
        self.state.lock().unwrap_or_else(|e| e.into_inner())
    }

    fn eos(&self) -> eos::Eos {
        self.eos
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get_or_insert_with(|| {
                let post = self.post.clone();
                let deliver = move |p: eos::Packet| drop(post.send(p));
                eos::Eos::start(self.host.dll.clone(), self.host.root.join("cache").join("eos"), Box::new(deliver))
            })
            .clone()
    }

    /// Settings changed.
    pub fn wake(&self) {
        self.wake.notify_one();
    }

    /// Environment for a Soul Client game so it can talk to this launcher.
    pub fn game_env(&self) -> Option<(String, String)> {
        let b = self.bridge.lock().unwrap_or_else(|e| e.into_inner()).clone();
        (!b.is_empty()).then(|| ("SOUL_LAUNCHER".into(), b))
    }

    /// Show as offline right away when the launcher closes.
    pub fn close(&self) {
        {
            let mut st = self.state();
            if let Some(uuid) = st.me.as_ref().map(|m| m.uuid.clone()) {
                let _ = st.locker.save(&self.host.root, &uuid);
            }
        }
        let eos = self.eos.lock().unwrap_or_else(|e| e.into_inner()).clone();
        if let Some(eos) = eos {
            tauri::async_runtime::block_on(async {
                let _ = tokio::time::timeout(Duration::from_secs(3), eos.stop()).await;
            });
        }
    }

    // -- what the launcher and the game see --------------------------------

    pub fn view(&self) -> Value {
        let prefs = (self.host.prefs)();
        let st = self.state();
        let phase = if !available() {
            "unavailable"
        } else if prefs.account.is_none() {
            "signedOut"
        } else if !prefs.on {
            "off"
        } else if st.online {
            "online"
        } else if !st.error.is_empty() {
            "error"
        } else {
            "connecting"
        };
        json!({
            "phase": phase,
            "error": st.error,
            "me": st.me.as_ref().map(person_view),
            "look": st.locker.look,
            "minutes": st.locker.seconds / 60,
            "days": st.locker.days,
            "coins": st.locker.coins(),
            "wheel": {
                "ready": st.locker.can_spin(today()),
                "next": (today() + 1) * DAY_MS,
                "last": st.locker.spin,
                "chances": WHEEL.iter().map(|(coins, chance)| json!({ "coins": coins, "chance": chance })).collect::<Vec<_>>(),
            },
            "gifts": st.locker.gifts_in.iter().filter(|g| !g.opened).map(|g| json!({ "n": g.n, "item": g.item, "coins": g.coins, "from": name_of(&st, &g.friend) })).collect::<Vec<_>>(),
            "giving": st.locker.gifts_out.iter().map(|g| json!({ "item": g.item, "to": g.friend })).collect::<Vec<_>>(),
            "recent": st.locker.recent,
            "today": st.locker.today_minutes(today()),
            "since": st.since,
            "unlocked": st.locker.unlocked(),
            "friends": friends_view(&st),
            "requests": st.locker.received.iter().map(person_view).collect::<Vec<_>>(),
            "sent": st.locker.sent.iter().map(person_view).collect::<Vec<_>>(),
            "server": st.games.values().map(|g| g.server.clone()).find(|s| valid_server(s)),
        })
    }

    /// An official cape was put on or taken off.
    pub fn official_cape_changed(&self, on: bool) {
        // Signed out there is nothing that could cover it.
        if !on || self.edit(|st| { st.locker.uncover(); Ok(()) }).is_err() {
            self.changed();
        }
    }

    fn changed(&self) {
        (self.host.emit)("social", self.view());
        bridge::refresh(self);
    }

    fn toast(&self, title: &str, text: &str) {
        (self.host.emit)("social-toast", json!({ "title": title, "text": text }));
    }

    /// Change the locker, save it, tell everybody.
    fn edit<R>(&self, f: impl FnOnce(&mut State) -> Result<R, String>) -> Result<R, String> {
        let out = {
            let mut st = self.state();
            let uuid = st.me.as_ref().map(|m| m.uuid.clone()).ok_or("Turn on Soul Online first")?;
            let out = f(&mut st)?;
            st.locker.save(&self.host.root, &uuid)?;
            out
        };
        self.changed();
        self.wake();
        Ok(out)
    }

    pub async fn act(&self, action: Action) -> Result<String, String> {
        match action {
            Action::Equip { slot, id } => self.edit(|st| st.locker.equip(&slot, id.as_deref())).map(|_| String::new()),
            Action::Buy { id } => self
                .edit(|st| {
                    let item = st.locker.buy(&id)?;
                    // Bought to be worn.
                    st.locker.equip(&item.slot, Some(&id))?;
                    Ok(format!("{} is yours", item.name))
                }),
            Action::Spin => self.edit(|st| {
                let mut bytes = [0u8; 8];
                ring::rand::SecureRandom::fill(&ring::rand::SystemRandom::new(), &mut bytes).map_err(|_| "Try again")?;
                let n = u64::from_le_bytes(bytes);
                let spin = st.locker.spin(today(), (n % 1000) as u32, (n >> 32) as u32)?;
                Ok(match spin.item.and_then(|id| locker::catalog().get(&id)) {
                    Some(item) => format!("You won {}!", item.name),
                    None => format!("You won {} Soul Coins", spin.coins),
                })
            }),
            Action::Gift { uuid, id } => {
                let name = self.friend(&uuid)?;
                self.edit(|st| {
                    let item = st.locker.gift(&id, &uuid, uuid::Uuid::new_v4().simple().to_string(), now_ms())?;
                    let when = if is_online(st, &uuid) { "" } else { " It arrives when you are both online." };
                    Ok(format!("{} is on its way to {name}.{when}", item.name))
                })
            }
            Action::Open { n } => self
                .edit(|st| {
                    let g = st.locker.gifts_in.iter_mut().find(|g| g.n == n).ok_or("That gift is gone")?;
                    g.opened = true;
                    Ok(())
                })
                .map(|_| String::new()),
            Action::Share { uuid, space } => self.share(&uuid, &space).await,
            Action::Refuse { uuid } => {
                self.state().spaces_in.remove(&uuid);
                self.changed();
                Ok(String::new())
            }
            Action::Join { uuid } => {
                let server = self.edit(|st| {
                    let (server, t) = st.invites_in.remove(&uuid).ok_or("That invite is gone")?;
                    st.invites_no.insert(uuid, t);
                    Ok(server)
                })?;
                // An open game goes there itself; without one the launcher starts it.
                let there = bridge::join(&self.state(), &server);
                Ok(if there { "Joining in the open game".into() } else { String::new() })
            }
            Action::Dismiss { uuid } => self
                .edit(|st| {
                    if let Some((_, t)) = st.invites_in.remove(&uuid) {
                        st.invites_no.insert(uuid, t);
                    }
                    Ok(())
                })
                .map(|_| String::new()),
            Action::Switch { .. } | Action::Official { .. } => Err("That only works from the game".into()),
            Action::Add { name } => self.add(name.trim()).await,
            Action::Accept { uuid } => {
                let name = self.edit(|st| {
                    let i = st.locker.received.iter().position(|p| p.uuid == uuid).ok_or("That request is gone")?;
                    if st.locker.friends.len() >= locker::MAX_FRIENDS {
                        return Err("Your friend list is full".into());
                    }
                    let p = st.locker.received.remove(i);
                    let name = p.name.clone();
                    st.locker.add_friend(p);
                    Ok(name)
                })?;
                Ok(format!("{name} is now your friend"))
            }
            Action::Decline { uuid } => self
                .edit(|st| {
                    st.locker.received.retain(|p| p.uuid != uuid);
                    st.locker.declined.retain(|d| *d != uuid);
                    st.locker.declined.push(uuid);
                    let extra = st.locker.declined.len().saturating_sub(200);
                    st.locker.declined.drain(..extra);
                    Ok(())
                })
                .map(|_| String::new()),
            Action::Remove { uuid } => self
                .edit(|st| {
                    st.locker.drop_friend(&uuid);
                    st.locker.sent.retain(|p| p.uuid != uuid);
                    st.invites_in.remove(&uuid);
                    st.spaces_in.remove(&uuid);
                    Ok(())
                })
                .map(|_| String::new()),
            Action::Invite { uuid, server } => self.edit(|st| {
                let friend = st.locker.friends.iter().find(|f| f.uuid == uuid).cloned().ok_or("Not on your friend list")?;
                if !is_online(st, &uuid) {
                    return Err(format!("{} is offline", friend.name));
                }
                let server = server
                    .or_else(|| st.games.values().map(|g| g.server.clone()).find(|s| valid_server(s)))
                    .map(|s| s.trim().to_string())
                    .filter(|s| valid_server(s))
                    .ok_or("Join a server first, or type its address")?;
                st.invites_out.insert(uuid, (server.clone(), now_ms()));
                Ok(format!("Invited {} to {server}", friend.name))
            }),
        }
    }

    fn friend(&self, uuid: &str) -> Result<String, String> {
        let st = self.state();
        st.locker.friends.iter().find(|f| f.uuid == uuid).map(|f| f.name.clone()).ok_or_else(|| "Not on your friend list".into())
    }

    /// Only the list of mods travels. The friend's launcher downloads them
    /// from Modrinth and CurseForge, so no file of ours ends up on their PC.
    async fn share(&self, uuid: &str, space: &str) -> Result<String, String> {
        let name = self.friend(uuid)?;
        let peer = {
            let st = self.state();
            st.people.get(uuid).and_then(|(_, c)| c.as_ref()).filter(|c| !c.s.is_empty()).map(|c| c.p.clone())
        };
        let peer = peer.ok_or_else(|| format!("{name} is offline. Try again when they are online."))?;
        let root = &self.host.root;
        let space = crate::spaces::load_spaces(root).into_iter().find(|s| s.id == space).ok_or("Space not found")?;
        let (shared, left) = crate::spaces::shared(&self.host.http, root, &space).await;
        let data = serde_json::to_vec(&shared).map_err(|e| e.to_string())?;
        self.send(&peer, SPACE, &data).ok_or("This Space has too many mods to send. Use Export and send the file.")?;
        Ok(match left.len() {
            0 => format!("Sent {} to {name}", space.name),
            n => format!("Sent {} to {name}, without {n} files that aren't on Modrinth: {}", space.name, left.join(", ")),
        })
    }

    /// Hands over a Space from a friend, once.
    pub fn take_space(&self, uuid: &str) -> Option<crate::spaces::ExportedSpace> {
        let space = self.state().spaces_in.remove(uuid);
        self.changed();
        space.map(|(_, s)| s)
    }

    /// Cut to pieces that fit in a packet. None if it is too much.
    fn send(&self, peer: &str, channel: u8, text: &[u8]) -> Option<()> {
        let n = text.len().div_ceil(PIECE);
        if n > MAX_PIECES {
            return None;
        }
        let eos = self.eos();
        for (i, piece) in text.chunks(PIECE).enumerate() {
            let data = [&[i as u8, n as u8], piece].concat();
            eos.send(eos::Packet { peer: peer.into(), channel, data });
        }
        Some(())
    }

    /// Add by UID or by Minecraft name.
    async fn add(&self, text: &str) -> Result<String, String> {
        let code = read_uid(text);
        let name = code.as_deref().unwrap_or(text);
        if code.is_none() && text.contains('-') {
            return Err("A UID looks like 7K2F-9QXA-M3TD".into());
        }
        if code.is_none() && !(2..=16).contains(&name.len()) || code.is_none() && !identity::valid_name(name) {
            return Err("Type a UID or a Minecraft name".into());
        }
        let known = {
            let st = self.state();
            st.locker.received.iter().chain(&st.locker.friends).find(|p| if code.is_some() { uid(&p.uuid) == name } else { p.name.eq_ignore_ascii_case(name) }).cloned()
        };
        let person = match known {
            Some(p) => p,
            None if code.is_some() => self.find_uid(name).await?,
            None => self.find_player(name).await?,
        };
        let text = self.edit(|st| {
            let l = &mut st.locker;
            if st.me.as_ref().is_some_and(|m| m.uuid == person.uuid) {
                return Err("That's you".into());
            }
            if l.is_friend(&person.uuid) {
                return Err(format!("{} is already your friend", person.name));
            }
            if l.friends.len() >= locker::MAX_FRIENDS {
                return Err("Your friend list is full".into());
            }
            if l.received.iter().any(|p| p.uuid == person.uuid) {
                l.received.retain(|p| p.uuid != person.uuid);
                let text = format!("{} is now your friend", person.name);
                l.add_friend(person);
                return Ok(text);
            }
            if l.sent.iter().any(|p| p.uuid == person.uuid) {
                return Err(format!("You already asked {}", person.name));
            }
            if l.sent.len() >= locker::MAX_SENT {
                return Err("Too many open requests. Cancel one first.".into());
            }
            let text = format!("Request sent. {} sees it when they're online too.", person.name);
            l.sent.push(person);
            Ok(text)
        })?;
        Ok(text)
    }

    /// Only players who are online can be found by UID: there is no list of everybody.
    async fn find_uid(&self, code: &str) -> Result<Person, String> {
        {
            let st = self.state();
            if st.me.as_ref().is_some_and(|m| uid(&m.uuid) == code) {
                return Err("That's your own UID".into());
            }
            if !st.online {
                return Err("Not connected yet, try again in a moment".into());
            }
        }
        let roots = Roots::fetch(&self.host.http).await?;
        let found = self.eos().search("c", code.to_string(), eos::OP_ANY_OF, FIELDS.to_vec()).await?;
        found
            .iter()
            .filter_map(|c| roots.check(&c.owner, &c.attrs, now_ms()))
            .find(|c| uid(&c.u) == code)
            .map(|c| Person { uuid: c.u, name: c.n })
            .ok_or_else(|| "Nobody with that UID is online. Ask them to open Soul Launcher, then try again.".into())
    }

    /// A card proves the account, not the name on it. Offline names mean
    /// nothing anyway; for Minecraft accounts Mojang knows the real one.
    async fn real_name(&self, card: &Card) -> Option<String> {
        #[cfg(debug_assertions)]
        if testing::dir().is_some() {
            return Some(card.n.clone());
        }
        if is_offline(&card.u) {
            return Some(card.n.clone());
        }
        let r = self.host.http.get(format!("https://sessionserver.mojang.com/session/minecraft/profile/{}", card.u)).send().await.ok()?;
        let v: Value = r.error_for_status().ok()?.json().await.ok()?;
        v["name"].as_str().map(String::from)
    }

    async fn find_player(&self, name: &str) -> Result<Person, String> {
        #[cfg(debug_assertions)]
        if let Some(p) = testing::player(name) {
            return Ok(p);
        }
        let r = self
            .host
            .http
            .get(format!("{}/minecraft/profile/lookup/name/{name}", crate::profile::SERVICES))
            .send()
            .await
            .map_err(|_| "Couldn't reach Mojang")?;
        if r.status().as_u16() == 404 {
            return Err(format!("No Minecraft account is called {name}. Offline players are added by their UID."));
        }
        let v: Value = r.error_for_status().map_err(|_| "Mojang is busy, try again in a minute")?.json().await.map_err(|e| e.to_string())?;
        let uuid = v["id"].as_str().and_then(plain_uuid).ok_or("Mojang sent an unreadable answer")?;
        Ok(Person { uuid, name: v["name"].as_str().unwrap_or(name).to_string() })
    }

    // -- the loop ------------------------------------------------------------

    async fn run(self: Arc<Self>, mut mail: tokio::sync::mpsc::UnboundedReceiver<eos::Packet>) {
        let mut s = Session::default();
        loop {
            tokio::select! {
                _ = tokio::time::sleep(Duration::from_secs(1)) => {}
                _ = self.wake.notified() => {}
                Some(p) = mail.recv() => {
                    self.news(&mut s, p);
                    continue;
                }
            }
            let prefs = (self.host.prefs)();
            let who = prefs.account.as_ref().filter(|_| prefs.on).and_then(|a| Some(Person { uuid: identity_of(a)?, name: a.username.clone() }));
            if who != self.state().me {
                let game = prefs.account.as_ref().and_then(|a| plain_uuid(&a.uuid)).unwrap_or_default();
                self.switch(&mut s, who.clone(), game, prefs.accept_requests).await;
            }
            let (Some(me), Some(account)) = (who, prefs.account.as_ref()) else { continue };
            if let Err(e) = self.round(&mut s, &prefs, &me, account).await {
                let quiet = s.puid.is_some();
                s.failures = (s.failures + 1).min(6);
                let wait = Duration::from_secs(5 << s.failures.min(4));
                if quiet {
                    // Still signed in: Epic is busy or the network hiccuped.
                    s.search_after = Some(Instant::now() + wait);
                    s.publish_after = Some(Instant::now() + Duration::from_secs(10));
                } else {
                    s.retry_at = Some(Instant::now() + wait);
                }
                if !quiet || s.failures >= 4 {
                    self.set_online(false, &e);
                    s.puid = None;
                }
            }
        }
    }

    fn set_online(&self, online: bool, error: &str) {
        {
            let mut st = self.state();
            if st.online == online && st.error == error {
                return;
            }
            if online && !st.online {
                st.since = now_ms();
            }
            st.online = online;
            st.error = error.into();
            if !online {
                st.people.clear();
                st.near.clear();
            }
        }
        self.changed();
    }

    /// Another account, or the feature was switched on or off.
    async fn switch(&self, s: &mut Session, who: Option<Person>, game_uuid: String, accept: bool) {
        if s.puid.is_some() {
            let _ = self.eos().leave().await;
        }
        *s = Session::default();
        let mut news = vec![];
        {
            let mut st = self.state();
            if let Some(old) = st.me.take() {
                let _ = st.locker.save(&self.host.root, &old.uuid);
            }
            let games = std::mem::take(&mut st.games);
            *st = State { games, game_uuid, ..State::default() };
            if let Some(me) = who {
                match Locker::load(&self.host.root, &me.uuid) {
                    Ok(mut l) => {
                        news = at_home(&self.host.root, &me, &mut l, accept);
                        if !news.is_empty() {
                            let _ = l.save(&self.host.root, &me.uuid);
                        }
                        st.locker = l;
                        st.me = Some(me);
                    }
                    Err(e) => st.error = e,
                }
            }
        }
        for (a, b) in &news {
            self.toast(a, b);
        }
        self.changed();
    }

    async fn round(&self, s: &mut Session, prefs: &Prefs, me: &Person, account: &crate::accounts::Account) -> Result<(), String> {
        if self.state().me.is_none() {
            return Ok(());
        }
        if s.puid.is_none() && s.retry_at.is_some_and(|t| Instant::now() < t) {
            return Ok(());
        }
        // Mojang certificates last two days and are renewed after a day and a half.
        if s.key.as_ref().is_none_or(|k| now_ms() >= k.refresh_at()) {
            s.key = Some(if let Some(id) = account.soul_id.as_ref().filter(|_| account.kind == "offline") {
                let seed = crate::accounts::load_offline_key(id).ok_or("The saved login is gone. Remove this account and add it again with your password.")?;
                Key::Offline(OfflineKey::new(&seed)?)
            } else {
            let fresh = crate::accounts::fresh(&self.host.http, &self.host.root, &account.id).await?;
            let token = fresh.access_token.unwrap_or_default();
                Key::Mojang(Certificate::fetch(&self.host.http, &me.uuid, &token).await?)
            });
            s.roots = Some(Roots::fetch(&self.host.http).await?);
        }
        let eos = self.eos();
        if s.puid.is_none() {
            s.puid = Some(eos.login().await?);
        }
        let (Some(puid), Some(key), Some(roots)) = (&s.puid, &s.key, &s.roots) else { return Ok(()) };

        // 1. our own card, when something on it changed
        let card = self.card(prefs, me, puid);
        let due = match &s.published {
            Some((old, at)) => {
                (Card { t: 0, ..old.clone() } != card && at.elapsed() >= PUBLISH_GAP) || at.elapsed() >= KEEP_ALIVE
            }
            None => true,
        };
        if due && s.publish_after.is_none_or(|t| Instant::now() >= t) {
            let card = Card { t: now_ms(), ..card };
            let mut attrs = key.seal(&card)?;
            attrs.push(("c".into(), uid(&me.uuid)));
            attrs.push(("w".into(), game_uuid(&card)));
            attrs.push(("u".into(), me.uuid.clone()));
            // An empty value isn't stored, so the old requests would stay.
            attrs.push(("r".into(), if card.r.is_empty() { "-".into() } else { card.r.join(",") }));
            eos.publish(attrs).await?;
            s.published = Some((card, Instant::now()));
            s.failures = 0;
            self.set_online(true, "");
        }
        if s.search_after.is_some_and(|t| Instant::now() < t) {
            return Ok(());
        }

        // 2. friends and requests
        if passed(s.friends_at, FRIENDS_EVERY) {
            s.friends_at = Some(Instant::now());
            let ids: Vec<String> = {
                let st = self.state();
                st.locker.friends.iter().chain(&st.locker.sent).map(|p| p.uuid.clone()).collect()
            };
            for ids in ids.chunks(BATCH) {
                self.look_up(&eos, roots, ids).await?;
            }
            let asked = eos.search("r", inbox_tag(&me.uuid), eos::OP_CONTAINS, FIELDS.to_vec()).await?;
            let mut cards = Vec::new();
            for mut card in asked.iter().filter_map(|c| roots.check(&c.owner, &c.attrs, now_ms())) {
                let new = {
                    let l = &self.state().locker;
                    !l.is_friend(&card.u) && !l.declined.contains(&card.u) && !l.received.iter().any(|p| p.uuid == card.u)
                };
                if new {
                    let Some(name) = self.real_name(&card).await else { continue };
                    card.n = name;
                }
                cards.push(card);
            }
            self.meet(me, prefs, cards, s.first_poll_done);
            s.first_poll_done = true;
            s.failures = 0;
        }

        self.tell(&mut s.told, prefs, &eos);

        // 3. players near us in the game
        if prefs.show_others && passed(s.lookup_at, LOOKUP_GAP) {
            let ids: Vec<String> = {
                let st = self.state();
                let mut seen = HashSet::new();
                st.games
                    .values()
                    .flat_map(|g| &g.players)
                    .filter(|u| **u != st.game_uuid && seen.insert(u.as_str()))
                    .filter(|u| match st.near.get(*u) {
                        Some((at, card)) => at.elapsed() >= if card.is_some() { CARD_FRESH } else { NO_CARD_FRESH },
                        None => true,
                    })
                    .take(BATCH)
                    .cloned()
                    .collect()
            };
            if !ids.is_empty() {
                s.lookup_at = Some(Instant::now());
                self.look_around(&eos, roots, &ids).await?;
                bridge::refresh(self);
            }
        }
        Ok(())
    }

    /// Friends who are online hear privately what we play. Strangers can't ask.
    fn tell(&self, told: &mut HashMap<String, (String, Instant)>, prefs: &Prefs, eos: &eos::Eos) {
        let friends: Vec<(String, bool, String)> = {
            let mut st = self.state();
            let now = now_ms();
            let mut mine = Activity::default();
            if prefs.share_activity && prefs.show_online {
                mine = Activity { on: st.since, today: st.locker.today_minutes(today()), recent: st.locker.recent.clone(), ..mine };
                if let Some(g) = st.games.values().find(|g| g.uuid == st.game_uuid) {
                    mine = Activity { server: g.server.clone(), game: g.game.clone(), map: g.map.clone(), lines: g.lines.clone(), since: g.since, ..mine };
                }
            }
            let mut friends = vec![];
            for f in st.locker.friends.clone() {
                let Some((_, Some(c))) = st.people.get(&f.uuid) else { continue };
                let (peer, here) = (c.p.clone(), !c.s.is_empty());
                if here {
                    st.locker.news.entry(f.uuid.clone()).or_default().seen = now;
                }
                let news = News {
                    activity: mine.clone(),
                    gifts: st.locker.gifts_out.iter().filter(|g| g.friend == f.uuid).take(5).map(|g| (g.n.clone(), g.item.clone())).collect(),
                    got: st.locker.gifts_in.iter().rev().filter(|g| g.friend == f.uuid).take(10).map(|g| g.n.clone()).collect(),
                };
                friends.push((peer, !news.gifts.is_empty(), serde_json::to_string(&news).unwrap_or_default()));
            }
            self.allow(&st, eos);
            friends
        };
        // Whoever left hears everything again when they are back.
        told.retain(|peer, _| friends.iter().any(|(p, ..)| p == peer));
        for (peer, gifts, news) in friends {
            // A gift is offered until the other side says it has it.
            let again = |at: &Instant| gifts && at.elapsed() >= Duration::from_secs(60);
            if told.get(&peer).is_some_and(|(old, at)| *old == news && !again(at) || at.elapsed() < Duration::from_secs(5)) {
                continue;
            }
            let _ = self.send(&peer, NEWS, news.as_bytes());
            told.insert(peer, (news, Instant::now()));
        }
    }

    /// Who may send us packets: friends.
    fn allow(&self, st: &State, eos: &eos::Eos) {
        let friends = st.locker.friends.iter().filter_map(|f| Some(st.people.get(&f.uuid)?.1.as_ref()?.p.clone()));
        eos.allow(friends.collect());
    }

    /// A piece of a message arrived. Epic vouches for the sender.
    fn news(&self, s: &mut Session, p: eos::Packet) {
        let [i, n, piece @ ..] = &p.data[..] else { return };
        if *n as usize > MAX_PIECES || i >= n || p.channel > SPACE {
            return;
        }
        let key = (p.peer.clone(), p.channel);
        let text = s.pieces.entry(key.clone()).or_default();
        if *i == 0 {
            text.clear();
        }
        text.extend(piece);
        // Pieces come in order; only a broken sender has more than it said.
        if text.len() > MAX_PIECES * PIECE {
            s.pieces.remove(&key);
            return;
        }
        if i + 1 < *n {
            return;
        }
        let text = s.pieces.remove(&key).unwrap_or_default();
        let from = {
            let st = self.state();
            st.locker.friends.iter().find(|f| matches!(st.people.get(&f.uuid), Some((_, Some(c))) if c.p == p.peer)).cloned()
        };
        let Some(from) = from else { return };
        if p.channel == SPACE {
            self.space_arrived(from, &text);
        } else {
            self.news_arrived(from, &text);
        }
    }

    fn space_arrived(&self, from: Person, text: &[u8]) {
        let Some(space) = std::str::from_utf8(text).ok().and_then(|t| crate::spaces::validate_import(t).ok()) else { return };
        let name = space.name.clone();
        // One per friend: a second one takes its place without a new notification.
        let first = self.state().spaces_in.insert(from.uuid, (uuid::Uuid::new_v4().to_string(), space)).is_none();
        if first {
            self.toast(&format!("{} shares a Space with you", from.name), &name);
        }
        self.changed();
    }

    fn news_arrived(&self, from: Person, text: &[u8]) {
        let Ok(news) = serde_json::from_slice::<News>(text) else { return };
        let mut toasts = vec![];
        {
            let mut guard = self.state();
            let st = &mut *guard;
            st.locker.news.insert(from.uuid.clone(), Activity { seen: now_ms(), ..news.activity.tidy() });
            for (n, item) in news.gifts.iter().take(5) {
                if st.locker.receive(n, item, &from.uuid, now_ms()) {
                    toasts.push((format!("{} sent you a gift", from.name), "Open it in Soul Launcher".to_string()));
                }
            }
            st.locker.gifts_out.retain(|g| {
                let arrived = g.friend == from.uuid && news.got.contains(&g.n);
                if arrived {
                    let item = locker::catalog().get(&g.item).map_or("your gift", |i| i.name.as_str());
                    toasts.push((format!("{} has your gift", from.name), item.to_string()));
                }
                !arrived
            });
            if !toasts.is_empty() {
                if let Some(me) = st.me.as_ref().map(|m| m.uuid.clone()) {
                    let _ = st.locker.save(&self.host.root, &me);
                }
            }
        }
        for (a, b) in &toasts {
            self.toast(a, b);
        }
        if !toasts.is_empty() {
            self.wake(); // tell the other side right away
        }
        self.changed();
    }

    fn card(&self, prefs: &Prefs, me: &Person, puid: &str) -> Card {
        let mut st = self.state();
        let now = now_ms();
        st.invites_out.retain(|_, (_, t)| now < *t + INVITE_LASTS_MS);
        let mut f: Vec<String> = st.locker.friends.iter().map(|p| pair_tag(&me.uuid, &p.uuid)).collect();
        f.sort();
        let invites = st
            .invites_out
            .iter()
            .filter_map(|(uuid, (server, t))| {
                let theirs = st.people.get(uuid)?.1.as_ref()?.x.clone();
                Some((pair_tag(&me.uuid, uuid), (theirs, json!({ "a": server, "t": t }).to_string())))
            })
            .collect();
        let status = match (prefs.show_online, st.games.is_empty()) {
            (false, _) => "",
            (true, true) => "launcher",
            (true, false) => "game",
        };
        Card {
            p: puid.into(),
            u: me.uuid.clone(),
            n: me.name.clone(),
            t: 0,
            s: status.into(),
            l: if prefs.share_look { st.locker.look.clone() } else { HashMap::new() },
            x: self.mailbox.public.clone(),
            f,
            r: st.locker.sent.iter().map(|p| inbox_tag(&p.uuid)).collect(),
            i: self.seal_invites(invites),
        }
    }

    /// The same invite must seal to the same text, or the card would look
    /// changed on every round.
    fn seal_invites(&self, open: HashMap<String, (String, String)>) -> HashMap<String, String> {
        let mut done = self.sealed.lock().unwrap_or_else(|e| e.into_inner());
        done.retain(|k, _| open.values().any(|v| v == k));
        open.into_iter()
            .filter_map(|(tag, key)| {
                if !done.contains_key(&key) {
                    done.insert(key.clone(), self.mailbox.seal(&key.0, &key.1)?);
                }
                Some((tag, done[&key].clone()))
            })
            .collect()
    }

    async fn look_around(&self, eos: &eos::Eos, roots: &Roots, ids: &[String]) -> Result<(), String> {
        let found = eos.search("w", ids.join(";"), eos::OP_ANY_OF, FIELDS.to_vec()).await?;
        let mut cards: HashMap<String, Card> = HashMap::new();
        for card in found.iter().filter_map(|c| roots.check(&c.owner, &c.attrs, now_ms())) {
            let id = game_uuid(&card);
            if cards.get(&id).is_none_or(|old| old.t < card.t) {
                cards.insert(id, card);
            }
        }
        let mut st = self.state();
        st.near.retain(|_, (at, _)| at.elapsed() < Duration::from_secs(600));
        for id in ids {
            st.near.insert(id.clone(), (Instant::now(), cards.remove(id)));
        }
        Ok(())
    }

    async fn look_up(&self, eos: &eos::Eos, roots: &Roots, ids: &[String]) -> Result<(), String> {
        let found = eos.search("u", ids.join(";"), eos::OP_ANY_OF, FIELDS.to_vec()).await?;
        let mut cards: HashMap<String, Card> = HashMap::new();
        for c in &found {
            let Some(card) = roots.check(&c.owner, &c.attrs, now_ms()) else { continue };
            // Right after a restart the old card can still be there.
            if cards.get(&card.u).is_none_or(|old| old.t < card.t) {
                cards.insert(card.u.clone(), card);
            }
        }
        let mut st = self.state();
        st.people.retain(|_, (at, _)| at.elapsed() < Duration::from_secs(600));
        for id in ids {
            let card = cards.remove(id);
            st.people.insert(id.clone(), (Instant::now(), card));
        }
        Ok(())
    }

    /// Everything that can follow from fresh cards: accepted requests, ended
    /// friendships, new requests, invites, friends coming online.
    fn meet(&self, me: &Person, prefs: &Prefs, asked: Vec<Card>, announce: bool) {
        let mut toasts: Vec<(String, String)> = Vec::new();
        {
            let mut guard = self.state();
            let st = &mut *guard;
            let my_inbox = inbox_tag(&me.uuid);
            let before = std::mem::take(&mut st.online_before);
            let now = now_ms();

            for p in st.locker.sent.clone() {
                let Some((_, Some(card))) = st.people.get(&p.uuid) else { continue };
                if card.f.contains(&pair_tag(&me.uuid, &p.uuid)) {
                    toasts.push((format!("{} accepted", card.n), "You are friends now".into()));
                    st.locker.add_friend(Person { uuid: p.uuid, name: card.n.clone() });
                }
            }
            for i in 0..st.locker.friends.len() {
                let uuid = st.locker.friends[i].uuid.clone();
                st.online_before.insert(uuid.clone(), is_online(st, &uuid));
                let Some((_, Some(card))) = st.people.get(&uuid) else { continue };
                st.locker.friends[i].name = card.n.clone();
                let tag = pair_tag(&me.uuid, &uuid);
                if card.f.contains(&tag) || card.r.contains(&my_inbox) {
                    st.strikes.remove(&uuid);
                } else {
                    *st.strikes.entry(uuid.clone()).or_default() += 1;
                }
                if announce && !card.s.is_empty() && before.get(&uuid) == Some(&false) {
                    toasts.push((format!("{} is online", card.n), String::new()));
                }
                let invite = card.i.get(&tag).and_then(|sealed| self.mailbox.open(&card.x, sealed));
                if let Some(v) = invite.and_then(|t| serde_json::from_str::<Value>(&t).ok()) {
                    let (server, t) = (v["a"].as_str().unwrap_or(""), v["t"].as_u64().unwrap_or(0));
                    let new = st.invites_in.get(&uuid).is_none_or(|(_, old)| *old != t) && st.invites_no.get(&uuid) != Some(&t);
                    // Clocks can differ a little between two computers.
                    if new && valid_server(server) && now < t.saturating_add(2 * INVITE_LASTS_MS) {
                        st.invites_in.insert(uuid.clone(), (server.into(), t));
                        toasts.push((format!("{} invited you", card.n), server.into()));
                    }
                } else {
                    st.invites_in.remove(&uuid);
                }
            }
            // Twice in a row, so a card that is just being updated doesn't count.
            let gone: Vec<String> = st.strikes.iter().filter(|(_, n)| **n >= 2).map(|(u, _)| u.clone()).collect();
            for uuid in gone {
                st.strikes.remove(&uuid);
                st.locker.drop_friend(&uuid);
                st.spaces_in.remove(&uuid);
            }

            for card in asked {
                let p = Person { uuid: card.u.clone(), name: card.n.clone() };
                if !card.r.contains(&my_inbox) || p.uuid == me.uuid || st.locker.is_friend(&p.uuid) {
                    continue;
                }
                if st.locker.sent.iter().any(|s| s.uuid == p.uuid) {
                    toasts.push((format!("{} accepted", p.name), "You are friends now".into()));
                    st.locker.add_friend(p);
                } else if prefs.accept_requests
                    && !st.locker.declined.contains(&p.uuid)
                    && !st.locker.received.iter().any(|r| r.uuid == p.uuid)
                    && st.locker.received.len() < 50
                {
                    toasts.push((format!("{} wants to be friends", p.name), "Answer in Friends".into()));
                    st.locker.received.push(p);
                }
            }
            let _ = st.locker.save(&self.host.root, &me.uuid);
        }
        for (a, b) in toasts {
            self.toast(&a, &b);
        }
        self.changed();
    }

    /// The game reported in. Time counts only while somebody is really playing.
    fn beat(&self, game: u64, active: bool) {
        let earned = {
            let mut guard = self.state();
            let st = &mut *guard;
            let mine = st.me.is_some() && st.games.get(&game).is_some_and(|g| g.uuid == st.game_uuid);
            if !active || !mine {
                st.counted = None;
                return;
            }
            // Two games at once still count once: the clock is shared.
            let last = *st.counted.get_or_insert_with(Instant::now);
            let whole = last.elapsed().as_secs();
            if whole == 0 {
                return;
            }
            st.counted = Some(if whole > 15 { Instant::now() } else { last + Duration::from_secs(whole) });
            let before = st.locker.coins();
            st.locker.played(whole.min(15), today());
            if passed(st.saved, Duration::from_secs(60)) {
                st.saved = Some(Instant::now());
                let uuid = st.me.as_ref().map(|m| m.uuid.clone()).unwrap_or_default();
                let _ = st.locker.save(&self.host.root, &uuid);
            }
            st.locker.coins() != before
        };
        if earned {
            self.changed();
        }
    }
}

/// Accounts on this PC are never online together, so requests and gifts
/// between them are handed over when the account changes.
fn at_home(root: &std::path::Path, me: &Person, l: &mut Locker, accept: bool) -> Vec<(String, String)> {
    let mut toasts = vec![];
    for a in crate::accounts::load_accounts(&root.to_path_buf()) {
        let Some(uuid) = identity_of(&a).filter(|u| *u != me.uuid) else { continue };
        let Ok(other) = Locker::load(root, &uuid) else { continue };
        let has = |list: &[Person], id: &str| list.iter().any(|p| p.uuid == id);
        let p = Person { uuid, name: a.username.clone() };
        if l.is_friend(&p.uuid) {
            for g in other.gifts_out.iter().filter(|g| g.friend == me.uuid) {
                if l.receive(&g.n, &g.item, &p.uuid, now_ms()) {
                    toasts.push((format!("{} sent you a gift", p.name), "Open it in Soul Launcher".into()));
                }
            }
            l.gifts_out.retain(|g| {
                let arrived = g.friend == p.uuid && other.gifts_in.iter().any(|o| o.n == g.n);
                if arrived {
                    let item = locker::catalog().get(&g.item).map_or("your gift", |i| i.name.as_str());
                    toasts.push((format!("{} has your gift", p.name), item.to_string()));
                }
                !arrived
            });
        }
        if !accept {
            continue;
        }
        let asked_me = has(&other.sent, &me.uuid);
        if has(&l.sent, &p.uuid) && (asked_me || other.is_friend(&me.uuid)) {
            toasts.push((format!("{} accepted", p.name), "You are friends now".into()));
            l.add_friend(p);
        } else if asked_me && !l.is_friend(&p.uuid) && !has(&l.received, &p.uuid) && !l.declined.contains(&p.uuid) {
            toasts.push((format!("{} wants to be friends", p.name), "Answer in Friends".into()));
            l.received.push(p);
        }
    }
    toasts
}

const DAY_MS: u64 = 86_400_000;
fn today() -> u64 {
    now_ms() / DAY_MS
}

fn name_of(st: &State, uuid: &str) -> String {
    st.locker.friends.iter().find(|f| f.uuid == uuid).map_or("A friend".into(), |f| f.name.clone())
}

fn is_online(st: &State, uuid: &str) -> bool {
    matches!(st.people.get(uuid), Some((_, Some(c))) if !c.s.is_empty())
}

fn friends_view(st: &State) -> Vec<Value> {
    let mut list: Vec<Value> = st
        .locker
        .friends
        .iter()
        .map(|f| {
            let card = st.people.get(&f.uuid).and_then(|(_, c)| c.as_ref());
            json!({
                "uuid": f.uuid,
                "name": f.name,
                "uid": uid(&f.uuid),
                "offline": is_offline(&f.uuid),
                "status": card.map(|c| c.s.as_str()).unwrap_or(""),
                "look": card.map(|c| known_look(&c.l)).unwrap_or_default(),
                "invite": st.invites_in.get(&f.uuid).map(|(s, _)| s),
                "news": st.locker.news.get(&f.uuid),
                "space": st.spaces_in.get(&f.uuid).map(|(n, s)| json!({
                    "n": n, "name": s.name, "mcVersion": s.mc_version, "loader": s.loader, "soul": s.soul,
                    "mods": s.mods.iter().map(|m| m.title.as_str()).collect::<Vec<_>>(),
                })),
            })
        })
        .collect();
    list.sort_by_key(|f| (f["status"] == "", f["name"].as_str().unwrap_or("").to_lowercase()));
    list
}

/// Stand-ins for Mojang, so two launchers can be tested on one PC without
/// real accounts. Not compiled into release builds.
#[cfg(debug_assertions)]
pub mod testing {
    use super::Person;
    use std::path::PathBuf;

    pub fn dir() -> Option<PathBuf> {
        std::env::var_os("SOUL_TEST_IDENTITY").map(PathBuf::from)
    }
    pub fn root_key() -> Option<Vec<u8>> {
        std::fs::read(dir()?.join("root.pub.der")).ok()
    }
    pub fn certificate(uuid: &str) -> Option<serde_json::Value> {
        serde_json::from_str(&std::fs::read_to_string(dir()?.join(format!("{uuid}.json"))).ok()?).ok()
    }
    pub fn player(name: &str) -> Option<Person> {
        dir()?;
        let uuid = match name.to_lowercase().as_str() {
            "alice" => "aaaaaaaa11114111a111aaaaaaaaaaaa",
            "bobby" => "bbbbbbbb11114111a111bbbbbbbbbbbb",
            _ => return None,
        };
        Some(Person { uuid: uuid.into(), name: name.into() })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn two_accounts_on_one_pc_can_be_friends() {
        let root = std::env::temp_dir().join(format!("soul-home-{}", uuid::Uuid::new_v4()));
        let mut people = vec![];
        for (n, name) in ["One", "Two"].iter().enumerate() {
            let uuid = format!("{:08x}111141118111{:012x}", n + 1, 0);
            crate::accounts::modify_accounts(&root, |all| {
                all.push(crate::accounts::Account { id: name.to_string(), username: name.to_string(), uuid: uuid.clone(), kind: "microsoft".into(), access_token: None, xuid: None, soul_id: None });
                Ok(())
            })
            .unwrap();
            people.push(Person { uuid, name: name.to_string() });
        }
        let (one, two) = (&people[0], &people[1]);

        let mut l = Locker::default();
        l.sent.push(two.clone());
        l.save(&root, &one.uuid).unwrap();
        // The other account gets the request once...
        let mut l = Locker::default();
        assert_eq!(at_home(&root, two, &mut l, true).len(), 1);
        assert_eq!(l.received[0].uuid, one.uuid);
        assert!(at_home(&root, two, &mut l, true).is_empty());
        // ...accepts, and the first one finds a friend.
        l.add_friend(one.clone());
        l.save(&root, &two.uuid).unwrap();
        let mut l = Locker::load(&root, &one.uuid).unwrap();
        assert_eq!(at_home(&root, one, &mut l, true)[0].0, "Two accepted");
        assert!(l.is_friend(&two.uuid) && l.sent.is_empty());

        // A gift changes hands the same way, once, and the giver hears about it.
        let gift = locker::catalog().values().filter(|i| i.price > 0 && !i.wheel).min_by_key(|i| i.price).unwrap();
        l.seconds = gift.price * 360;
        l.gift(&gift.id, &two.uuid, "g1".into(), 1).unwrap();
        l.save(&root, &one.uuid).unwrap();
        let mut l = Locker::load(&root, &two.uuid).unwrap();
        assert_eq!(at_home(&root, two, &mut l, false)[0].0, "One sent you a gift");
        assert!(l.owns(&gift.id) && at_home(&root, two, &mut l, false).is_empty());
        l.save(&root, &two.uuid).unwrap();
        let mut l = Locker::load(&root, &one.uuid).unwrap();
        assert_eq!(at_home(&root, one, &mut l, false)[0].0, "Two has your gift");
        assert!(l.gifts_out.is_empty());

        // Both asked: friends at once.
        for (a, b) in [(one, two), (two, one)] {
            let mut l = Locker::default();
            l.sent.push(b.clone());
            l.save(&root, &a.uuid).unwrap();
        }
        let mut l = Locker::load(&root, &two.uuid).unwrap();
        at_home(&root, two, &mut l, true);
        assert!(l.is_friend(&one.uuid));
        let _ = std::fs::remove_dir_all(&root);
    }
}
