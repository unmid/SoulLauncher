//! Accounts: Microsoft (via the launcher's auth API) + offline profiles.
//! Refresh tokens live in the Windows Credential Manager via keyring.

use md5::{Digest, Md5};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::io::{Read, Write};
use std::net::TcpListener;
use std::path::PathBuf;
use uuid::Uuid;

const AUTH_API_BASE: &str = "https://openlauncher.api.codevbox.com";
const AUTH_KEYCHAIN_SERVICE: &str = "SoulLauncher";
/// Older builds stored Microsoft refresh tokens under the Orbit service name.
/// New sign-ins use Soul; old credentials keep working through the fallback.
const LEGACY_AUTH_KEYCHAIN_SERVICE: &str = "OrbitLauncher";

// Dev build identity shipped with the open-source launcher.
const DEV_BUILD_ID: &str = "20260601_010619";
const DEV_BUILD_SIGNATURE: &str = "8e024ebcb9e2c011141c09228260c9fd81932717af80003ca446ca6df2e49c9a";

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Account {
    pub id: String,
    pub username: String,
    pub uuid: String,
    /// microsoft | offline
    pub kind: String,
    /// Never written to accounts.json or handed to the web page. Kept in the
    /// Windows credential store until it runs out; get it from `fresh`.
    #[serde(default, skip_serializing)]
    pub access_token: Option<String>,
    #[serde(default)]
    pub xuid: Option<String>,
    /// Offline accounts with a password: who they are on Soul Online.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub soul_id: Option<String>,
}

fn accounts_path(root: &PathBuf) -> PathBuf {
    root.join("accounts.json")
}

pub fn load_accounts(root: &PathBuf) -> Vec<Account> {
    crate::store::load_json(&accounts_path(root)).unwrap_or_default()
}

static ACCOUNTS_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());

/// Atomically load, change and save the account list.
pub fn modify_accounts<R>(
    root: &PathBuf,
    f: impl FnOnce(&mut Vec<Account>) -> Result<R, String>,
) -> Result<R, String> {
    crate::store::update_json(&ACCOUNTS_LOCK, &accounts_path(root), f)
}

/// Store a fresh copy of an account (e.g. after a token refresh).
pub fn store_account(root: &PathBuf, updated: &Account) {
    let _ = modify_accounts(root, |all| {
        if let Some(slot) = all.iter_mut().find(|a| a.id == updated.id) {
            *slot = updated.clone();
        }
        Ok(())
    });
}

/// Versions before 1.2.0 kept the Minecraft token in accounts.json. Writing
/// the file again leaves it out, in the backup copy too.
pub fn forget_saved_tokens(root: &PathBuf) {
    if load_accounts(root).iter().any(|a| a.access_token.is_some()) {
        let _ = modify_accounts(root, |_| Ok(()));
    }
}

/// The sign-in server is down, which says nothing about the login itself.
pub const OUTAGE: &str = "No internet, or the sign-in server is down. Your login is fine.";

/// A Microsoft account with a usable Minecraft token. Renews it only when it
/// has run out (after about a day), so a short outage goes unnoticed.
/// One at a time: each renewal replaces the stored refresh token.
pub async fn fresh(http: &reqwest::Client, root: &PathBuf, id: &str) -> Result<Account, String> {
    static LAST_OUTAGE: tokio::sync::Mutex<Option<std::time::Instant>> = tokio::sync::Mutex::const_new(None);
    let asked = std::time::Instant::now();
    let mut outage = LAST_OUTAGE.lock().await;
    let account = load_accounts(root).into_iter().find(|a| a.id == id).ok_or("Account not found")?;
    #[cfg(debug_assertions)]
    if crate::social::testing::dir().is_some() {
        return Ok(account);
    }
    if let Some(token) = load_mc_token(&account.uuid) {
        return Ok(Account { access_token: Some(token), ..account });
    }
    // Somebody else found out while we were waiting for our turn.
    if outage.is_some_and(|t| t > asked) {
        return Err(OUTAGE.into());
    }
    let fresh = match ms_refresh(http, &account).await {
        Err(e) if e == OUTAGE => {
            *outage = Some(std::time::Instant::now());
            return Err(e);
        }
        r => r?,
    };
    if let Some(token) = &fresh.access_token {
        store_mc_token(&fresh.uuid, token);
    }
    store_account(root, &fresh);
    Ok(fresh)
}

// ---------------------------------------------------------------------------
// Offline accounts

