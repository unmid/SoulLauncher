//! Two players meet on the real Epic service:
//!   cargo test live -- --ignored --nocapture
//! Needs secrets.env, eos/EOSSDK-Win64-Shipping.dll and SOUL_TEST_IDENTITY
//! pointing at src/social/testdata.

use super::*;
use crate::accounts::Account;

struct Player {
    social: Arc<Social>,
    prefs: Arc<Mutex<Prefs>>,
    toasts: Arc<Mutex<Vec<String>>>,
}

fn player(name: &str, uuid: &str) -> Player {
    start_player(Account { id: name.into(), username: name.into(), uuid: uuid.into(), kind: "microsoft".into(), access_token: None, xuid: None, soul_id: None })
}

fn start_player(account: Account) -> Player {
    let name = account.username.clone();
    let root = std::env::temp_dir().join(format!("soul-live-{name}-{}", std::process::id()));
    crate::accounts::modify_accounts(&root, |all| Ok(all.push(account.clone()))).unwrap();
    let prefs = Arc::new(Mutex::new(Prefs { account: Some(account), on: true, share_look: true, show_online: true, accept_requests: true, show_others: true, share_activity: true, accounts: vec![] }));
    let toasts = Arc::new(Mutex::new(vec![]));
    let (p2, t2, n2) = (prefs.clone(), toasts.clone(), name.clone());
    let social = Social::start(Host {
        root,
        switch: Box::new(|_| Box::pin(async { Err("no".into()) })),
        official_cape: Box::new(|_, _| Box::pin(async { Err("no".into()) })),
        http: reqwest::Client::new(),
        dll: std::env::current_dir().unwrap().join("eos/EOSSDK-Win64-Shipping.dll"),
        prefs: Box::new(move || p2.lock().unwrap().clone()),
        emit: Box::new(move |kind, v| {
            if kind == "social-toast" {
                println!("  [{n2}] {} {}", v["title"], v["text"]);
                t2.lock().unwrap().push(v["title"].as_str().unwrap_or("").into());
            }
        }),
    });
    Player { social, prefs, toasts }
}

impl Player {
    async fn until(&self, what: &str, f: impl Fn(&Value) -> bool) {
        let start = Instant::now();
        loop {
            let v = self.social.view();
            if f(&v) {
                println!("{what}: {:.1}s", start.elapsed().as_secs_f32());
                return;
            }
            assert!(start.elapsed() < Duration::from_secs(100), "{what}: still {v}");
            tokio::time::sleep(Duration::from_millis(200)).await;
        }
    }
    fn heard(&self, text: &str) -> bool {
        self.toasts.lock().unwrap().iter().any(|t| t == text)
    }
}

#[test]
#[ignore = "talks to the real Epic service"]
fn live() {
    assert!(testing::dir().is_some(), "set SOUL_TEST_IDENTITY");
    tauri::async_runtime::block_on(async {
        const A: &str = "aaaaaaaa11114111a111aaaaaaaaaaaa";
        const B: &str = "bbbbbbbb11114111a111bbbbbbbbbbbb";
        let alice = player("Alice", A);
        alice.until("Alice online", |v| v["phase"] == "online").await;
        // One Windows user has one device login; a new one makes a second player.
        alice.social.eos().forget_device().await.unwrap();
        let bob = player("Bobby", B);
        bob.until("Bobby online", |v| v["phase"] == "online").await;

        println!("{}", alice.social.act(Action::Add { name: "bobby".into() }).await.unwrap());
        assert!(alice.social.act(Action::Add { name: "bobby".into() }).await.is_err());
        bob.until("request arrives", |v| v["requests"][0]["name"] == "Alice").await;
        println!("{}", bob.social.act(Action::Accept { uuid: A.into() }).await.unwrap());
        alice.until("Alice sees Bobby online", |v| v["friends"][0]["status"] == "launcher").await;
        assert!(alice.heard("Bobby accepted"));
        bob.until("Bobby sees Alice online", |v| v["friends"][0]["status"] == "launcher").await;

        let free = locker::catalog().values().find(|i| i.slot == "cape" && Locker::default().owns(&i.id)).unwrap();
        alice.social.act(Action::Equip { slot: "cape".into(), id: Some(free.id.clone()) }).await.unwrap();
        bob.until("Bobby sees the cape", |v| v["friends"][0]["look"]["cape"] == free.id.as_str()).await;

        // A game next to Bobby gets Alice's look over the local socket.
        let (_, env) = bob.social.game_env().unwrap();
        let (port, token) = env.split_once(':').unwrap();
        use tokio::io::{AsyncBufReadExt, AsyncWriteExt};
        let mut wrong = tokio::net::TcpStream::connect(format!("127.0.0.1:{port}")).await.unwrap();
        wrong.write_all(format!("{{\"token\":\"guess\",\"uuid\":\"{B}\"}}\n").as_bytes()).await.unwrap();
        let mut answer = String::new();
        assert_eq!(tokio::io::BufReader::new(wrong).read_line(&mut answer).await.unwrap_or(0), 0, "a wrong word gets nothing");
        let mut game = tokio::net::TcpStream::connect(format!("127.0.0.1:{port}")).await.unwrap();
        game.write_all(format!("{{\"token\":\"{token}\",\"uuid\":\"{B}\"}}\n{{\"t\":\"beat\",\"active\":true,\"server\":\"play.example.net\",\"players\":[\"{A}\"]}}\n").as_bytes()).await.unwrap();
        let mut lines = tokio::io::BufReader::new(&mut game).lines();
        let start = Instant::now();
        loop {
            let line = tokio::time::timeout(Duration::from_secs(60), lines.next_line()).await.unwrap().unwrap().unwrap();
            let v: Value = serde_json::from_str(&line).unwrap();
            if v["looks"][A]["cape"] == free.id.as_str() {
                println!("game sees Alice's cape: {:.1}s", start.elapsed().as_secs_f32());
                break;
            }
        }
        // SOUL_LIVE_GAME: a command that starts the real client as Bobby, to look at.
        if let Ok(cmd) = std::env::var("SOUL_LIVE_GAME") {
            for id in ["hat_cap", "back_pack", "badge_soul", "aura_motes"] {
                alice.social.act(Action::Equip { slot: id.split('_').next().unwrap().into(), id: Some(id.into()) }).await.unwrap();
            }
            let (key, value) = bob.social.game_env().unwrap();
            let mut words = cmd.split('|');
            tokio::process::Command::new(words.next().unwrap()).args(words).env(key, value).status().await.unwrap();
        }

        alice.until("Alice sees Bobby in a game", |v| v["friends"][0]["status"] == "game").await;

        println!("{}", bob.social.act(Action::Invite { uuid: A.into(), server: None }).await.unwrap());
        alice.until("invite arrives", |v| v["friends"][0]["invite"] == "play.example.net").await;

        alice.prefs.lock().unwrap().share_look = false;
        alice.prefs.lock().unwrap().show_online = false;
        bob.until("hidden: offline, no look", |v| v["friends"][0]["status"] == "" && v["friends"][0]["look"] == json!({})).await;

        alice.social.act(Action::Remove { uuid: B.into() }).await.unwrap();
        bob.until("removed on both sides", |v| v["friends"] == json!([])).await;
        alice.prefs.lock().unwrap().on = false;
        alice.until("switched off", |v| v["phase"] == "off").await;
        bob.social.eos().leave().await.unwrap();
    });
}

