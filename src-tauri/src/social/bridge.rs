//! The line between a running Soul Client game and the launcher: one JSON
//! object per line over a local socket. The game proves itself with a random
//! word it gets when the launcher starts it. It never sees any keys.

use super::{game_uuid, known_look, now_ms, plain_uuid, today, Action, Activity, Played, Social, State};
use serde::Deserialize;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::mpsc::{unbounded_channel, UnboundedSender};

const MAX_LINE: u64 = 32 * 1024;
const MAX_PLAYERS: usize = 200;

pub struct Game {
    out: UnboundedSender<String>,
    pub uuid: String,
    pub players: Vec<String>,
    pub server: String,
    pub game: String,
    pub map: String,
    pub lines: Vec<String>,
    /// In this game since (ms).
    pub since: u64,
    last: String,
}

#[derive(Deserialize)]
struct Beat {
    active: bool,
    #[serde(default)]
    server: String,
    #[serde(default)]
    players: Vec<String>,
    #[serde(default)]
    game: String,
    #[serde(default)]
    map: String,
    #[serde(default)]
    lines: Vec<String>,
}

pub async fn listen(social: Arc<Social>) {
    let Ok(listener) = TcpListener::bind(("127.0.0.1", 0)).await else { return };
    let Ok(addr) = listener.local_addr() else { return };
    let token = format!("{}{}", uuid::Uuid::new_v4().simple(), uuid::Uuid::new_v4().simple());
    *social.bridge.lock().unwrap_or_else(|e| e.into_inner()) = format!("{}:{token}", addr.port());
    loop {
        if let Ok((stream, _)) = listener.accept().await {
            let (social, token) = (social.clone(), token.clone());
            tauri::async_runtime::spawn(async move {
                let _ = serve(&social, stream, &token).await;
            });
        }
    }
}

async fn serve(social: &Arc<Social>, stream: TcpStream, token: &str) -> std::io::Result<()> {
    static NEXT: AtomicU64 = AtomicU64::new(1);
    let _ = stream.set_nodelay(true);
    let (read, mut write) = stream.into_split();
    let mut read = BufReader::new(read);
    let mut line = String::new();

    let hello = async {
        (&mut read).take(MAX_LINE).read_line(&mut line).await?;
        std::io::Result::Ok(())
    };
    if tokio::time::timeout(std::time::Duration::from_secs(5), hello).await.is_err() {
        return Ok(());
    }
    let v: Value = serde_json::from_str(&line).unwrap_or_default();
    let uuid = v["uuid"].as_str().and_then(plain_uuid);
    let (true, Some(uuid)) = (v["token"].as_str() == Some(token), uuid) else { return Ok(()) };

    let id = NEXT.fetch_add(1, Ordering::Relaxed);
    let (out, mut inbox) = unbounded_channel::<String>();
    social.state().games.insert(id, Game { out, uuid, players: vec![], server: String::new(), game: String::new(), map: String::new(), lines: vec![], since: 0, last: String::new() });
    let writer = tauri::async_runtime::spawn(async move {
        while let Some(mut text) = inbox.recv().await {
            text.push('\n');
            if write.write_all(text.as_bytes()).await.is_err() {
                break;
            }
        }
    });
    social.changed();
    social.wake();

    loop {
        line.clear();
        match (&mut read).take(MAX_LINE).read_line(&mut line).await {
            Ok(n) if n > 0 && line.ends_with('\n') => {}
            _ => break,
        }
        let Ok(v) = serde_json::from_str::<Value>(&line) else { continue };
        if v["t"] == "beat" {
            if let Ok(b) = serde_json::from_value::<Beat>(v) {
                beat(social, id, b);
            }
        } else if v["t"] == "played" {
            // "t" is the kind of message here and a time there.
            let mut v = v;
            v.as_object_mut().map(|o| o.remove("t"));
            if let Ok(p) = serde_json::from_value::<Played>(v) {
                let mut st = social.state();
                if st.games.get(&id).is_some_and(|g| g.uuid == st.game_uuid) {
                    st.locker.remember(Played { t: now_ms(), ..p });
                }
                drop(st);
                social.changed();
            }
        } else if let Ok(Action::Switch { account }) = serde_json::from_value::<Action>(v.clone()) {
            let answer = match (social.host.switch)(account).await {
                Ok(mut session) => {
                    session["t"] = "session".into();
                    if let (Some(g), Some(uuid)) = (social.state().games.get_mut(&id), session["uuid"].as_str().and_then(plain_uuid)) {
                        g.uuid = uuid;
                    }
                    social.wake();
                    session
                }
                Err(e) => json!({ "t": "toast", "title": e, "text": "" }),
            };
            if let Some(g) = social.state().games.get(&id) {
                let _ = g.out.send(answer.to_string());
            }
        } else if let Ok(action) = serde_json::from_value::<Action>(v) {
            let done = match action {
                Action::Official { id: cape } => {
                    let Some(uuid) = social.state().games.get(&id).map(|g| g.uuid.clone()) else { break };
                    (social.host.official_cape)(uuid, cape).await.map(|_| ("Cape changed".to_string(), "Others see it when you next join a server"))
                }
                Action::Equip { .. } | Action::Buy { .. } => social.act(action).await.map(|text| (text, "")),
                _ => continue, // friends are the launcher's business
            };
            let answer = match done {
                Ok((title, _)) if title.is_empty() => continue,
                Ok((title, text)) => json!({ "t": "toast", "title": title, "text": text }),
                Err(e) => json!({ "t": "toast", "title": e, "text": "" }),
            };
            if let Some(g) = social.state().games.get(&id) {
                let _ = g.out.send(answer.to_string());
            }
        }
    }
    social.state().games.remove(&id);
    writer.abort();
    social.changed();
    social.wake();
    Ok(())
}

