//! "Spaces" = isolated Minecraft instances. Each space has its own mods, saves,
//! resource packs and options, so switching between modded versions is one click.

use serde::{Deserialize, Serialize};
use std::path::PathBuf;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SpaceMod {
    pub project_id: String,
    pub title: String,
    #[serde(default)]
    pub icon_url: String,
    #[serde(default)]
    pub version_number: String,
    #[serde(default)]
    pub file_name: String,
    /// mod | resourcepack | shader | datapack
    #[serde(default = "default_kind")]
    pub kind: String,
    /// Datapacks live per-world (saves/<world>/datapacks); None = space library.
    #[serde(default)]
    pub world: Option<String>,
    /// Why the launcher switched this mod off; None = it's on.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub disabled: Option<String>,
}

fn default_kind() -> String {
    "mod".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Space {
    pub id: String,
    pub name: String,
    /// emoji shown on the card
    pub icon: String,
    pub color: String,
    pub mc_version: String,
    /// vanilla | fabric | quilt | forge | neoforge
    pub loader: String,
    #[serde(default)]
    pub loader_version: Option<String>,
    /// resolved version-json id once installed (e.g. "fabric-loader-0.16.9-1.21.1")
    #[serde(default)]
    pub installed_version_id: Option<String>,
    #[serde(default)]
    pub mods: Vec<SpaceMod>,
    #[serde(default)]
    pub created_at: u64,
    #[serde(default)]
    pub last_played: Option<u64>,
    #[serde(default)]
    pub ram_gb: Option<u32>,
    /// Shared persistence group: spaces in the same category share their
    /// game options (options.txt) and in-game server list (servers.dat).
    #[serde(default)]
    pub category_id: Option<String>,
    /// Desktop shortcut path when this Space is pinned (kept so unpin can
    /// remove the exact file, even after a rename).
    #[serde(default)]
    pub shortcut: Option<String>,
    /// When its mods were last checked for newer versions.
    #[serde(default)]
    pub mods_checked_at: u64,
}

impl Space {
    #[allow(dead_code)] // constructor used by import flows
    pub fn new(name: &str, icon: &str, color: &str, mc_version: &str, loader: &str) -> Self {
        Self {
            id: Uuid::new_v4().to_string(),
            name: name.to_string(),
            icon: icon.to_string(),
            color: color.to_string(),
            mc_version: mc_version.to_string(),
            loader: loader.to_string(),
            loader_version: None,
            installed_version_id: None,
            mods: Vec::new(),
            created_at: now_secs(),
            last_played: None,
            ram_gb: None,
            category_id: None,
            shortcut: None,
            mods_checked_at: 0,
        }
    }
}

pub fn now_secs() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

pub fn spaces_path(root: &PathBuf) -> PathBuf {
    root.join("spaces.json")
}

// ---------------------------------------------------------------------------
// Categories: groups of Spaces that share one set of game settings
// (options.txt) and one in-game server list (servers.dat). The first Space
// that plays while in a category becomes its "seed" — later launches copy
// the shared files into each member Space before the game starts.

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SpaceCategory {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub color: String,
    #[serde(default)]
    pub created_at: u64,
}

pub fn categories_path(root: &PathBuf) -> PathBuf {
    root.join("categories.json")
}

/// One lock for spaces.json and one for categories.json. Every write goes
/// through `modify_*`, so concurrent commands (a mod install finishing while
/// a modpack installs in the background, a launch recording "last played"...)
/// can never drop each other's changes.
static SPACES_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());
static CATEGORIES_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());

pub fn load_categories(root: &PathBuf) -> Vec<SpaceCategory> {
    let _g = CATEGORIES_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    crate::store::load_json(&categories_path(root)).unwrap_or_default()
}

pub fn modify_categories<R>(
    root: &PathBuf,
    f: impl FnOnce(&mut Vec<SpaceCategory>) -> Result<R, String>,
) -> Result<R, String> {
    crate::store::update_json(&CATEGORIES_LOCK, &categories_path(root), f)
}