/// An offline player finds a Minecraft account by UID, and is seen in a game
/// on a server without Mojang.
#[test]
#[ignore = "talks to the real Epic service"]
fn live_offline() {
    assert!(testing::dir().is_some(), "set SOUL_TEST_IDENTITY");
    tauri::async_runtime::block_on(async {
        const A: &str = "aaaaaaaa11114111a111aaaaaaaaaaaa";
        let alice = player("Alice", A);
        alice.until("Alice online", |v| v["phase"] == "online").await;
        alice.social.eos().forget_device().await.unwrap();

        let (id, seed) = offline_login("Steve", "correct horse battery").unwrap();
        let id_of_steve = id.clone();
        crate::accounts::store_offline_key(&id, &seed).unwrap();
        let in_game = crate::accounts::offline_uuid("Steve");
        let steve = start_player(Account { id: "s".into(), username: "Steve".into(), uuid: in_game.clone(), kind: "offline".into(), access_token: None, xuid: None, soul_id: Some(id.clone()) });
        steve.until("Steve online", |v| v["phase"] == "online").await;
        crate::accounts::delete_offline_key(&id);

        assert!(steve.social.act(Action::Add { name: "0000-0000-0000".into() }).await.unwrap_err().contains("Nobody"));
        println!("{}", steve.social.act(Action::Add { name: uid(A).to_lowercase() }).await.unwrap());
        alice.until("request arrives", |v| v["requests"][0]["uid"] == uid(&id) && v["requests"][0]["offline"] == true).await;
        alice.social.act(Action::Accept { uuid: id.clone() }).await.unwrap();
        steve.until("friends", |v| v["friends"][0]["status"] == "launcher").await;

        steve.social.act(Action::Equip { slot: "hat".into(), id: Some("hat_cap".into()) }).await.unwrap();
        let (_, env) = alice.social.game_env().unwrap();
        let (port, token) = env.split_once(':').unwrap();
        use tokio::io::{AsyncBufReadExt, AsyncWriteExt};
        let mut game = tokio::net::TcpStream::connect(format!("127.0.0.1:{port}")).await.unwrap();
        game.write_all(format!("{{\"token\":\"{token}\",\"uuid\":\"{A}\"}}\n{{\"t\":\"beat\",\"active\":true,\"server\":\"\",\"players\":[\"{in_game}\"]}}\n").as_bytes()).await.unwrap();
        let mut lines = tokio::io::BufReader::new(&mut game).lines();
        loop {
            let line = tokio::time::timeout(Duration::from_secs(90), lines.next_line()).await.unwrap().unwrap().unwrap();
            let v: Value = serde_json::from_str(&line).unwrap();
            if v["looks"][in_game.replace('-', "")]["hat"] == "hat_cap" {
                println!("game sees Steve's hat");
                break;
            }
        }
        // What Alice plays reaches her friend.
        let game = lines.get_mut().get_mut();
        game.write_all(b"{\"t\":\"played\",\"server\":\"mc.hypixel.net\",\"game\":\"Bed Wars\",\"map\":\"Lotus\",\"result\":\"won\",\"lines\":[\"Kills: 7\"],\"minutes\":12}\n").await.unwrap();
        game.write_all(format!("{{\"t\":\"beat\",\"active\":true,\"server\":\"mc.hypixel.net\",\"game\":\"SkyWars\",\"map\":\"Frostbite\",\"lines\":[\"Kills: 2\"],\"players\":[\"{in_game}\"]}}\n").as_bytes()).await.unwrap();
        steve.until("Alice's game", |v| v["friends"][0]["news"]["game"] == "SkyWars" && v["friends"][0]["news"]["recent"][0]["result"] == "won").await;
        println!("{}", steve.social.view()["friends"][0]["news"]);

        // A gift gets there, and Steve hears that it did.
        steve.social.state().locker.seconds = 100_000 * 3600;
        println!("{}", steve.social.act(Action::Gift { uuid: A.into(), id: "back_dragon".into() }).await.unwrap());
        assert_eq!(steve.social.view()["giving"][0]["item"], "back_dragon");
        alice.until("the gift", |v| v["gifts"][0]["item"] == "back_dragon" && v["gifts"][0]["from"] == "Steve").await;
        assert!(alice.social.state().locker.owns("back_dragon"));
        steve.until("the thanks", |v| v["giving"].as_array().unwrap().is_empty()).await;
        let n = alice.social.view()["gifts"][0]["n"].as_str().unwrap().to_string();
        alice.social.act(Action::Open { n }).await.unwrap();
        assert!(alice.social.view()["gifts"].as_array().unwrap().is_empty());

        // A Space with enough mods for many packets.
        let mut space = crate::spaces::Space::new("Our Survival", "rocket", "#5ac8fa", "1.21.1", "fabric");
        for i in 0..250 {
            space.mods.push(crate::spaces::SpaceMod { project_id: format!("modrinth:AbCd{i:04}"), title: format!("A mod with a longer name {i}"), icon_url: String::new(), version_number: String::new(), file_name: String::new(), kind: "mod".into(), world: None, disabled: None });
        }
        let id = space.id.clone();
        crate::spaces::modify_spaces(&steve.social.host.root, |all| { all.push(space); Ok(()) }).unwrap();
        println!("{}", steve.social.act(Action::Share { uuid: A.into(), space: id }).await.unwrap());
        alice.until("the Space", |v| v["friends"][0]["space"]["name"] == "Our Survival" && v["friends"][0]["space"]["mods"].as_array().unwrap().len() == 250).await;
        assert_eq!(alice.social.take_space(&id_of_steve).unwrap().mods[249].project_id, "AbCd0249");
        assert!(alice.social.view()["friends"][0]["space"].is_null());

        alice.social.eos().leave().await.unwrap();
        steve.social.eos().stop().await.unwrap();
        alice.social.eos().stop().await.unwrap();
    });
}

