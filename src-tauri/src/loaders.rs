//! Mod loaders: Fabric & Quilt via their meta APIs (profile JSON that inherits
//! vanilla). Forge & NeoForge via their official headless installers.
//! OptiFine via its installer jar from the BMCLAPI mirror.

use serde_json::Value;
use std::path::PathBuf;

pub const LOADER_KINDS: [&str; 8] = ["vanilla", "fabric", "legacyfabric", "ornithe", "quilt", "forge", "neoforge", "optifine"];

/// Every build of a loader for this Minecraft version, newest first.
pub async fn versions(http: &reqwest::Client, loader: &str, mc: &str) -> Result<Vec<String>, String> {
    match loader {
        "fabric" => meta_versions(http, "https://meta.fabricmc.net/v2/versions/loader", mc).await,
        "legacyfabric" => meta_versions(http, "https://meta.legacyfabric.net/v2/versions/loader", mc).await,
        "ornithe" => meta_versions(http, "https://meta.ornithemc.net/v3/versions/fabric-loader", mc).await,
        "quilt" => meta_versions(http, "https://meta.quiltmc.org/v3/versions/loader", mc).await,
        "forge" => forge_versions(http, mc).await,
        "neoforge" => neoforge_versions(http, mc).await,
        "optifine" => optifine_versions(http, mc).await,
        _ => Ok(vec![]),
    }
}

pub fn is_preview(version: &str) -> bool {
    let v = version.to_lowercase();
    ["alpha", "beta", "preview", "snapshot", "-rc", "-pre"].iter().any(|p| v.contains(p))
}

/// The build to use when nobody picked one: the newest stable, or the newest
/// preview when that's all there is.
pub fn newest(list: &[String]) -> Option<String> {
    list.iter().find(|v| !is_preview(v)).or(list.first()).cloned()
}

// ---------------------------------------------------------------------------
// Fabric and its relatives

async fn meta_versions(http: &reqwest::Client, base: &str, mc: &str) -> Result<Vec<String>, String> {
    let v: Value = http
        .get(format!("{base}/{mc}"))
        .timeout(std::time::Duration::from_secs(20))
        .send()
        .await
        .map_err(|e| e.to_string())?
        .json()
        .await
        .map_err(|e| e.to_string())?;
    let mut list: Vec<String> = v
        .as_array()
        .map(|a| a.iter().filter_map(|e| e.pointer("/loader/version").and_then(|x| x.as_str()).map(str::to_string)).collect())
        .unwrap_or_default();
    list.sort_by(|a, b| crate::modmeta::newer(b, a));
    Ok(list)
}

/// Download a loader profile (a small version JSON on top of vanilla), or use
/// the one from last time when there's no internet.
async fn install_profile(
    http: &reqwest::Client,
    root: &PathBuf,
    name: &str,
    url: String,
    id: String,
    extra_libraries: Option<&str>,
    mc: &str,
) -> Result<String, String> {
    let on_disk = root.join("versions").join(&id).join(format!("{id}.json"));
    let cached = std::fs::read_to_string(&on_disk).ok().and_then(|raw| serde_json::from_str::<Value>(&raw).ok());
    // A pinned loader build never changes, so a good copy is as fresh as it gets.
    if cached.as_ref().is_some_and(valid_loader_profile) {
        return Ok(id);
    }
    let get = |url: String| async move {
        http.get(url)
            .timeout(std::time::Duration::from_secs(25))
            .send()
            .await
            .and_then(|r| r.error_for_status())
            .map_err(|e| format!("Couldn't reach {name}: {e}"))?
            .json::<Value>()
            .await
            .map_err(|e| format!("Couldn't read {name}'s answer: {e}"))
    };
    let mut json = get(url).await?;
    if !valid_loader_profile(&json) {
        return Err(format!("{name} returned an incomplete launch profile"));
    }
    if let Some(url) = extra_libraries {
        let extra = get(url.to_string()).await?;
        if let (Some(libs), Some(extra)) = (json["libraries"].as_array_mut(), extra.as_array()) {
            libs.extend(extra.iter().cloned());
        }
    }
    json["id"] = id.clone().into();
    json["inheritsFrom"] = mc.into();
    crate::mojang::save_version_json(root, &id, &json)?;
    Ok(id)
}