/// Java's UUID.nameUUIDFromBytes("OfflinePlayer:"+name) (MD5, version 3).
pub fn offline_uuid(name: &str) -> String {
    let mut hasher = Md5::new();
    hasher.update(format!("OfflinePlayer:{name}").as_bytes());
    let mut bytes: [u8; 16] = hasher.finalize().into();
    bytes[6] = bytes[6] & 0x0f | 0x30;
    bytes[8] = bytes[8] & 0x3f | 0x80;
    let h = crate::download::hex(&bytes);
    format!(
        "{}-{}-{}-{}-{}",
        &h[0..8],
        &h[8..12],
        &h[12..16],
        &h[16..20],
        &h[20..32]
    )
}

pub fn create_offline_account(root: &PathBuf, name: &str) -> Result<Account, String> {
    let name = name.trim();
    if name.len() < 3 || name.len() > 16 {
        return Err("Name must be between 3 and 16 characters".into());
    }
    if !name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_') {
        return Err("Only letters, numbers and _ are allowed".into());
    }
    let account = Account {
        id: Uuid::new_v4().to_string(),
        username: name.to_string(),
        uuid: offline_uuid(name),
        kind: "offline".into(),
        access_token: None,
        xuid: None,
        soul_id: None,
    };
    // Adding the same offline name twice just selects the existing profile
    // instead of cluttering the list with identical accounts.
    modify_accounts(root, |all| {
        if let Some(existing) = all
            .iter()
            .find(|a| a.kind == "offline" && a.username.eq_ignore_ascii_case(name))
        {
            return Ok(existing.clone());
        }
        all.push(account.clone());
        Ok(account)
    })
}

// ---------------------------------------------------------------------------
// Microsoft accounts

fn auth_headers() -> reqwest::header::HeaderMap {
    let mut h = reqwest::header::HeaderMap::new();
    h.insert("x-launcher-id", DEV_BUILD_ID.parse().unwrap());
    h.insert("x-launcher-sign", DEV_BUILD_SIGNATURE.parse().unwrap());
    h.insert("content-type", "application/json".parse().unwrap());
    h
}

fn api_account_to_account(v: &Value) -> Result<Account, String> {
    let username = v
        .get("name")
        .or_else(|| v.get("username"))
        .and_then(|x| x.as_str())
        .ok_or("Auth service returned no username")?
        .to_string();
    let uuid = v
        .get("uuid")
        .or_else(|| v.get("id"))
        .and_then(|x| x.as_str())
        .ok_or("Auth service returned no uuid")?
        .to_string();
    let access_token = v
        .get("access_token")
        .or_else(|| v.get("accessToken"))
        .and_then(|x| x.as_str())
        .map(|s| s.to_string());
    Ok(Account {
        id: Uuid::new_v4().to_string(),
        username,
        uuid,
        kind: "microsoft".into(),
        access_token,
        xuid: v.get("xuid").and_then(|x| x.as_str()).map(|s| s.to_string()),
        soul_id: None,
    })
}

pub fn store_refresh_token(account_key: &str, token: &str) {
    if let Ok(entry) = keyring::Entry::new(AUTH_KEYCHAIN_SERVICE, account_key) {
        let _ = entry.set_password(token);
    }
    // Forget the migrated legacy credential so only the Soul entry remains.
    if let Ok(entry) = keyring::Entry::new(LEGACY_AUTH_KEYCHAIN_SERVICE, account_key) {
        let _ = entry.delete_credential();
    }
}

pub fn load_refresh_token(account_key: &str) -> Option<String> {
    if let Ok(entry) = keyring::Entry::new(AUTH_KEYCHAIN_SERVICE, account_key) {
        if let Ok(token) = entry.get_password() {
            return Some(token);
        }
    }
    keyring::Entry::new(LEGACY_AUTH_KEYCHAIN_SERVICE, account_key)
        .ok()?
        .get_password()
        .ok()
}

fn mc_token_entry(uuid: &str) -> Option<keyring::Entry> {
    keyring::Entry::new(AUTH_KEYCHAIN_SERVICE, &format!("minecraft:{}", uuid.replace('-', ""))).ok()
}

fn store_mc_token(uuid: &str, token: &str) {
    if let Some(entry) = mc_token_entry(uuid) {
        // Bytes, not text: Windows would double the size and hit its limit.
        if entry.set_secret(token.as_bytes()).is_err() {
            let _ = entry.delete_credential();
        }
    }
}

