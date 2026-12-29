//! Skins on this PC. Every skin an account wore is kept, so the player can go
//! back to it, and the current one still shows without internet.
//! Mojang only knows the skin that is worn now: there is no official history.

use crate::profile::ProfileInfo;
use base64::{engine::general_purpose::STANDARD, Engine};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sha1::{Digest, Sha1};
use std::path::{Path, PathBuf};

const KEEP: usize = 60;
const MAX_BYTES: usize = 256 * 1024;
const PNG: &str = "data:image/png;base64,";

/// What one account wore, newest first.
#[derive(Default, Serialize, Deserialize)]
#[serde(default)]
struct Book {
    profile: Option<ProfileInfo>,
    worn: Vec<Worn>,
}

#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(default)]
struct Worn {
    hash: String,
    slim: bool,
    /// Last seen on the account (ms).
    t: u64,
}

#[derive(Serialize)]
pub struct OldSkin {
    hash: String,
    slim: bool,
    t: u64,
    data: String,
    /// Name in the official Minecraft Launcher, empty for skins seen by this one.
    name: String,
}

fn dir(root: &Path) -> PathBuf {
    root.join("skins")
}

fn png(root: &Path, hash: &str) -> PathBuf {
    dir(root).join(format!("{hash}.png"))
}

fn book_path(root: &Path, uuid: &str) -> PathBuf {
    dir(root).join(format!("{}.json", plain(uuid)))
}

fn plain(uuid: &str) -> String {
    uuid.chars().filter(|c| c.is_ascii_hexdigit()).collect()
}