/// Fabric, Legacy Fabric, Ornithe and Quilt.
pub async fn install_meta_loader(
    http: &reqwest::Client,
    root: &PathBuf,
    kind: &str,
    mc: &str,
    loader: &str,
) -> Result<String, String> {
    let (name, base) = match kind {
        "legacyfabric" => ("Legacy Fabric", "https://meta.legacyfabric.net/v2/versions/loader"),
        "ornithe" => ("Ornithe", "https://meta.ornithemc.net/v3/versions/fabric-loader"),
        "quilt" => ("Quilt", "https://meta.quiltmc.org/v3/versions/loader"),
        _ => ("Fabric", "https://meta.fabricmc.net/v2/versions/loader"),
    };
    // Fabric's and Legacy Fabric's ids are the ones their own installers use.
    let id = match kind {
        "quilt" => format!("quilt-loader-{loader}-{mc}"),
        "ornithe" => format!("ornithe-loader-{loader}-{mc}"),
        _ => format!("fabric-loader-{loader}-{mc}"),
    };
    // Ornithe also swaps some of 1.8.9's libraries for newer ones.
    let upgrades = (kind == "ornithe").then(|| format!("https://meta.ornithemc.net/v3/versions/gen2/libraries/{mc}"));
    install_profile(http, root, name, format!("{base}/{mc}/{loader}/profile/json"), id, upgrades.as_deref(), mc).await
}

fn valid_loader_profile(value: &Value) -> bool {
    value.get("mainClass").and_then(|x| x.as_str()).map(|x| !x.is_empty()).unwrap_or(false)
        && value.get("inheritsFrom").and_then(|x| x.as_str()).map(|x| !x.is_empty()).unwrap_or(false)
        && value.get("libraries").and_then(|x| x.as_array()).is_some()
}

/// Official Fabric supports Minecraft 1.14+; anything older is Legacy Fabric.
pub fn needs_legacy_fabric(mc: &str) -> bool {
    let mut parts = mc.split('.').map(|p| p.parse::<u32>().unwrap_or(0));
    matches!((parts.next(), parts.next()), (Some(1), Some(minor)) if minor < 14)
}

// ---------------------------------------------------------------------------
// Forge

/// Every build of a loader listed in its Maven repository.
async fn maven_versions(http: &reqwest::Client, url: &str) -> Result<Vec<String>, String> {
    let text = http
        .get(url)
        .timeout(std::time::Duration::from_secs(20))
        .send().await.map_err(|e| e.to_string())?
        .error_for_status().map_err(|e| e.to_string())?
        .text().await.map_err(|e| e.to_string())?;
    Ok(text.split("<version>").skip(1).filter_map(|p| Some(p[..p.find("</version>")?].trim().to_string())).collect())
}

pub async fn forge_versions(http: &reqwest::Client, mc: &str) -> Result<Vec<String>, String> {
    let all = maven_versions(http, "https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml").await;
    let mut list = forge_builds(&all.unwrap_or_default(), mc);
    if list.is_empty() {
        list = forge_promoted(http, mc).await?;
    }
    Ok(list)
}

/// "26.4.1-68.0.2" is build 68.0.2 for 26.4.1, not one for 26.4.
fn forge_builds(all: &[String], mc: &str) -> Vec<String> {
    let mut list: Vec<String> = all.iter().filter_map(|v| v.strip_prefix(mc)?.strip_prefix('-')).map(str::to_string).collect();
    list.sort_by(|a, b| crate::modmeta::newer(b, a));
    list.dedup();
    list.truncate(60);
    list
}

/// The two builds Forge recommends, in case its full list can't be read.
async fn forge_promoted(http: &reqwest::Client, mc: &str) -> Result<Vec<String>, String> {
    let url = "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json";
    let v: Value = http
        .get(url)
        .send()
        .await
        .map_err(|e| e.to_string())?
        .json()
        .await
        .map_err(|e| e.to_string())?;
    let promos = v.get("promos").and_then(|x| x.as_object()).cloned().unwrap_or_default();
    let mut out: Vec<String> = Vec::new();
    for (k, val) in promos {
        if let Some(mc_part) = k.strip_suffix("-recommended") {
            if mc_part == mc {
                push_unique(&mut out, &val);
            }
        }
        if let Some(mc_part) = k.strip_suffix("-latest") {
            if mc_part == mc {
                push_unique(&mut out, &val);
            }
        }
    }
    out.sort_by(|a, b| crate::modmeta::newer(b, a));
    Ok(out)
}