pub fn load_spaces(root: &PathBuf) -> Vec<Space> {
    let _g = SPACES_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    crate::store::load_json(&spaces_path(root)).unwrap_or_default()
}

/// Atomically load, change and save the Space list. Do NOT call
/// `load_spaces`/`modify_spaces` from inside `f` (the lock isn't re-entrant).
pub fn modify_spaces<R>(
    root: &PathBuf,
    f: impl FnOnce(&mut Vec<Space>) -> Result<R, String>,
) -> Result<R, String> {
    crate::store::update_json(&SPACES_LOCK, &spaces_path(root), f)
}

/// Change one Space in place; errors when it no longer exists.
pub fn modify_space<R>(
    root: &PathBuf,
    space_id: &str,
    f: impl FnOnce(&mut Space) -> Result<R, String>,
) -> Result<R, String> {
    modify_spaces(root, |all| {
        let space = all.iter_mut().find(|s| s.id == space_id).ok_or("Space not found")?;
        f(space)
    })
}

/// Every member Space of a category (order preserved as stored).
#[allow(dead_code)]
pub fn category_members(all: &[Space], category_id: &str) -> Vec<Space> {
    all.iter()
        .filter(|s| s.category_id.as_deref() == Some(category_id))
        .cloned()
        .collect()
}

pub fn space_dir(root: &PathBuf, space_id: &str) -> PathBuf {
    root.join("spaces").join(space_id)
}

pub fn space_mods_dir(root: &PathBuf, space_id: &str) -> PathBuf {
    space_dir(root, space_id).join("mods")
}

pub fn duplicate_space(root: &PathBuf, id: &str) -> Result<Space, String> {
    let src = load_spaces(root)
        .into_iter()
        .find(|s| s.id == id)
        .ok_or("Space not found")?;

    let mut copy = src.clone();
    copy.id = Uuid::new_v4().to_string();
    copy.name = format!("{} copy", src.name.trim_end_matches(" copy"));
    copy.created_at = now_secs();
    copy.last_played = None;
    // The copy is a standalone Space: it must not claim the original's
    // desktop shortcut or silently join its settings-sharing category
    // (its options.txt / servers.dat links are not copied).
    copy.shortcut = None;
    copy.category_id = None;
    // Per-world datapacks stay with the original (worlds aren't copied).
    copy.mods.retain(|m| m.world.is_none());

    // Copy the small stuff (mods, configs, resource packs, settings) but not heavy worlds.
    for sub in ["mods", "config", "resourcepacks", "shaderpacks", "datapacks"] {
        let from = space_dir(root, &src.id).join(sub);
        let to = space_dir(root, &copy.id).join(sub);
        if from.exists() {
            copy_dir(&from, &to).map_err(|e| format!("Couldn't copy {sub}: {e}"))?;
        }
    }
    // std::fs::copy follows symlinks, so category-linked files become real copies.
    for file in ["options.txt", "servers.dat"] {
        let from = space_dir(root, &src.id).join(file);
        if from.is_file() {
            let _ = std::fs::copy(&from, space_dir(root, &copy.id).join(file));
        }
    }

    let saved = copy.clone();
    modify_spaces(root, |all| {
        all.push(copy);
        Ok(())
    })?;
    Ok(saved)
}

fn copy_dir(from: &PathBuf, to: &PathBuf) -> std::io::Result<()> {
    std::fs::create_dir_all(to)?;
    for entry in std::fs::read_dir(from)? {
        let entry = entry?;
        let dest = to.join(entry.file_name());
        let ty = entry.file_type()?;
        if ty.is_dir() {
            copy_dir(&entry.path(), &dest)?;
        } else if ty.is_file() {
            let _ = std::fs::copy(entry.path(), &dest);
        }
    }
    Ok(())
}