fn is_hash(s: &str) -> bool {
    s.len() == 40 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

fn decode(data: &str) -> Option<Vec<u8>> {
    STANDARD.decode(data.strip_prefix(PNG)?).ok().filter(|b| is_skin(b))
}

/// A PNG of 64x64, or 64x32 like old skins.
pub fn is_skin(b: &[u8]) -> bool {
    let size = |at: usize| b.get(at..at + 4).map(|s| u32::from_be_bytes([s[0], s[1], s[2], s[3]]));
    b.len() <= MAX_BYTES && b.starts_with(b"\x89PNG\r\n\x1a\n") && size(16) == Some(64) && matches!(size(20), Some(64 | 32))
}

fn keep(root: &Path, bytes: &[u8]) -> Option<String> {
    let hash = crate::download::hex(&Sha1::digest(bytes));
    let path = png(root, &hash);
    if !path.is_file() {
        std::fs::create_dir_all(dir(root)).ok()?;
        std::fs::write(path, bytes).ok()?;
    }
    Some(hash)
}

/// The profile was just read from Mojang.
pub fn remember(root: &Path, uuid: &str, profile: &ProfileInfo) {
    let path = book_path(root, uuid);
    let Ok(mut book) = crate::store::load_json_checked::<Book>(&path) else { return };
    if let Some(hash) = decode(&profile.active_skin_data).and_then(|b| keep(root, &b)) {
        let slim = profile.slim();
        book.worn.retain(|w| w.hash != hash);
        book.worn.insert(0, Worn { hash, slim, t: crate::social::now_ms() });
        book.worn.truncate(KEEP);
    }
    book.profile = Some(profile.clone());
    let _ = crate::store::save_json(&path, &book);
}

/// The profile as it was the last time there was internet.
pub fn saved(root: &Path, uuid: &str) -> Option<ProfileInfo> {
    let book: Book = crate::store::load_json(&book_path(root, uuid))?;
    Some(ProfileInfo { saved: true, ..book.profile? })
}

/// File and arm size of the skin worn now, for the game.
pub fn current(root: &Path, uuid: &str) -> Option<(PathBuf, bool)> {
    let book: Book = crate::store::load_json(&book_path(root, uuid))?;
    let w = book.worn.first()?;
    Some((png(root, &w.hash), w.slim))
}

/// Official capes of an account, for the game.
pub fn capes(root: &Path, uuid: &str) -> Vec<Value> {
    let book: Book = crate::store::load_json(&book_path(root, uuid)).unwrap_or_default();
    let capes = book.profile.unwrap_or_default().capes;
    capes
        .into_iter()
        .filter_map(|c| {
            let file = png(root, &decode(&c.url).and_then(|b| keep(root, &b))?);
            Some(serde_json::json!({ "id": c.id, "name": c.alias, "active": c.active, "file": file.to_string_lossy() }))
        })
        .collect()
}

/// The official cape was just changed at Mojang.
pub fn cape_changed(root: &Path, uuid: &str, id: Option<&str>) {
    let path = book_path(root, uuid);
    let Ok(mut book) = crate::store::load_json_checked::<Book>(&path) else { return };
    if let Some(p) = book.profile.as_mut() {
        for c in &mut p.capes {
            c.active = Some(c.id.as_str()) == id;
        }
        p.active_cape_url = p.capes.iter().find(|c| c.active).map(|c| c.url.clone()).unwrap_or_default();
        let _ = crate::store::save_json(&path, &book);
    }
}

/// Skins to go back to: worn before, then the library of the official launcher.
pub fn history(root: &Path, uuid: &str) -> Vec<OldSkin> {
    let book: Book = crate::store::load_json(&book_path(root, uuid)).unwrap_or_default();
    let mut all: Vec<OldSkin> = book
        .worn
        .into_iter()
        .filter(|w| is_hash(&w.hash))
        .filter_map(|w| {
            let bytes = std::fs::read(png(root, &w.hash)).ok()?;
            Some(OldSkin { hash: w.hash, slim: w.slim, t: w.t, data: format!("{PNG}{}", STANDARD.encode(bytes)), name: String::new() })
        })
        .collect();
    if let Some(base) = dirs::data_dir() {
        for s in library(root, &base.join(".minecraft")) {
            if !all.iter().any(|a| a.hash == s.hash) {
                all.push(s);
            }
        }
    }
    all
}

/// Skins saved in the official Minecraft Launcher on this PC.
fn library(root: &Path, minecraft: &Path) -> Vec<OldSkin> {
    let mut out = vec![];
    for file in ["launcher_custom_skins.json", "launcher_custom_skins_microsoft_store.json"] {
        let Some(v) = std::fs::read_to_string(minecraft.join(file)).ok().and_then(|t| serde_json::from_str::<Value>(&t).ok()) else { continue };
        let Some(skins) = v["customSkins"].as_object() else { continue };
        for s in skins.values().take(KEEP) {
            let data = s["skinImage"].as_str().unwrap_or("");
            let Some(hash) = decode(data).and_then(|b| keep(root, &b)) else { continue };
            let name: String = s["name"].as_str().unwrap_or("").chars().filter(|c| !c.is_control()).take(40).collect();
            out.push(OldSkin { hash, slim: s["slim"] == true, t: 0, data: data.into(), name });
        }
    }
    out
}

/// The file of a skin from the history.
pub fn file(root: &Path, hash: &str) -> Result<PathBuf, String> {
    let path = png(root, hash);
    if !is_hash(hash) || !path.is_file() {
        return Err("That skin isn't on this PC anymore".into());
    }
    Ok(path)
}

/// Skin of any player as (data URL, slim arms). The last known one without internet.
pub async fn of_player(http: &reqwest::Client, root: &Path, uuid: &str) -> Option<(String, bool)> {
    let uuid = plain(uuid);
    if uuid.len() != 32 {
        return None;
    }
    if let Some((data, slim)) = fetch(http, &uuid).await {
        if let Some(hash) = decode(&data).and_then(|b| keep(root, &b)) {
            let mut book: Book = crate::store::load_json(&book_path(root, &uuid)).unwrap_or_default();
            if book.worn.first().is_none_or(|w| w.hash != hash) {
                book.worn.retain(|w| w.hash != hash);
                book.worn.insert(0, Worn { hash, slim, t: crate::social::now_ms() });
                book.worn.truncate(KEEP);
                let _ = crate::store::save_json(&book_path(root, &uuid), &book);
            }
        }
        return Some((data, slim));
    }
    let (path, slim) = current(root, &uuid)?;
    Some((format!("{PNG}{}", STANDARD.encode(std::fs::read(path).ok()?)), slim))
}

async fn fetch(http: &reqwest::Client, uuid: &str) -> Option<(String, bool)> {
    let r = http.get(format!("https://sessionserver.mojang.com/session/minecraft/profile/{uuid}")).send().await.ok()?;
    let v: Value = r.error_for_status().ok()?.json().await.ok()?;
    let (url, slim) = texture(&v)?;
    let b64 = crate::remote::fetch_bytes_b64(http, &url).await.ok()?;
    let data = format!("{PNG}{b64}");
    decode(&data).map(|_| (data, slim))
}

/// Address of the skin in Mojang's answer about a player.
fn texture(profile: &Value) -> Option<(String, bool)> {
    let packed = profile["properties"].as_array()?.iter().find(|p| p["name"] == "textures")?["value"].as_str()?;
    let v: Value = serde_json::from_slice(&STANDARD.decode(packed).ok()?).ok()?;
    let skin = &v["textures"]["SKIN"];
    let url = skin["url"].as_str()?.replace("http://", "https://");
    url.starts_with("https://textures.minecraft.net/").then(|| (url, skin["metadata"]["model"] == "slim"))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn skin(tail: &[u8], h: u8) -> Vec<u8> {
        [&b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR\0\0\0\x40\0\0\0"[..], &[h], tail].concat()
    }
    fn profile(b: &[u8]) -> ProfileInfo {
        ProfileInfo { name: "A".into(), active_skin_data: format!("{PNG}{}", STANDARD.encode(b)), ..ProfileInfo::default() }
    }

    #[test]
    fn old_skins_stay() {
        let root = std::env::temp_dir().join(format!("soul-skins-{}", uuid::Uuid::new_v4()));
        let id = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
        assert!(saved(&root, id).is_none() && current(&root, id).is_none());
        let (a, b) = (skin(b"a", 64), skin(b"b", 32));
        for s in [&a, &b, &a, &b] {
            remember(&root, id, &profile(s));
        }
        // Each once, the one worn last first, and dashes don't matter.
        let book: Book = crate::store::load_json(&book_path(&root, &plain(id))).unwrap();
        assert_eq!(book.worn.len(), 2);
        assert_eq!(std::fs::read(current(&root, id).unwrap().0).unwrap(), b);
        assert!(saved(&root, id).unwrap().saved);
        assert_eq!(std::fs::read(file(&root, &book.worn[1].hash).unwrap()).unwrap(), a);
        assert!(file(&root, "../../spaces").is_err());
        // Something that isn't a skin is never kept.
        remember(&root, id, &profile(b"GIF89a"));
        assert_eq!(std::fs::read(current(&root, id).unwrap().0).unwrap(), b);
        let _ = std::fs::remove_dir_all(root);
    }

    #[test]
    fn official_capes() {
        let root = std::env::temp_dir().join(format!("soul-skins-{}", uuid::Uuid::new_v4()));
        let id = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
        assert!(capes(&root, id).is_empty());
        let cape = |id: &str, url: String, active| crate::profile::CapeInfo { id: id.into(), state: String::new(), alias: id.into(), active, url };
        let mut p = profile(&skin(b"a", 64));
        // The last one has no picture yet: Mojang's texture server was down.
        p.capes = vec![
            cape("Migrator", format!("{PNG}{}", STANDARD.encode(skin(b"m", 32))), true),
            cape("Vanilla", format!("{PNG}{}", STANDARD.encode(skin(b"v", 32))), false),
            cape("Late", "https://textures.minecraft.net/texture/ab".into(), false),
        ];
        remember(&root, id, &p);
        let worn = || capes(&root, id).iter().map(|c| c["active"] == true).collect::<Vec<_>>();
        assert_eq!(worn(), [true, false]);
        assert_eq!(std::fs::read(capes(&root, id)[1]["file"].as_str().unwrap()).unwrap(), skin(b"v", 32));
        cape_changed(&root, id, Some("Vanilla"));
        assert_eq!(worn(), [false, true]);
        assert_eq!(saved(&root, id).unwrap().active_cape_url, p.capes[1].url);
        cape_changed(&root, id, None);
        assert_eq!(worn(), [false, false]);
        assert!(saved(&root, id).unwrap().active_cape_url.is_empty());
        let _ = std::fs::remove_dir_all(root);
    }

    #[test]
    fn official_launcher_library() {
        let root = std::env::temp_dir().join(format!("soul-skins-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&root).unwrap();
        let good = format!("{PNG}{}", STANDARD.encode(skin(b"x", 64)));
        let v = serde_json::json!({ "version": 1, "customSkins": {
            "skin_1": { "name": "Fox", "slim": true, "skinImage": good }, "skin_2": { "name": "Bad", "skinImage": "nope" } } });
        std::fs::write(root.join("launcher_custom_skins.json"), v.to_string()).unwrap();
        let l = library(&root, &root);
        assert_eq!(l.len(), 1);
        assert!(l[0].slim && l[0].name == "Fox");
        let _ = std::fs::remove_dir_all(root);
    }

    #[test]
    fn only_mojang_textures() {
        let make = |url: &str| serde_json::json!({ "properties": [{ "name": "textures", "value": STANDARD.encode(serde_json::json!({ "textures": { "SKIN": { "url": url, "metadata": { "model": "slim" } } } }).to_string()) }] });
        assert_eq!(texture(&make("http://textures.minecraft.net/texture/ab")), Some(("https://textures.minecraft.net/texture/ab".into(), true)));
        assert_eq!(texture(&make("http://example.com/ab")), None);
    }
}