fn push_unique(out: &mut Vec<String>, val: &Value) {
    if let Some(s) = val.as_str() {
        if !out.iter().any(|x| x == s) {
            out.push(s.to_string());
        }
    }
}

// ---------------------------------------------------------------------------
// NeoForge

pub async fn neoforge_versions(http: &reqwest::Client, mc: &str) -> Result<Vec<String>, String> {
    // The original NeoForge 1.20.1 line lives under the legacy forge group.
    if mc == "1.20.1" {
        let text = http
            .get("https://maven.neoforged.net/releases/net/neoforged/forge/maven-metadata.xml")
            .timeout(std::time::Duration::from_secs(20))
            .send().await.map_err(|e| e.to_string())?
            .error_for_status().map_err(|e| e.to_string())?
            .text().await.map_err(|e| e.to_string())?;
        let mut versions: Vec<String> = text.split("<version>").skip(1)
            .filter_map(|part| part.find("</version>").map(|end| part[..end].trim().to_string()))
            .filter_map(|version| version.strip_prefix("1.20.1-").map(str::to_string))
            .collect();
        versions.reverse();
        versions.truncate(24);
        return Ok(versions);
    }
    // NeoForge version "21.1.x" targets Minecraft "1.21.1", and "21.0.x"
    // targets "1.21" (no patch number) — not every "21.*" build.
    let prefix = match mc.strip_prefix("1.") {
        Some(rest) if !rest.contains('.') => format!("{rest}.0"),
        Some(rest) => rest.to_string(),
        // Same for the new numbering: "26.1" is "26.1.0.x", not "26.1.2.x".
        None if mc.matches('.').count() == 1 => format!("{mc}.0"),
        None => mc.to_string(),
    };
    let url = "https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml";
    let text = http
        .get(url)
        .send()
        .await
        .map_err(|e| e.to_string())?
        .text()
        .await
        .map_err(|e| e.to_string())?;
    let mut versions: Vec<String> = Vec::new();
    for part in text.split("<version>").skip(1) {
        if let Some(end) = part.find("</version>") {
            let v = part[..end].trim().to_string();
            if v.starts_with(&format!("{prefix}."))
                || v.starts_with(&format!("{prefix}-"))
            {
                versions.push(v);
            }
        }
    }
    versions.reverse(); // newest first
    // Keep enough builds for the picker to show the versions people actually
    // use. The UI already scrolls long lists, so truncating to three hid
    // popular NeoForge releases for no good reason.
    versions.truncate(24);
    Ok(versions)
}

// ---------------------------------------------------------------------------
// Forge / NeoForge install (official headless installer)

pub async fn run_loader_installer(
    java_exe: &PathBuf,
    installer_jar: &PathBuf,
    root: &PathBuf,
    log: impl Fn(String) + Send,
) -> Result<(), String> {
    ensure_launcher_profile(root)?;
    let java_exe = java_exe.clone();
    let installer_jar = installer_jar.clone();
    let root = root.clone();
    let output = tokio::task::spawn_blocking(move || {
        let mut cmd = std::process::Command::new(java_exe);
        cmd.arg("-jar").arg(installer_jar).arg("--installClient").arg(root);
        #[cfg(windows)]
        {
            use std::os::windows::process::CommandExt;
            cmd.creation_flags(0x08000000); // CREATE_NO_WINDOW
        }
        cmd.output()
    }).await.map_err(|e| e.to_string())?
        .map_err(|e| format!("Couldn't start the loader installer: {e}"))?;

    let stdout = String::from_utf8_lossy(&output.stdout).to_string();
    let stderr = String::from_utf8_lossy(&output.stderr).to_string();
    let mut lines = stdout.lines().chain(stderr.lines())
        .filter(|line| !line.trim().is_empty())
        .map(|line| line.trim().to_string())
        .collect::<Vec<_>>();
    for line in &lines { log(line.clone()); }
    if !output.status.success() {
        let tail = lines.split_off(lines.len().saturating_sub(4)).join(" | ");
        return Err(if tail.is_empty() { "The loader installer failed".into() } else { format!("The loader installer failed: {tail}") });
    }
    Ok(())
}

fn ensure_launcher_profile(root: &PathBuf) -> Result<(), String> {
    let profile = root.join("launcher_profiles.json");
    if profile.exists() { return Ok(()); }
    std::fs::create_dir_all(root).map_err(|e| e.to_string())?;
    let stub = serde_json::json!({ "profiles": {}, "version": 3 });
    let raw = serde_json::to_vec_pretty(&stub).map_err(|e| e.to_string())?;
    std::fs::write(profile, raw).map_err(|e| e.to_string())
}

