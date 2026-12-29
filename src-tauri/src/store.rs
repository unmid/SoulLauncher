use serde::{de::DeserializeOwned, Deserialize, Serialize};
use std::fs;
use std::path::PathBuf;

fn default_ram() -> u32 {
    4
}
fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Settings {
    #[serde(default = "default_ram")]
    pub ram_gb: u32,
    #[serde(default)]
    pub show_snapshots: bool,
    /// Hide the launcher window while the game runs (on by default).
    #[serde(default = "default_true")]
    pub close_on_play: bool,
    #[serde(default)]
    pub extra_jvm_args: String,
    #[serde(default)]
    pub active_account_id: Option<String>,

    // --- launcher look & feel ------------------------------------------------
    /// UI theme: "dark" (default) or "light".
    #[serde(default = "default_theme")]
    pub theme: String,
    /// Accent color for the UI (hex).
    #[serde(default = "default_accent")]
    pub accent: String,
    /// Background music from the musics folder.
    #[serde(default = "default_true")]
    pub music: bool,
    /// Music volume 0.0 - 1.0.
    #[serde(default = "default_music_volume")]
    pub music_volume: f32,
    /// UI animations (turn off for a snappier plain UI).
    #[serde(default = "default_true")]
    pub animations: bool,
    /// Wallpaper slideshow background.
    #[serde(default = "default_true")]
    pub wallpapers: bool,

    // --- optimization ----------------------------------------------------------
    /// off | balanced | performance
    #[serde(default)]
    pub optimize_mode: String,
    /// Apply optimize presets automatically on every launch.
    #[serde(default)]
    pub optimize_auto: bool,
    /// Move mods to their newest compatible version twice a day.
    #[serde(default = "default_true")]
    pub auto_update_mods: bool,
    /// Render distance used by the optimize presets.
    #[serde(default = "default_rd")]
    pub optimize_render_distance: u32,

    // --- cosmetics and friends ---------------------------------------------------
    /// Off until the player turns it on: it shows their card to others.
    #[serde(default)]
    pub social_on: bool,
    /// Others see my cosmetics.
    #[serde(default = "default_true")]
    pub social_share_look: bool,
    /// I see the cosmetics of others.
    #[serde(default = "default_true")]
    pub social_show_others: bool,
    /// Friends see when I'm online.
    #[serde(default = "default_true")]
    pub social_show_online: bool,
    #[serde(default = "default_true")]
    pub social_accept_requests: bool,
    /// Windows notifications while the launcher is in the background.
    #[serde(default = "default_true")]
    pub social_notify: bool,
    /// Friends see the server, game and scores.
    #[serde(default = "default_true")]
    pub social_share_activity: bool,

    /// Remote content (home page + server list) URLs.
    #[serde(default = "default_remote_base")]
    pub remote_base: String,
    /// Space currently selected in the bottom bar.
    #[serde(default)]
    pub selected_space_id: Option<String>,
}

fn default_accent() -> String {
    "#edb94a".into()
}
fn default_music_volume() -> f32 {
    0.35
}
fn default_theme() -> String {
    "dark".into()
}
fn default_rd() -> u32 {
    10
}
fn default_remote_base() -> String {
    "https://api.github.com/repos/unmid/SoulLauncher/contents".into()
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            ram_gb: default_ram(),
            show_snapshots: false,
            close_on_play: true,
            extra_jvm_args: String::new(),
            active_account_id: None,
            theme: default_theme(),
            accent: default_accent(),
            music: true,
            music_volume: default_music_volume(),
            animations: true,
            wallpapers: true,
            optimize_mode: "off".into(),
            optimize_auto: false,
            auto_update_mods: true,
            optimize_render_distance: default_rd(),
            social_on: false,
            social_share_look: true,
            social_show_others: true,
            social_show_online: true,
            social_accept_requests: true,
            social_notify: true,
            social_share_activity: true,
            remote_base: default_remote_base(),
            selected_space_id: None,
        }
    }
}

/// Root folder where everything (game files, spaces, accounts) lives.
/// Upgrades from Orbit Launcher builds carry their data over automatically:
/// the first Soul start renames the old folder in place — no re-downloads.
pub fn data_root() -> PathBuf {
    // For tests: keeps them away from the real Spaces and accounts.
    if let Some(dir) = std::env::var_os("SOUL_DATA_DIR") {
        return PathBuf::from(dir);
    }
    let base = dirs::data_dir().unwrap_or_else(|| PathBuf::from("."));
    let soul = base.join("SoulLauncher");
    if !soul.exists() {
        let legacy = base.join("OrbitLauncher");
        if legacy.exists() {
            let _ = fs::rename(&legacy, &soul);
        }
    }
    soul
}