fn load_mc_token(uuid: &str) -> Option<String> {
    let token = String::from_utf8(mc_token_entry(uuid)?.get_secret().ok()?).ok()?;
    let now = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).ok()?.as_secs();
    // Half an hour spare, so it doesn't run out while joining a server.
    (token_end(&token)? > now + 1800).then_some(token)
}

fn offline_entry(soul_id: &str) -> Option<keyring::Entry> {
    keyring::Entry::new(AUTH_KEYCHAIN_SERVICE, &format!("offline:{soul_id}")).ok()
}

/// The key made from an offline login. The password itself is never saved.
pub fn store_offline_key(soul_id: &str, seed: &[u8]) -> Result<(), String> {
    offline_entry(soul_id).and_then(|e| e.set_secret(seed).ok()).ok_or_else(|| "Windows couldn't save the login".into())
}

pub fn load_offline_key(soul_id: &str) -> Option<Vec<u8>> {
    offline_entry(soul_id)?.get_secret().ok()
}

pub fn delete_offline_key(soul_id: &str) {
    if let Some(entry) = offline_entry(soul_id) {
        let _ = entry.delete_credential();
    }
}

pub fn delete_mc_token(uuid: &str) {
    if let Some(entry) = mc_token_entry(uuid) {
        let _ = entry.delete_credential();
    }
}

/// When a token runs out, in seconds since 1970. It says so itself.
fn token_end(token: &str) -> Option<u64> {
    use base64::Engine;
    let body = base64::engine::general_purpose::URL_SAFE_NO_PAD.decode(token.split('.').nth(1)?.trim_end_matches('=')).ok()?;
    serde_json::from_slice::<Value>(&body).ok()?["exp"].as_u64()
}

pub fn delete_refresh_token(account_key: &str) {
    for service in [AUTH_KEYCHAIN_SERVICE, LEGACY_AUTH_KEYCHAIN_SERVICE] {
        if let Ok(entry) = keyring::Entry::new(service, account_key) {
            let _ = entry.delete_credential();
        }
    }
}

/// Bind the OAuth callback port (127.0.0.1:8080..8088). The listener is
/// returned still bound: dropping it and re-binding after the API call left a
/// window where another process could steal the port and the login failed.
fn wait_for_callback() -> Result<(TcpListener, u16), String> {
    for port in 8080..8089 {
        if let Ok(listener) = TcpListener::bind(("127.0.0.1", port)) {
            listener.set_nonblocking(false).map_err(|e| e.to_string())?;
            return Ok((listener, port));
        }
    }
    Err("Couldn't open the local login port (8080-8088)".into())
}

fn read_callback(listener: &TcpListener, timeout: std::time::Duration) -> Result<String, String> {
    let start = std::time::Instant::now();
    listener
        .set_nonblocking(true)
        .map_err(|e| e.to_string())?;
    loop {
        if start.elapsed() > timeout {
            return Err("Login timed out. Please try again.".into());
        }
        match listener.accept() {
            Ok((mut stream, _)) => {
                let _ = stream.set_nonblocking(false);
                let _ = stream.set_read_timeout(Some(std::time::Duration::from_secs(3)));
                let mut buf = [0u8; 8192];
                let n = match stream.read(&mut buf) {
                    Ok(n) => n,
                    Err(_) => continue, // a browser pre-connect that never sent anything
                };
                let req = String::from_utf8_lossy(&buf[..n]).to_string();
                // Browsers also ask for /favicon.ico or open speculative
                // connections; only the real redirect carries the login.
                let path = req.lines().next().and_then(|l| l.split_whitespace().nth(1)).unwrap_or("");
                if !path.starts_with("/callback") {
                    let _ = stream.write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                    continue;
                }
                let body = "<html><head><title>Soul Launcher</title></head><body style=\"font-family:sans-serif;background:#0b0e13;color:#fff;display:flex;align-items:center;justify-content:center;height:100vh;margin:0\"><div style=\"text-align:center\"><h1>You're signed in!</h1><p>You can close this tab and go back to Soul Launcher.</p></div></body></html>";
                let resp = format!(
                    "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                    body.len(),
                    body
                );
                let _ = stream.write_all(resp.as_bytes());
                let _ = stream.flush();
                return Ok(req);
            }
            Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                std::thread::sleep(std::time::Duration::from_millis(60));
            }
            Err(e) => return Err(e.to_string()),
        }
    }
}