pub async fn install_forge(
    http: &reqwest::Client,
    root: &PathBuf,
    java_exe: &PathBuf,
    mc: &str,
    forge: &str,
    log: impl Fn(String) + Send,
) -> Result<String, String> {
    // Already installed?
    if let Some(id) = find_installed_loader(root, mc, "forge", forge) {
        return Ok(id);
    }
    let version = format!("{mc}-{forge}");
    let jar_name = format!("forge-{version}-installer.jar");
    let url = format!(
        "https://maven.minecraftforge.net/net/minecraftforge/forge/{version}/{jar_name}"
    );
    let dest = root.join("cache").join(&jar_name);
    download_file(http, &url, &dest).await?;
    run_loader_installer(java_exe, &dest, root, log).await?;
    find_installed_loader(root, mc, "forge", forge)
        .ok_or_else(|| "Forge installed but its profile is missing".to_string())
}

pub async fn install_neoforge(
    http: &reqwest::Client,
    root: &PathBuf,
    java_exe: &PathBuf,
    mc: &str,
    nf: &str,
    log: impl Fn(String) + Send,
) -> Result<String, String> {
    if let Some(id) = find_installed_loader(root, mc, "neoforge", nf) {
        return Ok(id);
    }
    let (group, path_version, jar_name) = if mc == "1.20.1" {
        let version = format!("1.20.1-{nf}");
        ("net/neoforged/forge", version.clone(), format!("forge-{version}-installer.jar"))
    } else {
        ("net/neoforged/neoforge", nf.to_string(), format!("neoforge-{nf}-installer.jar"))
    };
    let url = format!("https://maven.neoforged.net/releases/{group}/{path_version}/{jar_name}");
    let dest = root.join("cache").join(&jar_name);
    download_file(http, &url, &dest).await?;
    run_loader_installer(java_exe, &dest, root, log).await?;
    find_installed_loader(root, mc, "neoforge", nf)
        .ok_or_else(|| "NeoForge installed but its profile is missing".to_string())
}

async fn download_file(http: &reqwest::Client, url: &str, dest: &PathBuf) -> Result<(), String> {
    // A cached installer is only trusted when it is a readable jar: a
    // truncated or error-page download used to break that loader forever.
    if dest.exists() {
        let ok = std::fs::File::open(dest)
            .ok()
            .map(|f| zip::ZipArchive::new(f).is_ok())
            .unwrap_or(false);
        if ok {
            return Ok(());
        }
        let _ = std::fs::remove_file(dest);
    }
    if let Some(p) = dest.parent() {
        let _ = std::fs::create_dir_all(p);
    }
    let bytes = tokio::time::timeout(std::time::Duration::from_secs(300), async {
        http.get(url)
            .send()
            .await
            .and_then(|r| r.error_for_status())?
            .bytes()
            .await
    })
    .await
    .map_err(|_| "download took too long (connection died?)".to_string())?
    .map_err(|e| e.to_string())?;
    if zip::ZipArchive::new(std::io::Cursor::new(&bytes[..])).is_err() {
        return Err(format!("The server sent a broken installer for {url}"));
    }
    let mut tmp_name = dest.file_name().map(|n| n.to_os_string()).unwrap_or_default();
    tmp_name.push(".part");
    let tmp = dest.with_file_name(tmp_name);
    std::fs::write(&tmp, &bytes).map_err(|e| e.to_string())?;
    std::fs::rename(&tmp, dest).map_err(|e| e.to_string())
}

// ---------------------------------------------------------------------------
// OptiFine, same layout the official OptiFine installer creates for the
// vanilla launcher: the installer jar itself becomes a library,
// launchwrapper-of is extracted, and a small profile (inheritsFrom vanilla)
// adds OptiFineTweaker. The tweaker applies OptiFine's pre-baked patches at
// runtime, so no jar patching and no extra client download are needed.

const OF_MIRROR: &str = "https://bmclapi2.bangbang93.com/optifine";
const OF_CACHE_TTL: std::time::Duration = std::time::Duration::from_secs(30 * 60);

#[derive(Clone, Debug)]
pub struct OfEntry {
    pub mc: String,
    pub ty: String,
    pub patch: String,
    pub filename: String,
}