pub fn ensure_dirs(root: &PathBuf) -> std::io::Result<()> {
    for sub in [
        "",
        "libraries",
        "assets",
        "assets/objects",
        "assets/indexes",
        "versions",
        "runtimes",
        "natives",
        "spaces",
        "cache",
        "logs",
    ] {
        fs::create_dir_all(root.join(sub))?;
    }
    Ok(())
}

/// `<file>.bak` next to a JSON document: the last version that was written
/// successfully. Used when the main file is damaged (power loss, disk full,
/// an antivirus truncating it...).
fn backup_path(path: &PathBuf) -> PathBuf {
    let mut name = path.file_name().map(|n| n.to_os_string()).unwrap_or_default();
    name.push(".bak");
    path.with_file_name(name)
}

fn parse_file<T: DeserializeOwned>(path: &PathBuf) -> Option<T> {
    let raw = fs::read_to_string(path).ok()?;
    serde_json::from_str(raw.trim_start_matches('\u{feff}')).ok()
}

/// Lenient load: missing or unreadable files give `None`; a damaged file
/// falls back to its last good backup.
pub fn load_json<T: DeserializeOwned>(path: &PathBuf) -> Option<T> {
    parse_file(path).or_else(|| parse_file(&backup_path(path)))
}

/// Strict load for documents that are read, modified and written back.
/// A missing file is an empty default, but a file that exists and can't be
/// read is an ERROR — never "empty", or the following save would silently
/// wipe everything the user had.
pub fn load_json_checked<T: DeserializeOwned + Default>(path: &PathBuf) -> Result<T, String> {
    match fs::read_to_string(path) {
        Ok(raw) => match serde_json::from_str(raw.trim_start_matches('\u{feff}')) {
            Ok(v) => Ok(v),
            Err(e) => parse_file(&backup_path(path)).ok_or_else(|| {
                format!("{} is damaged and has no usable backup ({e})", path.display())
            }),
        },
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(T::default()),
        Err(e) => Err(format!("Couldn't read {}: {e}", path.display())),
    }
}

fn write_atomic(path: &PathBuf, data: &[u8]) -> Result<(), String> {
    use std::io::Write;
    // A unique temp name: two writers must never share one temp file.
    let mut name = path.file_name().map(|n| n.to_os_string()).unwrap_or_default();
    name.push(format!(".{}.tmp", uuid::Uuid::new_v4().simple()));
    let tmp = path.with_file_name(name);
    let result = (|| {
        let mut f = fs::File::create(&tmp).map_err(|e| e.to_string())?;
        f.write_all(data).map_err(|e| e.to_string())?;
        f.sync_all().map_err(|e| e.to_string())?;
        drop(f);
        fs::rename(&tmp, path).map_err(|e| e.to_string())
    })();
    if result.is_err() {
        let _ = fs::remove_file(&tmp);
    }
    result
}

pub fn save_json<T: Serialize>(path: &PathBuf, value: &T) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent).map_err(|e| e.to_string())?;
    }
    let data = serde_json::to_string_pretty(value).map_err(|e| e.to_string())?;
    write_atomic(path, data.as_bytes())?;
    // Keep a last-known-good copy; failing to write it is not fatal.
    let _ = write_atomic(&backup_path(path), data.as_bytes());
    Ok(())
}

/// Read-modify-write a JSON document under `lock`, so two commands running
/// at the same time can't overwrite each other's changes. Nothing is
/// written when `f` returns an error.
pub fn update_json<T, R>(
    lock: &std::sync::Mutex<()>,
    path: &PathBuf,
    f: impl FnOnce(&mut T) -> Result<R, String>,
) -> Result<R, String>
where
    T: DeserializeOwned + Serialize + Default,
{
    let _guard = lock.lock().unwrap_or_else(|e| e.into_inner());
    let mut value: T = load_json_checked(path)?;
    let out = f(&mut value)?;
    save_json(path, &value)?;
    Ok(out)
}

pub fn settings_path(root: &PathBuf) -> PathBuf {
    root.join("settings.json")
}

pub fn load_settings(root: &PathBuf) -> Settings {
    load_json(&settings_path(root)).unwrap_or_default()
}

pub fn save_settings(root: &PathBuf, settings: &Settings) -> Result<(), String> {
    save_json(&settings_path(root), settings)
}