// ---------------------------------------------------------------------------
// Export / import — a Space as a small shareable JSON file.
// The format is strict and declarative: it can describe WHAT to install but
// can never carry code, paths or commands, so a crafted file cannot do harm.

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct ExportMod {
    #[serde(default)]
    pub source: String,
    #[serde(default)]
    pub project_id: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub kind: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct ExportedSpace {
    /// must equal EXPORT_MAGIC
    pub format: String,
    pub name: String,
    #[serde(default)]
    pub icon: String,
    #[serde(default)]
    pub color: String,
    pub mc_version: String,
    #[serde(default = "default_loader")]
    pub loader: String,
    #[serde(default)]
    pub loader_version: Option<String>,
    #[serde(default)]
    pub mods: Vec<ExportMod>,
    #[serde(default)]
    pub ram_gb: Option<u32>,
    /// Minecraft version of the Soul Client this Space is made of. The mods
    /// are then only what was added to it.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub soul: Option<String>,
}

fn default_loader() -> String {
    "vanilla".to_string()
}

pub const EXPORT_MAGIC: &str = "soul-space/1";
/// Older exports written by Orbit Launcher builds still load.
pub const LEGACY_EXPORT_MAGIC: &str = "orbit-space/1";

/// Split a stored mod id into a shareable (source, project) pair, or None
/// when it cannot be re-downloaded by an importer (local uploads, Soul
/// Client bundle files, malformed ids). Only the same values
/// `validate_import` accepts may be written to an export.
fn shareable_mod_id(raw: &str) -> Option<(&str, &str)> {
    let (source, id) = match raw.split_once(':') {
        Some((s, id)) => (s, id),
        None => ("modrinth", raw),
    };
    let valid = (source == "modrinth" || source == "curseforge")
        && !id.is_empty()
        && id.len() <= 64
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_');
    valid.then_some((source, id))
}

pub fn export_space_json(space: &Space) -> ExportedSpace {
    ExportedSpace {
        format: EXPORT_MAGIC.into(),
        name: space.name.clone(),
        icon: space.icon.clone(),
        color: space.color.clone(),
        mc_version: space.mc_version.clone(),
        loader: space.loader.clone(),
        loader_version: space.loader_version.clone(),
        mods: space
            .mods
            .iter()
            .filter_map(|m| {
                let (source, id) = shareable_mod_id(&m.project_id)?;
                Some(ExportMod {
                    source: source.to_string(),
                    project_id: id.to_string(),
                    title: m.title.chars().take(80).collect(),
                    kind: match m.kind.as_str() {
                        "resourcepack" | "shader" | "datapack" => m.kind.clone(),
                        _ => "mod".to_string(),
                    },
                })
            })
            .collect(),
        ram_gb: space.ram_gb,
        soul: None,
    }
}

/// Like `export_space_json`, and also finds mods that came with a modpack or
/// from a file: Modrinth knows them by their content. Second: titles of what
/// can't be passed on.
pub async fn shared(http: &reqwest::Client, root: &PathBuf, space: &Space) -> (ExportedSpace, Vec<String>) {
    use sha1::{Digest, Sha1};
    let mut e = export_space_json(space);
    e.name = e.name.chars().take(32).collect();
    e.soul = space.mods.iter().find_map(|m| m.project_id.strip_prefix("soul:")?.split(':').next().map(String::from));
    let mut unknown: Vec<(String, &SpaceMod)> = vec![];
    for m in space.mods.iter().filter(|m| m.project_id.starts_with("local:")) {
        let file = crate::content::content_dir(root, &space.id, &m.kind, m.world.as_deref()).join(&m.file_name);
        let bytes = tokio::fs::read(file).await.unwrap_or_default();
        unknown.push((crate::download::hex(&Sha1::digest(bytes)), m));
    }
    if unknown.is_empty() {
        return (e, vec![]);
    }
    let hashes: Vec<String> = unknown.iter().map(|(h, _)| h.clone()).collect();
    let found = crate::content::modrinth_by_hash(http, &hashes).await.unwrap_or_default();
    let mut left = vec![];
    for (hash, m) in unknown {
        match found.get(&hash) {
            Some(b) if e.mods.iter().any(|x| x.project_id == b.project_id) => {}
            Some(b) => e.mods.push(ExportMod {
                source: "modrinth".into(),
                project_id: b.project_id.clone(),
                title: m.title.trim_end_matches(".jar").trim_end_matches(".zip").chars().take(80).collect(),
                kind: m.kind.clone(),
            }),
            None => left.push(m.title.clone()),
        }
    }
    (e, left)
}

/// Strict sanitization: only known-safe values make it through.
/// Returns an error string describing the first problem.
pub fn validate_import(raw: &str) -> Result<ExportedSpace, String> {
    if raw.len() > 256 * 1024 {
        return Err("File is too big to be a Space".into());
    }
    let e: ExportedSpace =
        serde_json::from_str(raw).map_err(|_| "This is not a Soul Space file".to_string())?;
    if e.format != EXPORT_MAGIC && e.format != LEGACY_EXPORT_MAGIC {
        return Err("This is not a Soul Space file".into());
    }
    ok_text(&e.name, 32, "name")?;
    if !crate::loaders::LOADER_KINDS.contains(&e.loader.as_str()) {
        return Err("This Space uses unknown software".into());
    }
    ok_version(&e.mc_version)?;
    if let Some(lv) = &e.loader_version {
        ok_version(lv)?;
    }
    if let Some(v) = &e.soul {
        ok_version(v)?;
    }
    if !e.icon.is_empty() && e.icon.chars().count() > 24 {
        return Err("Icon looks wrong".into());
    }
    if !e.color.is_empty() && !valid_color(&e.color) {
        return Err("Color looks wrong".into());
    }
    if e.mods.len() > 300 {
        return Err("Too many entries".into());
    }
    for m in &e.mods {
        if !["modrinth", "curseforge", ""].contains(&m.source.as_str()) {
            return Err("Unknown content source".into());
        }
        if !["mod", "resourcepack", "shader", "datapack", ""].contains(&m.kind.as_str()) {
            return Err("Unknown content kind".into());
        }
        if m.project_id.len() > 64
            || !m
                .project_id
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_')
        {
            return Err("A mod entry looks wrong".into());
        }
        ok_text(&m.title, 80, "mod title")?;
    }
    Ok(e)
}

fn ok_text(s: &str, max: usize, what: &str) -> Result<(), String> {
    if s.is_empty() || s.chars().count() > max {
        return Err(format!("Bad {what}"));
    }
    if s.chars().any(|c| c.is_control() && c != '\n') {
        return Err(format!("Bad {what}"));
    }
    Ok(())
}

fn ok_version(s: &str) -> Result<(), String> {
    if s.is_empty() || s.len() > 40 {
        return Err("Bad version".into());
    }
    if !s
        .chars()
        .all(|c| c.is_ascii_alphanumeric() || "._-+".contains(c))
    {
        return Err("Bad version".into());
    }
    Ok(())
}

fn valid_color(s: &str) -> bool {
    let s = s.strip_prefix('#').unwrap_or(s);
    s.len() == 6 && s.chars().all(|c| c.is_ascii_hexdigit())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn test_space(mods: Vec<SpaceMod>) -> Space {
        Space {
            id: "space-1".into(),
            name: "Test Space".into(),
            icon: "rocket".into(),
            color: "#5ac8fa".into(),
            mc_version: "1.21.1".into(),
            loader: "fabric".into(),
            loader_version: None,
            installed_version_id: None,
            mods,
            created_at: 0,
            last_played: None,
            ram_gb: None,
            category_id: None,
            shortcut: None,
            mods_checked_at: 0,
        }
    }

    fn mod_record(project_id: &str, kind: &str) -> SpaceMod {
        SpaceMod {
            project_id: project_id.into(),
            title: "Some Mod".into(),
            icon_url: String::new(),
            version_number: String::new(),
            file_name: "some-mod.jar".into(),
            kind: kind.into(),
            world: None,
            disabled: None,
        }
    }

    #[test]
    fn export_roundtrips_through_validate_import() {
        let space = test_space(vec![
            mod_record("modrinth:sodium", "mod"),
            mod_record("curseforge:12345", "resourcepack"),
            // Local uploads and Soul Client bundle files cannot be
            // re-downloaded by an importer and must be skipped instead of
            // producing an unimportable file.
            mod_record("local:my-mod.jar", "mod"),
            mod_record("soul:26.2:fps-mod.jar", "mod"),
        ]);
        let raw = serde_json::to_string(&export_space_json(&space)).unwrap();
        let parsed = validate_import(&raw).expect("export must validate");
        assert_eq!(parsed.mods.len(), 2);
        assert_eq!(parsed.mods[0].source, "modrinth");
        assert_eq!(parsed.mods[0].project_id, "sodium");
        assert_eq!(parsed.mods[1].source, "curseforge");
        assert_eq!(parsed.mods[1].project_id, "12345");
        assert_eq!(parsed.mods[1].kind, "resourcepack");
    }

    #[test]
    fn export_treats_bare_ids_as_modrinth() {
        let space = test_space(vec![mod_record("abc123", "mod")]);
        let raw = serde_json::to_string(&export_space_json(&space)).unwrap();
        let parsed = validate_import(&raw).unwrap();
        assert_eq!(parsed.mods.len(), 1);
        assert_eq!(parsed.mods[0].source, "modrinth");
        assert_eq!(parsed.mods[0].project_id, "abc123");
    }

    fn temp_root() -> PathBuf {
        let dir = std::env::temp_dir().join(format!("soul-spaces-{}", Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn concurrent_writers_never_lose_spaces() {
        let root = temp_root();
        std::thread::scope(|scope| {
            for t in 0..8 {
                let root = &root;
                scope.spawn(move || {
                    for i in 0..15 {
                        let mut s = test_space(vec![]);
                        s.id = format!("{t}-{i}");
                        modify_spaces(root, |all| {
                            all.push(s);
                            Ok(())
                        })
                        .unwrap();
                    }
                });
            }
        });
        assert_eq!(load_spaces(&root).len(), 8 * 15);
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn damaged_file_recovers_or_refuses_to_overwrite() {
        let root = temp_root();
        modify_spaces(&root, |all| {
            all.push(test_space(vec![]));
            Ok(())
        })
        .unwrap();
        // Damaged main file: the last good backup is used.
        std::fs::write(spaces_path(&root), "{ broken").unwrap();
        assert_eq!(load_spaces(&root).len(), 1);
        modify_spaces(&root, |all| {
            assert_eq!(all.len(), 1);
            Ok(())
        })
        .unwrap();
        // Damaged with no backup: modify must refuse instead of saving an
        // empty list over the user's data.
        std::fs::write(spaces_path(&root), "{ broken").unwrap();
        let _ = std::fs::remove_file(root.join("spaces.json.bak"));
        assert!(modify_spaces(&root, |_| Ok(())).is_err());
        assert_eq!(std::fs::read_to_string(spaces_path(&root)).unwrap(), "{ broken");
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn export_drops_malformed_ids() {
        let space = test_space(vec![
            mod_record("modrinth:", "mod"),
            mod_record("modrinth:../evil", "mod"),
            mod_record("", "mod"),
        ]);
        let raw = serde_json::to_string(&export_space_json(&space)).unwrap();
        let parsed = validate_import(&raw).expect("even an empty export must validate");
        assert!(parsed.mods.is_empty());
    }
}