impl OfEntry {
    pub fn label(&self) -> String {
        format!("{}_{}", self.ty, self.patch)
    }
    pub fn is_preview(&self) -> bool {
        self.filename.starts_with("preview_")
    }
    pub fn download_url(&self) -> String {
        // The mirror writes 1.8 and 1.9 as 1.8.0 and 1.9.0, like the file names.
        let mc = self.filename.split('_').skip_while(|p| *p != "OptiFine").nth(1).unwrap_or(&self.mc);
        format!("{OF_MIRROR}/{mc}/{}/{}", self.ty, self.patch)
    }

    /// "preview_OptiFine_26.2_HD_U_K2_pre5.jar"
    fn from_filename(filename: &str) -> Option<OfEntry> {
        let name = filename.strip_suffix(".jar")?;
        let name = name.strip_prefix("preview_").unwrap_or(name).strip_prefix("OptiFine_")?;
        let (mc, build) = name.split_once('_')?;
        let (ty, patch) = build.rsplit_once('_')?;
        let safe = |s: &str| !s.is_empty() && s.chars().all(|c| c.is_ascii_alphanumeric() || c == '.' || c == '_');
        (safe(mc) && safe(ty) && safe(patch)).then(|| OfEntry { mc: of_mc(mc), ty: ty.into(), patch: patch.into(), filename: filename.into() })
    }
}

/// Mojang calls it 1.9, OptiFine 1.9.0.
fn of_mc(mc: &str) -> String {
    match mc.strip_suffix(".0") {
        Some(short) if short.starts_with("1.") => short.into(),
        _ => mc.into(),
    }
}

const OF_SITE: &str = "https://optifine.net";

/// Builds on OptiFine's own download page, newest first.
async fn optifine_site(http: &reqwest::Client) -> Result<Vec<OfEntry>, String> {
    let page = site_page(http, &format!("{OF_SITE}/downloads")).await?;
    let mut out: Vec<OfEntry> = Vec::new();
    for part in page.split("adloadx?f=").skip(1) {
        let name = part.split(|c: char| !(c.is_ascii_alphanumeric() || "._-".contains(c))).next().unwrap_or("");
        if let Some(e) = OfEntry::from_filename(name) {
            if !out.iter().any(|o| o.filename == e.filename) {
                out.push(e);
            }
        }
    }
    Ok(out)
}

async fn site_page(http: &reqwest::Client, url: &str) -> Result<String, String> {
    http.get(url)
        .timeout(std::time::Duration::from_secs(12))
        .send().await.map_err(|e| e.to_string())?
        .error_for_status().map_err(|e| e.to_string())?
        .text().await.map_err(|e| e.to_string())
}

/// OptiFine's own link for a file; it only works for a short while.
async fn optifine_site_link(http: &reqwest::Client, filename: &str) -> Result<String, String> {
    let page = site_page(http, &format!("{OF_SITE}/adloadx?f={filename}")).await?;
    let at = page.find("downloadx?f=").ok_or("OptiFine's site has no download for this build")?;
    let link: String = page[at..].chars().take_while(|c| !"'\"<> ".contains(*c)).collect();
    Ok(format!("{OF_SITE}/{}", link.replace("&amp;", "&")))
}

/// The mirror's full build list, fetched ONCE per 30 minutes and shared by the
/// version picker and the installer — checking builds for another MC version
/// is instant after the first call. (The wizard used to download the whole
/// list every single time, which is what made it feel slow.)
static OF_LIST_CACHE: std::sync::OnceLock<tokio::sync::Mutex<Option<(std::time::Instant, std::sync::Arc<Vec<OfEntry>>)>>> =
    std::sync::OnceLock::new();

async fn optifine_list(http: &reqwest::Client) -> Result<std::sync::Arc<Vec<OfEntry>>, String> {
    let lock = OF_LIST_CACHE.get_or_init(|| tokio::sync::Mutex::new(None));
    let mut guard = lock.lock().await;
    if let Some((t, cached)) = guard.as_ref() {
        if t.elapsed() < OF_CACHE_TTL {
            return Ok(cached.clone());
        }
    }
    // OptiFine's site has new builds first; the mirror still has some old ones.
    let (site, mirror) = tokio::join!(optifine_site(http), optifine_mirror(http));
    if let (Err(e), Err(_)) = (&site, &mirror) {
        return Err(format!("Can't reach OptiFine: {e}"));
    }
    let mut entries = site.unwrap_or_default();
    for e in mirror.unwrap_or_default() {
        if !entries.iter().any(|o| o.mc == e.mc && o.label() == e.label()) {
            entries.push(e);
        }
    }
    let arc = std::sync::Arc::new(entries);
    *guard = Some((std::time::Instant::now(), arc.clone()));
    Ok(arc)
}