/// Private packets, and how much text fits in one lobby attribute.
#[test]
#[ignore = "talks to the real Epic service"]
fn live_packets() {
    tauri::async_runtime::block_on(async {
        let make = |name: &str| {
            let got = Arc::new(Mutex::new(vec![]));
            let g = got.clone();
            let cache = std::env::temp_dir().join(format!("soul-live-p2p-{name}"));
            let dll = std::env::current_dir().unwrap().join("eos/EOSSDK-Win64-Shipping.dll");
            (eos::Eos::start(dll, cache, Box::new(move |p| g.lock().unwrap().push((p.peer, p.channel, p.data)))), got)
        };
        let (a, _) = make("a");
        let ida = a.login().await.unwrap();
        for n in [900, 1000, 1001, 2000, 4000] {
            println!("attribute of {n}: {:?}", a.publish(vec![("d".into(), "x".repeat(n))]).await);
        }
        a.forget_device().await.unwrap();
        let (b, got) = make("b");
        let idb = b.login().await.unwrap();
        assert_ne!(ida, idb);
        a.allow([idb.clone()].into());
        let send = |n: u8| a.send(eos::Packet { peer: idb.clone(), channel: 0, data: vec![n; 1100] });
        send(1);
        tokio::time::sleep(Duration::from_secs(4)).await;
        assert!(got.lock().unwrap().is_empty(), "b didn't allow a yet");
        b.allow([ida.clone()].into());
        let start = Instant::now();
        while got.lock().unwrap().is_empty() && start.elapsed().as_secs() < 30 {
            tokio::time::sleep(Duration::from_millis(100)).await;
        }
        println!("after {:?}: {:?}", start.elapsed(), got.lock().unwrap().iter().map(|(p, c, d)| (*p == ida, *c, d.len(), d[0])).collect::<Vec<_>>());
        a.leave().await.unwrap();
    });
}