fn beat(social: &Social, id: u64, b: Beat) {
    let (new_players, new_server) = {
        let mut st = social.state();
        let Some(g) = st.games.get_mut(&id) else { return };
        let players: Vec<String> = b.players.iter().filter_map(|p| plain_uuid(p)).take(MAX_PLAYERS).collect();
        let now = Activity { server: b.server, game: b.game, map: b.map, lines: b.lines, ..Activity::default() }.tidy();
        let changes = (g.players != players, g.server != now.server);
        if g.server != now.server || g.game != now.game {
            g.since = now_ms();
        }
        (g.game, g.map, g.lines) = (now.game, now.map, now.lines);
        g.players = players;
        g.server = now.server;
        changes
    };
    social.beat(id, b.active);
    if new_server {
        social.changed();
    } else {
        refresh(social);
    }
    if new_players {
        social.wake();
    }
}

/// Send the open game of the active account to a server. False without one.
pub fn join(st: &State, address: &str) -> bool {
    let msg = json!({ "t": "join", "address": address }).to_string();
    st.games.values().find(|g| g.uuid == st.game_uuid).is_some_and(|g| g.out.send(msg).is_ok())
}

/// Send each game what it shows, if that changed.
pub fn refresh(social: &Social) {
    let prefs = (social.host.prefs)();
    let mut guard = social.state();
    let st = &mut *guard;
    if st.games.is_empty() {
        return;
    }
    let unlocked = st.locker.unlocked();
    let active = prefs.account.as_ref().map(|a| a.id.as_str());
    let accounts: Vec<Value> = prefs.accounts.iter().map(|a| json!({ "id": a.id, "name": a.username, "offline": a.kind != "microsoft", "active": Some(a.id.as_str()) == active })).collect();
    // For days without internet, when the game can't ask Mojang.
    let account = prefs.account.as_ref().filter(|a| a.kind == "microsoft");
    let skin = account.and_then(|a| Some((plain_uuid(&a.uuid)?, crate::skins::current(&social.host.root, &a.uuid)?)));
    let capes = account.map(|a| crate::skins::capes(&social.host.root, &a.uuid)).unwrap_or_default();
    let friends_look: HashMap<String, HashMap<String, String>> =
        st.people.values().filter_map(|(_, c)| c.as_ref()).map(|c| (game_uuid(c), known_look(&c.l))).collect();
    for g in st.games.values_mut() {
        // Another account may be active in the launcher by now.
        let mine = st.me.is_some() && g.uuid == st.game_uuid;
        let mut looks = HashMap::new();
        if mine && prefs.show_others {
            for u in &g.players {
                // Friends are looked up more often, and win when names are equal.
                let look = friends_look.get(u).cloned().or_else(|| Some(known_look(&st.near.get(u)?.1.as_ref()?.l)));
                if let Some(look) = look.filter(|l| !l.is_empty()) {
                    looks.insert(u.clone(), look);
                }
            }
        }
        // json! sorts the keys, so equal states give equal text.
        let mut msg = if mine {
            json!({
                "t": "state",
                "on": true,
                "online": st.online,
                "look": st.locker.look,
                "unlocked": unlocked,
                "coins": st.locker.coins(),
                "accounts": accounts,
                "today": st.locker.today_minutes(today()),
                "looks": looks,
            })
        } else {
            json!({ "t": "state", "on": false, "accounts": accounts })
        };
        if let Some((_, (file, slim))) = skin.as_ref().filter(|(uuid, _)| *uuid == g.uuid) {
            msg["skin"] = file.to_string_lossy().into();
            msg["slim"] = (*slim).into();
            msg["capes"] = capes.clone().into();
        }
        let msg = msg.to_string();
        if msg != g.last {
            let _ = g.out.send(msg.clone());
            g.last = msg;
        }
    }
}