async fn optifine_mirror(http: &reqwest::Client) -> Result<Vec<OfEntry>, String> {
    let v: Value = http
        .get(format!("{OF_MIRROR}/versionList"))
        .timeout(std::time::Duration::from_secs(8))
        .send().await.map_err(|e| e.to_string())?
        .error_for_status().map_err(|e| e.to_string())?
        .json().await.map_err(|e| e.to_string())?;
    let text = |e: &Value, k: &str| e.get(k).and_then(|x| x.as_str()).unwrap_or("").to_string();
    let mut entries: Vec<OfEntry> = v
        .as_array()
        .into_iter()
        .flatten()
        .map(|e| OfEntry { mc: of_mc(&text(e, "mcversion")), ty: text(e, "type"), patch: text(e, "patch"), filename: text(e, "filename") })
        .filter(|e| !e.mc.is_empty() && !e.ty.is_empty() && !e.patch.is_empty())
        .collect();
    entries.reverse(); // it answers oldest first
    Ok(entries)
}

/// Available OptiFine builds for a Minecraft version, e.g. ["HD_U_I6", ...].
/// Newest stable builds first, previews after.
pub async fn optifine_versions(http: &reqwest::Client, mc: &str) -> Result<Vec<String>, String> {
    let entries = optifine_list(http).await?;
    let mut stable: Vec<String> = Vec::new();
    let mut preview: Vec<String> = Vec::new();
    for e in entries.iter().filter(|e| e.mc == mc) {
        let label = e.label();
        if e.is_preview() {
            preview.push(format!("{label} (preview)"));
        } else {
            stable.push(label);
        }
    }
    stable.extend(preview);
    stable.dedup();
    // Do not discard older, popular OptiFine builds. The version dropdown is
    // capped and searchable, so returning the complete matching set is both
    // faster to use and more accurate than hiding everything after 24 items.
    stable.truncate(96);
    Ok(stable)
}