pub async fn ms_login(http: &reqwest::Client) -> Result<Account, String> {
    let (listener, port) = wait_for_callback()?;
    let redirect_uri = format!("http://localhost:{port}/callback");

    let start: Value = http
        .get(format!(
            "{AUTH_API_BASE}/start?launcher_redirect_uri={}",
            urlencode(&redirect_uri)
        ))
        .headers(auth_headers())
        .send()
        .await
        .map_err(|e| format!("Auth service unreachable: {e}"))?
        .error_for_status()
        .map_err(|e| format!("Auth service error: {e}"))?
        .json()
        .await
        .map_err(|e| e.to_string())?;

    let login_url = start
        .get("url")
        .and_then(|x| x.as_str())
        .ok_or("Auth service returned no login url")?
        .to_string();
    let state = start
        .get("state")
        .and_then(|x| x.as_str())
        .ok_or("Auth service returned no state")?
        .to_string();

    open::that(&login_url).map_err(|e| format!("Couldn't open your browser for sign-in: {e}"))?;

    // Wait for the callback (max 5 min) on the listener bound up front. The
    // wait polls and sleeps, so it runs on a blocking thread instead of
    // stalling one of the async runtime's worker threads for minutes.
    let req = tokio::task::spawn_blocking(move || read_callback(&listener, std::time::Duration::from_secs(300)))
        .await
        .map_err(|e| e.to_string())??;

    let (code, got_state) = parse_callback_query(&req)?;
    if got_state != state {
        return Err("Login state mismatch - please try again".into());
    }

    let complete: Value = http
        .post(format!("{AUTH_API_BASE}/complete"))
        .headers(auth_headers())
        .json(&json!({ "code": code, "state": state }))
        .send()
        .await
        .map_err(|e| format!("Auth service error: {e}"))?
        .error_for_status()
        .map_err(|e| format!("Auth service error: {e}"))?
        .json()
        .await
        .map_err(|e| e.to_string())?;

    let mut account = api_account_to_account(&complete)?;
    if let Some(rt) = complete
        .get("refresh_token")
        .or_else(|| complete.get("refreshToken"))
        .and_then(|x| x.as_str())
    {
        store_refresh_token(&account.id, rt);
    }
    if account.access_token.is_none() {
        account.access_token = complete
            .get("minecraft_token")
            .and_then(|x| x.as_str())
            .map(|s| s.to_string());
    }
    match &account.access_token {
        Some(token) => store_mc_token(&account.uuid, token),
        None => delete_mc_token(&account.uuid),
    }
    Ok(account)
}

/// Ask for a renewed sign-in; a server hiccup gets two more tries.
async fn renew(http: &reqwest::Client, base: &str, refresh_token: &str) -> Result<Value, String> {
    for wait in [1, 3, 0] {
        let sent = http
            .post(format!("{base}/refresh"))
            .headers(auth_headers())
            .timeout(std::time::Duration::from_secs(20))
            .json(&json!({ "refresh_token": refresh_token }))
            .send()
            .await;
        match sent {
            Ok(r) if r.status().is_success() => return r.json().await.map_err(|_| OUTAGE.to_string()),
            Ok(r) if matches!(r.status().as_u16(), 400 | 401 | 403) => return Err("Your login has expired. Please sign in again.".into()),
            _ => {}
        }
        tokio::time::sleep(std::time::Duration::from_secs(wait)).await;
    }
    Err(OUTAGE.into())
}

async fn ms_refresh(http: &reqwest::Client, account: &Account) -> Result<Account, String> {
    let rt = load_refresh_token(&account.id).ok_or("No saved login for this account")?;
    let v = renew(http, AUTH_API_BASE, &rt).await?;

    let mut updated = api_account_to_account(&v)?;
    updated.id = account.id.clone();
    if updated.access_token.is_none() {
        updated.access_token = v
            .get("minecraft_token")
            .and_then(|x| x.as_str())
            .map(|s| s.to_string());
    }
    if let Some(new_rt) = v
        .get("refresh_token")
        .or_else(|| v.get("refreshToken"))
        .and_then(|x| x.as_str())
    {
        store_refresh_token(&account.id, new_rt);
    }
    Ok(updated)
}

fn parse_callback_query(req: &str) -> Result<(String, String), String> {
    let line = req.lines().next().ok_or("Bad callback request")?;
    let path = line.split_whitespace().nth(1).unwrap_or("");
    let query = path.split('?').nth(1).unwrap_or("");
    let mut code = String::new();
    let mut state = String::new();
    for pair in query.split('&') {
        let mut it = pair.splitn(2, '=');
        match (it.next(), it.next()) {
            (Some("code"), Some(v)) => code = urldecode(v),
            (Some("state"), Some(v)) => state = urldecode(v),
            (Some("error"), Some(v)) => return Err(format!("Microsoft error: {}", urldecode(v))),
            _ => {}
        }
    }
    if code.is_empty() {
        return Err("No login code received".into());
    }
    Ok((code, state))
}