/// Install OptiFine for `mc`; returns the resolved version id.
pub async fn install_optifine(
    http: &reqwest::Client,
    root: &PathBuf,
    mc: &str,
    ofver: &str,
    log: impl Fn(String) + Send,
) -> Result<String, String> {
    let ofver_clean = ofver.replace(" (preview)", "");
    let ofid = format!("{mc}-OptiFine_{ofver_clean}");

    let cached_json = root.join("versions").join(&ofid).join(format!("{ofid}.json"));
    if cached_json.exists() {
        let cached_ok = std::fs::read_to_string(&cached_json)
            .ok()
            .and_then(|raw| serde_json::from_str::<Value>(&raw).ok())
            .and_then(|v| v.get("mainClass").and_then(|m| m.as_str()).map(|s| s.to_string()))
            .map(|m| m == "net.minecraft.launchwrapper.Launch")
            .unwrap_or(false);
        if cached_ok {
            return Ok(ofid);
        }
        // Older Orbit builds wrote a broken profile (vanilla main class — the
        // tweaker never ran). Regenerate it.
        let _ = std::fs::remove_file(&cached_json);
    }

    // find the matching build -> filename + download url (from the cached list)
    let entries = optifine_list(http).await?;
    let mut filename = format!("OptiFine_{mc}_{ofver_clean}.jar");
    let mut dl_url = String::new();
    for e in entries.iter() {
        if e.mc == mc && e.label() == ofver_clean {
            if !e.filename.is_empty() {
                filename = e.filename.clone();
            }
            dl_url = e.download_url();
            break;
        }
    }
    if dl_url.is_empty() {
        return Err("Couldn't find this OptiFine build".into());
    }

    log("Downloading OptiFine...".into());
    let installer = root.join("cache").join(&filename);
    if let Err(e) = download_file(http, &dl_url, &installer).await {
        let link = optifine_site_link(http, &filename).await.map_err(|_| e)?;
        download_file(http, &link, &installer).await?;
    }

    // the installer jar is the OptiFine library itself (official layout)
    let of_lib_path = format!("optifine/OptiFine/{mc}_{ofver_clean}/{filename}");
    let of_lib_abs = root.join("libraries").join(&of_lib_path);
    if !of_lib_abs.exists() {
        if let Some(p) = of_lib_abs.parent() {
            let _ = std::fs::create_dir_all(p);
        }
        std::fs::copy(&installer, &of_lib_abs).map_err(|e| e.to_string())?;
    }

    // extract launchwrapper-of-x.y.jar
    let mut lw_entries: Vec<(String, String)> = Vec::new();
    {
        let file = std::fs::File::open(&installer).map_err(|e| e.to_string())?;
        let mut zip = zip::ZipArchive::new(file).map_err(|e| e.to_string())?;
        for i in 0..zip.len() {
            let mut entry = match zip.by_index(i) {
                Ok(e) => e,
                Err(_) => continue,
            };
            let name = entry.name().to_string();
            if name.starts_with("launchwrapper-of-") && name.ends_with(".jar") {
                let lv = name
                    .trim_start_matches("launchwrapper-of-")
                    .trim_end_matches(".jar")
                    .to_string();
                let rel = format!("optifine/launchwrapper-of/{lv}/launchwrapper-of-{lv}.jar");
                let dest = root.join("libraries").join(&rel);
                if !dest.exists() {
                    if let Some(p) = dest.parent() {
                        let _ = std::fs::create_dir_all(p);
                    }
                    let mut out = std::fs::File::create(&dest).map_err(|e| e.to_string())?;
                    std::io::copy(&mut entry, &mut out).map_err(|e| e.to_string())?;
                }
                lw_entries.push((lv, rel));
            }
        }
    }

    // small profile that inherits vanilla
    let vanilla_json = crate::mojang::version_json_by_id(http, root, mc).await?;
    let mut libraries = vec![serde_json::json!({
        "name": format!("optifine:OptiFine:{mc}_{ofver_clean}"),
        "downloads": { "artifact": { "path": of_lib_path, "url": dl_url } }
    })];
    for (lv, rel) in &lw_entries {
        libraries.push(serde_json::json!({
            "name": format!("optifine:launchwrapper-of:{lv}"),
            "downloads": { "artifact": { "path": rel, "url": dl_url } }
        }));
    }

    let is_legacy = vanilla_json.get("arguments").is_none()
        && vanilla_json.get("minecraftArguments").is_some();

    // VERIFIED against the official OptiFine installer (optifine/Installer.class):
    // the generated launcher profile ALWAYS uses launchwrapper's own main class —
    // the tweaker is a LaunchWrapper ITweaker, so with the vanilla main class it
    // would simply never run.
    let json = if is_legacy {
        let mut legacy = vanilla_json
            .get("minecraftArguments")
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string();
        if !legacy.contains("--tweakClass") {
            legacy.push_str(" --tweakClass optifine.OptiFineTweaker");
        }
        // Inherit the vanilla profile (libraries, assets, downloads) exactly
        // like the official OptiFine installer does. Replacing the library
        // list instead of inheriting dropped lwjgl/guava and broke the launch.
        serde_json::json!({
            "id": ofid,
            "inheritsFrom": mc,
            "type": "release",
            "mainClass": "net.minecraft.launchwrapper.Launch",
            "minecraftArguments": legacy,
            "libraries": libraries,
        })
    } else {
        serde_json::json!({
            "id": ofid,
            "inheritsFrom": mc,
            "type": "release",
            "mainClass": "net.minecraft.launchwrapper.Launch",
            "arguments": { "game": ["--tweakClass", "optifine.OptiFineTweaker"] },
            "libraries": libraries,
        })
    };
    crate::mojang::save_version_json(root, &ofid, &json)?;
    Ok(ofid)
}

fn find_installed_loader(root: &PathBuf, mc: &str, kind: &str, ver: &str) -> Option<String> {
    let versions_dir = root.join("versions");
    let entries = std::fs::read_dir(&versions_dir).ok()?;
    for entry in entries.flatten() {
        let folder = entry.file_name().to_string_lossy().to_string();
        let path = entry.path().join(format!("{folder}.json"));
        let Ok(raw) = std::fs::read_to_string(&path) else { continue; };
        let Ok(profile) = serde_json::from_str::<Value>(&raw) else { continue; };
        let id = profile.get("id").and_then(|v| v.as_str()).unwrap_or(&folder).to_lowercase();
        let inherits = profile.get("inheritsFrom").and_then(|v| v.as_str()).unwrap_or("");
        // The legacy NeoForge 1.20.1 line installs under a "forge" id.
        let kind_ok = id.contains(&kind.to_lowercase()) || (kind == "neoforge" && mc == "1.20.1" && id.contains("forge"));
        if kind_ok && contains_version(&id, &ver.to_lowercase())
            && (inherits == mc || id.starts_with(&format!("{mc}-{kind}")) || folder.to_lowercase().starts_with(&format!("{mc}-{kind}"))) {
            return Some(folder);
        }
    }
    None
}

/// `ver` appears in `id` as a whole version, not as the prefix of a longer
/// one: "21.1.1" must not match "neoforge-21.1.10".
fn contains_version(id: &str, ver: &str) -> bool {
    if ver.is_empty() {
        return false;
    }
    id.match_indices(ver).any(|(i, _)| {
        let before = id[..i].chars().last();
        let after = id[i + ver.len()..].chars().next();
        let boundary = |c: Option<char>| c.map(|c| !c.is_ascii_digit() && c != '.').unwrap_or(true);
        boundary(before) && boundary(after)
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn new_versions_are_understood_without_an_update() {
        let e = OfEntry::from_filename("preview_OptiFine_26.2_HD_U_K2_pre5.jar").unwrap();
        assert_eq!((e.mc.as_str(), e.label().as_str(), e.is_preview()), ("26.2", "HD_U_K2_pre5", true));
        let e = OfEntry::from_filename("OptiFine_1.9.0_HD_U_I5.jar").unwrap();
        assert_eq!((e.mc.as_str(), e.download_url().rsplit('/').nth(2)), ("1.9", Some("1.9.0")));
        assert!(OfEntry::from_filename("OptiFine_../../x_HD_U_1.jar").is_none());
        let all = ["26.4-67.0.8", "26.4.1-68.0.2", "26.4.1-68.0.10", "1.7.10-10.13.4.1614-1.7.10"].map(String::from);
        assert_eq!(forge_builds(&all, "26.4.1"), ["68.0.10", "68.0.2"]);
        assert_eq!(forge_builds(&all, "1.7.10"), ["10.13.4.1614-1.7.10"]);
    }

    /// What the sites offer today.
    #[tokio::test]
    #[ignore = "needs internet"]
    async fn live_versions() {
        let http = reqwest::Client::builder().user_agent("SoulLauncher").build().unwrap();
        let latest = crate::mojang::fetch_manifest(&http).await.unwrap().remove(0).id;
        for (loader, mc) in [("fabric", latest.as_str()), ("quilt", &latest), ("forge", &latest), ("neoforge", &latest), ("optifine", "26.3"), ("optifine", "1.9"), ("optifine", "1.8.9"), ("forge", "1.7.10")] {
            println!("{loader} {mc}: {:?}", versions(&http, loader, mc).await.map(|v| v.into_iter().take(4).collect::<Vec<_>>()));
        }
        let link = optifine_site_link(&http, "OptiFine_1.20.1_HD_U_I6.jar").await.unwrap();
        let file = std::env::temp_dir().join("soul-optifine-test.jar");
        let _ = std::fs::remove_file(&file);
        download_file(&http, &link, &file).await.unwrap();
        println!("from optifine.net: {} KB", std::fs::metadata(&file).unwrap().len() / 1024);
        std::fs::remove_file(&file).unwrap();
    }

    #[test]
    fn newest_prefers_stable_builds() {
        let list = |v: &[&str]| v.iter().map(|s| s.to_string()).collect::<Vec<_>>();
        assert_eq!(newest(&list(&["21.9.2-beta", "21.8.31"])).unwrap(), "21.8.31");
        assert_eq!(newest(&list(&["21.9.2-beta"])).unwrap(), "21.9.2-beta");
        assert!(newest(&[]).is_none());
    }

    #[test]
    fn loader_versions_match_whole() {
        assert!(contains_version("neoforge-21.1.10", "21.1.10"));
        assert!(!contains_version("neoforge-21.1.10", "21.1.1"));
        assert!(contains_version("1.20.1-forge-47.2.0", "47.2.0"));
        assert!(!contains_version("1.20.1-forge-47.2.01", "47.2.0"));
        assert!(contains_version("1.7.10-forge10.13.4.1614-1.7.10", "10.13.4.1614"));
    }
}