fn urlencode(s: &str) -> String {
    s.chars()
        .map(|c| match c {
            'a'..='z' | 'A'..='Z' | '0'..='9' | '-' | '_' | '.' | '~' => c.to_string(),
            _ => format!("%{:02X}", c as u32),
        })
        .collect()
}

fn urldecode(s: &str) -> String {
    let mut out = Vec::new();
    let bytes = s.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            let hex = |b: u8| (b as char).to_digit(16);
            if let (Some(h), Some(l)) = (hex(bytes[i + 1]), hex(bytes[i + 2])) {
                out.push((h * 16 + l) as u8);
                i += 3;
                continue;
            }
        }
        out.push(if bytes[i] == b'+' { b' ' } else { bytes[i] });
        i += 1;
    }
    String::from_utf8_lossy(&out).to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Answers each request with the next status, then counts what came in.
    async fn server(answers: &'static [&'static str]) -> (String, tokio::task::JoinHandle<usize>) {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        let l = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let base = format!("http://{}", l.local_addr().unwrap());
        let task = tokio::spawn(async move {
            for a in answers {
                let (mut s, _) = l.accept().await.unwrap();
                let _ = s.read(&mut [0; 4096]).await;
                let _ = s.write_all(format!("HTTP/1.1 {a}\r\nContent-Length: 11\r\nConnection: close\r\n\r\n{{\"ok\":true}}").as_bytes()).await;
            }
            answers.len()
        });
        (base, task)
    }

    #[tokio::test]
    async fn an_outage_is_not_an_expired_login() {
        let http = reqwest::Client::new();
        let (base, _s) = server(&["502 Bad Gateway", "200 OK"]).await;
        assert_eq!(renew(&http, &base, "x").await.unwrap()["ok"], true);
        let (base, s) = server(&["502 Bad Gateway", "503 Busy", "502 Bad Gateway"]).await;
        assert_eq!(renew(&http, &base, "x").await.unwrap_err(), OUTAGE);
        assert_eq!(s.await.unwrap(), 3);
        let (base, _s) = server(&["401 Unauthorized"]).await;
        assert!(renew(&http, &base, "x").await.unwrap_err().contains("expired"));
    }

    #[test]
    fn minecraft_token_is_kept_until_it_runs_out() {
        use base64::Engine;
        // A size like the real ones, in the real credential store.
        let make = |exp: u64| {
            let body = json!({ "exp": exp, "pad": "x".repeat(1000) }).to_string();
            format!("h.{}.s", base64::engine::general_purpose::URL_SAFE_NO_PAD.encode(body))
        };
        let now = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_secs();
        let id = format!("test-{}", uuid::Uuid::new_v4());
        store_mc_token(&id, &make(now + 80_000));
        assert_eq!(load_mc_token(&id), Some(make(now + 80_000)));
        store_mc_token(&id, &make(now + 60));
        assert_eq!(load_mc_token(&id), None);
        delete_mc_token(&id);
        assert_eq!(token_end("not a token"), None);
    }

    #[test]
    fn offline_uuid_is_java_v3_style() {
        let u = offline_uuid("Steve");
        assert_eq!(u.len(), 36);
        assert_eq!(u.chars().nth(14), Some('3')); // version 3 (MD5 name based), like Java
        // deterministic
        assert_eq!(u, offline_uuid("Steve"));
        assert_ne!(u, offline_uuid("Alex"));
    }

    #[test]
    fn urls_roundtrip() {
        assert_eq!(urlencode("http://localhost:8080/callback"), "http%3A%2F%2Flocalhost%3A8080%2Fcallback");
        assert_eq!(urldecode("hello%20world+again"), "hello world again");
        // must not panic on a '%' followed by multi-byte UTF-8
        let _ = urldecode("%é1");
        assert_eq!(urldecode("100%"), "100%");
    }

    #[test]
    fn callback_parse() {
        let req = "GET /callback?code=abc123&state=xyz HTTP/1.1\r\nHost: localhost\r\n\r\n";
        let (c, s) = parse_callback_query(req).unwrap();
        assert_eq!(c, "abc123");
        assert_eq!(s, "xyz");
    }
}
