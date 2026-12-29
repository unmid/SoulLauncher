//! The mod doctor. Runs before every launch and after every install, so a
//! version mismatch gets repaired instead of ending in a crash screen:
//!
//! 1. mods made for another Minecraft version or loader are swapped for the right build,
//! 2. mods installed from Modrinth or CurseForge move to the newest compatible build,
//! 3. missing required mods are added,
//! 4. a mod loader or Java that is too old for the mods is raised.
//!
//! What can't be repaired is switched off (renamed to `.jar.disabled`) with
//! the reason shown in the mod list, and gets another chance at the next check.

use crate::content::{self, Build};
use crate::modmeta::{self, Family, Jar, Meta, Need};
use crate::spaces::{self, SpaceMod};
use serde::Serialize;
use std::collections::{HashMap, HashSet};
use std::path::PathBuf;

pub const OFF: &str = ".disabled";
const DAY_HALF: u64 = 12 * 60 * 60;

#[derive(Debug, Default, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Report {
    pub updated: Vec<String>,
    pub added: Vec<String>,
    pub disabled: Vec<String>,
    /// Set when the mods need a newer loader than the Space had.
    pub loader_version: Option<String>,
    /// Lowest Java version the mods run on; 0 = no wish.
    pub java: u32,
}

impl Report {
    pub fn is_quiet(&self) -> bool {
        self.updated.is_empty() && self.added.is_empty() && self.disabled.is_empty() && self.loader_version.is_none()
    }
    pub fn summary(&self) -> String {
        let mut out = Vec::new();
        if !self.updated.is_empty() {
            out.push(format!("Updated {}", self.updated.join(", ")));
        }
        if !self.added.is_empty() {
            out.push(format!("Added {}", self.added.join(", ")));
        }
        if let Some(v) = &self.loader_version {
            out.push(format!("Mod loader raised to {v}"));
        }
        if !self.disabled.is_empty() {
            out.push(format!("Turned off {}", self.disabled.join("; ")));
        }
        out.join(". ")
    }
}

struct Entry {
    file: String,
    sha1: String,
    jar: Jar,
}

/// The kinds of mod a loader can run, best match first.
fn families(loader: &str, mc: &str) -> &'static [Family] {
    match loader {
        "fabric" | "legacyfabric" | "ornithe" => &[Family::Fabric],
        "quilt" => &[Family::Quilt, Family::Fabric],
        // NeoForge read Forge's mods.toml until 1.20.5.
        "neoforge" if modmeta::fabric_range("<1.20.5", mc) == Some(true) => &[Family::NeoForge, Family::Forge],
        "neoforge" => &[Family::NeoForge],
        "forge" => &[Family::Forge, Family::OldForge],
        _ => &[],
    }
}

fn is_loader_id(id: &str) -> bool {
    matches!(id, "fabricloader" | "fabric-loader" | "quilt_loader" | "forge" | "neoforge")
}

/// Provided by the loaders themselves, or not ours to judge.
fn is_builtin(id: &str) -> bool {
    is_loader_id(id) || matches!(id, "minecraft" | "java" | "mixinextras" | "quilt_base" | "fml" | "javafml" | "lowcodefml" | "mcp" | "")
}

/// Modrinth pages whose address differs from the mod id inside the jar.
fn slug_for(id: &str) -> Vec<String> {
    let known = match id {
        "fabric" | "fabric-api" | "fabric-api-base" => "fabric-api",
        "forgeconfigapiport" => "forge-config-api-port",
        "cloth-config" | "cloth-config2" | "cloth_config" => "cloth-config",
        "yet_another_config_lib_v3" | "yet-another-config-lib" => "yacl",
        "kotlinforforge" => "kotlin-for-forge",
        "geckolib" | "geckolib3" => "geckolib",
        "osl" => "osl",
        _ => "",
    };
    if !known.is_empty() {
        return vec![known.into()];
    }
    let mut out = vec![id.to_string()];
    let dashed = id.replace('_', "-");
    if dashed != id {
        out.push(dashed);
    }
    out
}

struct Doctor<'a> {
    http: &'a reqwest::Client,
    root: &'a PathBuf,
    id: String,
    mc: String,
    loader: String,
    entries: Vec<Entry>,
    /// file name -> record
    records: HashMap<String, SpaceMod>,
    /// sha1 -> the Modrinth version it belongs to
    known: HashMap<String, Build>,
    report: Report,
    was_off: HashMap<String, String>,
    say: &'a (dyn Fn(&str) + Send + Sync),
}

/// One check at a time: an install finishing while the game starts must not
/// see half-replaced jars.
static BUSY: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());

pub async fn check(
    http: &reqwest::Client,
    root: &PathBuf,
    space_id: &str,
    auto_latest: bool,
    force_latest: bool,
    say: &(dyn Fn(&str) + Send + Sync),
) -> Result<Report, String> {
    let _turn = BUSY.lock().await;
    let space = spaces::load_spaces(root).into_iter().find(|s| s.id == space_id).ok_or("Space not found")?;
    if families(&space.loader, &space.mc_version).is_empty() {
        return Ok(Report::default());
    }
    let mut d = Doctor {
        http,
        root,
        id: space.id.clone(),
        mc: space.mc_version.clone(),
        loader: space.loader.clone(),
        entries: vec![],
        records: HashMap::new(),
        known: HashMap::new(),
        report: Report::default(),
        was_off: HashMap::new(),
        say,
    };
    d.turn_back_on(&space.mods);
    d.scan().await?;
    if d.entries.is_empty() {
        return Ok(d.report);
    }

    let due = force_latest || auto_latest && spaces::now_secs().saturating_sub(space.mods_checked_at) > DAY_HALF;
    if d.right_builds(due).await && due {
        let now = spaces::now_secs();
        let _ = spaces::modify_space(root, space_id, |s| {
            s.mods_checked_at = now;
            Ok(())
        });
    }
    d.duplicates();
    if d.present().contains_key("sodium") && tokio::task::spawn_blocking(crate::hardware::intel_driver_too_old_for_sodium).await.unwrap_or(false) {
        d.without_sodium();
    }
    d.settle().await;
    d.raise_loader(space.loader_version.as_deref()).await;
    d.report.java = d.java();
    let was = std::mem::take(&mut d.was_off);
    // Mods that were already off for the same reason are old news.
    d.report.disabled.retain(|line| !was.values().any(|old| old == line));
    Ok(d.report)
}

impl Doctor<'_> {
    fn dir(&self) -> PathBuf {
        spaces::space_mods_dir(self.root, &self.id)
    }

    fn turn_back_on(&mut self, mods: &[SpaceMod]) {
        for m in mods.iter().filter(|m| m.disabled.is_some()) {
            let on = self.dir().join(&m.file_name);
            let off = self.dir().join(format!("{}{OFF}", m.file_name));
            if off.is_file() && !on.exists() && std::fs::rename(&off, &on).is_err() {
                continue;
            }
            let reason = m.disabled.clone().unwrap_or_default();
            self.was_off.insert(m.file_name.clone(), format!("{} ({reason})", m.title));
        }
    }

    async fn scan(&mut self) -> Result<(), String> {
        let dir = self.dir();
        self.entries = tokio::task::spawn_blocking(move || {
            let mut out: Vec<Entry> = std::fs::read_dir(&dir)
                .map(|rd| rd.flatten().filter_map(|e| read_entry(&dir, &e.file_name().to_string_lossy())).collect())
                .unwrap_or_default();
            out.sort_by(|a, b| a.file.cmp(&b.file));
            out
        })
        .await
        .map_err(|e| e.to_string())?;
        self.reload_records();
        Ok(())
    }

    fn reload_records(&mut self) {
        self.records = spaces::load_spaces(self.root)
            .into_iter()
            .find(|s| s.id == self.id)
            .map(|s| s.mods.into_iter().filter(|m| m.kind == "mod").map(|m| (m.file_name.clone(), m)).collect())
            .unwrap_or_default();
    }

    /// The parts of a jar this loader would read.
    fn metas<'e>(&self, e: &'e Entry) -> Vec<&'e Meta> {
        let family = families(&self.loader, &self.mc).iter().find(|f| e.jar.metas.iter().any(|m| m.family == **f));
        e.jar.metas.iter().filter(|m| Some(&m.family) == family).collect()
    }

    fn title(&self, e: &Entry) -> String {
        self.records
            .get(&e.file)
            .map(|r| r.title.clone())
            .filter(|t| !t.is_empty() && !t.ends_with(".jar"))
            .or_else(|| e.jar.metas.first().map(|m| m.name.clone()))
            .unwrap_or_else(|| e.file.clone())
    }

    /// Why this jar can't work in this Space at all, if so.
    fn mismatch(&self, e: &Entry) -> Option<String> {
        if e.jar.metas.is_empty() {
            return None; // a plain library or coremod: nothing to go by
        }
        let metas = self.metas(e);
        if metas.is_empty() {
            // Sinytra Connector runs Fabric mods on Forge and NeoForge.
            let connector = self.entries.iter().any(|x| x.jar.metas.iter().any(|m| m.id == "connector" || m.id == "connectormod"));
            if connector && e.jar.metas.iter().any(|m| m.family == Family::Fabric) {
                return None;
            }
            let made_for = match e.jar.metas[0].family {
                Family::Fabric => "Fabric",
                Family::Quilt => "Quilt",
                Family::NeoForge => "NeoForge",
                _ => "Forge",
            };
            return Some(format!("it's made for {made_for}"));
        }
        let need = metas.iter().flat_map(|m| &m.needs).find(|n| n.id == "minecraft" && !n.accepts(&self.mc))?;
        Some(format!("it needs Minecraft {}", need.wants()))
    }

    /// Swap wrong builds and, when `latest`, move everything to the newest.
    /// Returns false when the internet couldn't be reached.
    async fn right_builds(&mut self, latest: bool) -> bool {
        let wrong: HashMap<String, String> =
            self.entries.iter().filter_map(|e| Some((e.file.clone(), self.mismatch(e)?))).collect();
        let source = |r: Option<&SpaceMod>| r.map(|r| r.project_id.split_once(':').map(|(s, _)| s.to_string()).unwrap_or("modrinth".into())).unwrap_or_default();
        let targets: Vec<(String, String)> = self
            .entries
            .iter()
            .filter(|e| {
                // Packs and hand-picked files keep their pinned builds unless broken.
                wrong.contains_key(&e.file) || latest && matches!(source(self.records.get(&e.file)).as_str(), "modrinth" | "curseforge")
            })
            .map(|e| (e.file.clone(), e.sha1.clone()))
            .collect();
        if targets.is_empty() {
            return true;
        }
        (self.say)("Looking for the newest matching mods...");
        let hashes: Vec<String> = targets.iter().map(|t| t.1.clone()).collect();
        let (Ok(current), Ok(mut newest)) = (
            content::modrinth_by_hash(self.http, &hashes).await,
            content::modrinth_newest(self.http, &hashes, &self.loader, &self.mc, true).await,
        ) else {
            for (file, why) in wrong {
                self.turn_off(&file, &format!("{why}, and the mod sites couldn't be reached"));
            }
            return false;
        };
        let missing: Vec<String> =
            targets.iter().filter(|(f, h)| wrong.contains_key(f) && !newest.contains_key(h)).map(|t| t.1.clone()).collect();
        if !missing.is_empty() {
            // Nothing stable for this version: a beta beats no mod.
            newest.extend(content::modrinth_newest(self.http, &missing, &self.loader, &self.mc, false).await.unwrap_or_default());
        }
        self.known.extend(current.clone());

        for (file, hash) in targets {
            let bad = wrong.get(&file);
            let build = match newest.get(&hash) {
                Some(b) if bad.is_some() || current.get(&hash).is_some_and(|c| b.date > c.date) => Some(b.clone()),
                Some(_) => None,
                None if !current.contains_key(&hash) => self.curseforge_build(&file).await,
                None => None,
            };
            let done = match build {
                Some(b) if b.sha1.as_deref() != Some(&hash) => self.swap(&file, b).await,
                _ => false,
            };
            if done {
                continue;
            }
            if let Some(why) = bad {
                self.turn_off(&file, &format!("{why} and has no {} build", self.target()));
            }
        }
        true
    }

    fn target(&self) -> String {
        format!("{} {}", content::loader_name(&self.loader), self.mc)
    }

    async fn curseforge_build(&self, file: &str) -> Option<Build> {
        let id = self.records.get(file)?.project_id.strip_prefix("curseforge:")?.to_string();
        content::curseforge_newest(self.http, &id, &self.mc, &self.loader).await.ok()
    }

    /// Download `build` in place of `file`. The old jar only goes once the
    /// new one is on disk and really fits.
    async fn swap(&mut self, file: &str, build: Build) -> bool {
        let Some(pos) = self.entries.iter().position(|e| e.file == file) else { return false };
        let title = self.title(&self.entries[pos]);
        (self.say)(&format!("Updating {title}..."));
        // Some authors never change the file name: that one is overwritten.
        let in_place = build.file_name == file;
        if !in_place && self.entries.iter().any(|e| e.file == build.file_name) {
            return false;
        }
        let Some(new) = self.fetch(&build).await else { return false };
        if !in_place {
            let fits = self.mismatch(&new).is_none();
            if !fits || std::fs::remove_file(self.dir().join(file)).is_err() {
                let _ = std::fs::remove_file(self.dir().join(&new.file));
                return false;
            }
        }
        let old = self.records.get(file).cloned();
        self.record(Some(file), SpaceMod {
            project_id: format!("{}:{}", build.source, build.project_id),
            title: title.clone(),
            icon_url: old.map(|o| o.icon_url).unwrap_or_default(),
            version_number: build.version_number.clone(),
            file_name: new.file.clone(),
            kind: "mod".into(),
            world: None,
            disabled: None,
        });
        self.known.insert(new.sha1.clone(), build);
        self.entries[pos] = new;
        self.report.updated.push(title);
        true
    }

    async fn fetch(&self, build: &Build) -> Option<Entry> {
        let name = content::plain_file_name(&build.file_name)?;
        let task = crate::download::DownloadTask {
            url: build.url.clone(),
            dest: self.dir().join(&name),
            sha1: build.sha1.clone(),
            size: build.size,
        };
        crate::download::download_all(self.http.clone(), vec![task], 2, std::sync::Arc::new(|_, _| {})).await.ok()?;
        let dir = self.dir();
        tokio::task::spawn_blocking(move || read_entry(&dir, &name)).await.ok()?
    }

    fn record(&mut self, replaces: Option<&str>, record: SpaceMod) {
        let saved = record.clone();
        let _ = spaces::modify_space(self.root, &self.id, |s| {
            s.mods.retain(|m| m.kind != "mod" || (Some(m.file_name.as_str()) != replaces && m.file_name != saved.file_name));
            s.mods.push(saved);
            Ok(())
        });
        if let Some(old) = replaces {
            self.records.remove(old);
        }
        self.records.insert(record.file_name.clone(), record);
    }

    fn turn_off(&mut self, file: &str, reason: &str) {
        let Some(pos) = self.entries.iter().position(|e| e.file == file) else { return };
        let title = self.title(&self.entries[pos]);
        let path = self.dir().join(file);
        let off = self.dir().join(format!("{file}{OFF}"));
        let _ = std::fs::remove_file(&off);
        if std::fs::rename(&path, &off).is_err() {
            return;
        }
        let mut record = self.records.get(file).cloned().unwrap_or_else(|| local_record(file, &title));
        record.disabled = Some(reason.to_string());
        self.record(Some(file), record);
        self.entries.remove(pos);
        self.report.disabled.push(format!("{title} ({reason})"));
    }

    /// Two builds of one mod: keep the newer. Forge refuses to start otherwise.
    fn duplicates(&mut self) {
        let mut best: HashMap<String, (String, String)> = HashMap::new();
        let mut drop: Vec<String> = Vec::new();
        for e in &self.entries {
            let Some(m) = self.metas(e).first().copied() else { continue };
            match best.get(&m.id) {
                Some((file, version)) if modmeta::newer(&m.version, version).is_gt() => {
                    drop.push(file.clone());
                    best.insert(m.id.clone(), (e.file.clone(), m.version.clone()));
                }
                Some(_) => drop.push(e.file.clone()),
                None => {
                    best.insert(m.id.clone(), (e.file.clone(), m.version.clone()));
                }
            }
        }
        for file in drop {
            self.turn_off(&file, "a newer build of it is also installed");
        }
    }

    /// Sodium and what builds on it, on a PC whose graphics driver it refuses.
    /// Like all switched off mods they get another chance at the next check.
    fn without_sodium(&mut self) {
        let is = |e: &Entry| self.metas(e).iter().any(|m| m.id == "sodium");
        let needs = |e: &Entry| self.metas(e).iter().any(|m| m.needs.iter().any(|n| n.id == "sodium"));
        let (own, others): (Vec<_>, Vec<_>) = self.entries.iter().filter(|e| is(e) || needs(e)).map(|e| (e.file.clone(), is(e))).partition(|x| x.1);
        for (file, sodium) in own.into_iter().chain(others) {
            self.turn_off(&file, if sodium { "the Intel graphics driver is too old for it, update the driver" } else { "it needs Sodium, and the Intel graphics driver is too old for that" });
        }
    }

    /// Everything that is loadable, by mod id.
    fn present(&self) -> HashMap<String, Vec<String>> {
        let mut out: HashMap<String, Vec<String>> = HashMap::new();
        for e in &self.entries {
            for m in self.metas(e) {
                for id in std::iter::once(&m.id).chain(&m.provides) {
                    out.entry(id.clone()).or_default().push(m.version.clone());
                }
            }
            for (id, version) in &e.jar.nested {
                out.entry(id.clone()).or_default().push(version.clone());
            }
        }
        out
    }

    /// Add missing required mods and line up versions until nothing is left
    /// to complain about. Each step adds, swaps or removes a mod and no
    /// repair is tried twice, so this always ends.
    async fn settle(&mut self) {
        let mut tried: HashSet<String> = HashSet::new();
        for _ in 0..200 {
            let Some((file, need, breaks)) = self.first_problem() else { return };
            let present = self.present().contains_key(&need.id);
            let key = |what: &str, on: &str| format!("{what}|{on}|{}|{}", need.id, need.wants());

            if breaks {
                // The other mod is the one that's out of date.
                let Some(other) = self.owner(&need.id) else {
                    self.turn_off(&file, &format!("it can't run together with {}", need.id));
                    continue;
                };
                if tried.insert(key("newest", &other)) && self.to_newest(&other).await {
                    continue;
                }
                let title = self.entries.iter().find(|e| e.file == file).map(|e| self.title(e)).unwrap_or_default();
                self.turn_off(&other, &format!("{title} can't run together with this version"));
                continue;
            }
            if !present {
                if tried.insert(key("add", &file)) && self.add_missing(&file, &need).await {
                    continue;
                }
                self.turn_off(&file, &format!("it needs {}, which has no {} build", need.id, self.target()));
                continue;
            }
            // The mod is there, but in the wrong version.
            if let Some(owner) = self.owner(&need.id) {
                if tried.insert(key("match", &owner)) && self.to_match(&owner, &need).await {
                    continue;
                }
            }
            if tried.insert(key("newest", &file)) && self.to_newest(&file).await {
                continue;
            }
            self.turn_off(&file, &format!("it needs {} {}", need.id, need.wants()));
        }
    }

    fn first_problem(&self) -> Option<(String, Need, bool)> {
        let present = self.present();
        for e in &self.entries {
            for m in self.metas(e) {
                for n in m.needs.iter().filter(|n| !is_builtin(&n.id)) {
                    if !present.get(&n.id).is_some_and(|vs| vs.iter().any(|v| n.accepts(v))) {
                        return Some((e.file.clone(), n.clone(), false));
                    }
                }
                for n in m.breaks.iter().filter(|n| !is_builtin(&n.id) && n.id != m.id) {
                    if present.get(&n.id).is_some_and(|vs| vs.iter().any(|v| n.surely_accepts(v))) {
                        return Some((e.file.clone(), n.clone(), true));
                    }
                }
            }
        }
        None
    }

    fn owner(&self, id: &str) -> Option<String> {
        self.entries
            .iter()
            .find(|e| self.metas(e).iter().any(|m| m.id == id || m.provides.iter().any(|p| p == id)))
            .map(|e| e.file.clone())
    }

    /// Modrinth's page for an installed jar.
    async fn build_of(&mut self, file: &str) -> Option<Build> {
        let hash = self.entries.iter().find(|e| e.file == file)?.sha1.clone();
        if !self.known.contains_key(&hash) {
            let all: Vec<String> = self.entries.iter().map(|e| e.sha1.clone()).filter(|h| !self.known.contains_key(h)).collect();
            self.known.extend(content::modrinth_by_hash(self.http, &all).await.ok()?);
        }
        self.known.get(&hash).cloned()
    }

    async fn to_newest(&mut self, file: &str) -> bool {
        self.to_match(file, &Need::default()).await
    }

    /// Move `file` to its newest build that `need` accepts.
    async fn to_match(&mut self, file: &str, need: &Need) -> bool {
        let Some(now) = self.build_of(file).await else { return false };
        let builds = content::modrinth_builds(self.http, &now.project_id, &self.loader, &self.mc).await.unwrap_or_default();
        match pick(builds, need) {
            Some(b) if b.sha1 != now.sha1 => self.swap(file, b).await,
            _ => false,
        }
    }

    async fn add_missing(&mut self, file: &str, need: &Need) -> bool {
        // What the author lists as required on Modrinth comes first; the mod
        // id as a page name is the fallback and must prove itself.
        let listed = self.build_of(file).await.map(|b| b.requires).unwrap_or_default();
        let mut here: HashSet<String> = HashSet::new();
        for e in &self.entries {
            if let Some(b) = self.known.get(&e.sha1) {
                here.insert(b.project_id.clone());
            }
        }
        let mut added = false;
        for project in listed.into_iter().filter(|p| !here.contains(p)) {
            added |= self.add(&project, None).await;
        }
        if self.present().contains_key(&need.id) {
            return true;
        }
        for slug in slug_for(&need.id) {
            if self.add(&slug, Some(need)).await {
                return true;
            }
        }
        // Something was added but not this id: the next round decides.
        added && self.present().contains_key(&need.id)
    }

    async fn add(&mut self, project: &str, must_be: Option<&Need>) -> bool {
        let builds = content::modrinth_builds(self.http, project, &self.loader, &self.mc).await.unwrap_or_default();
        let Some(build) = pick(builds, must_be.unwrap_or(&Need::default())) else { return false };
        if self.entries.iter().any(|e| e.file == build.file_name) {
            return false;
        }
        let Some(new) = self.fetch(&build).await else { return false };
        let is_it = must_be.is_none_or(|n| {
            self.metas(&new).iter().any(|m| m.id == n.id || m.provides.contains(&n.id)) || new.jar.nested.iter().any(|x| x.0 == n.id)
        });
        if self.mismatch(&new).is_some() || !is_it {
            let _ = std::fs::remove_file(self.dir().join(&new.file));
            return false;
        }
        let (title, icon) = content::modrinth_title(self.http, &build.project_id).await.unwrap_or_else(|| (self.title(&new), String::new()));
        (self.say)(&format!("Adding {title}..."));
        self.record(None, SpaceMod {
            project_id: format!("modrinth:{}", build.project_id),
            title: title.clone(),
            icon_url: icon,
            version_number: build.version_number.clone(),
            file_name: new.file.clone(),
            kind: "mod".into(),
            world: None,
            disabled: None,
        });
        self.known.insert(new.sha1.clone(), build);
        self.entries.push(new);
        self.report.added.push(title);
        true
    }

    async fn raise_loader(&mut self, pinned: Option<&str>) {
        // With none pinned, launch takes the newest by itself.
        let Some(pinned) = pinned else { return };
        // Quilt answers Fabric's version checks itself.
        let ids: &[&str] = match self.loader.as_str() {
            "quilt" => &["quilt_loader"],
            "forge" => &["forge"],
            "neoforge" => &["neoforge", "forge"],
            _ => &["fabricloader", "fabric-loader"],
        };
        for _ in 0..self.entries.len() + 1 {
            let mut needs: Vec<(String, Need)> = Vec::new();
            for e in &self.entries {
                for n in self.metas(e).iter().flat_map(|m| &m.needs).filter(|n| ids.contains(&n.id.as_str())) {
                    needs.push((e.file.clone(), n.clone()));
                }
            }
            let fits = |v: &str| needs.iter().all(|(_, n)| n.accepts(v));
            if fits(pinned) {
                return;
            }
            let Ok(list) = crate::loaders::versions(self.http, &self.loader, &self.mc).await else { return };
            if let Some(v) = list.iter().find(|v| !crate::loaders::is_preview(v) && fits(v)).or_else(|| list.iter().find(|v| fits(v))) {
                self.report.loader_version = Some(v.clone());
                let v = v.clone();
                let _ = spaces::modify_space(self.root, &self.id, |s| {
                    s.loader_version = Some(v);
                    s.installed_version_id = None;
                    Ok(())
                });
                return;
            }
            // No single loader suits them all: drop the pickiest and retry.
            let Some(top) = crate::loaders::newest(&list) else { return };
            let Some((file, need)) = needs.iter().find(|(_, n)| !n.accepts(&top)).cloned() else { return };
            self.turn_off(&file, &format!("it needs {} {}", need.id, need.wants()));
        }
    }

    fn java(&self) -> u32 {
        let compiled = self.entries.iter().filter(|e| !self.metas(e).is_empty()).map(|e| e.jar.java).max().unwrap_or(0);
        let needs: Vec<&Need> = self
            .entries
            .iter()
            .flat_map(|e| self.metas(e).into_iter().flat_map(|m| &m.needs).chain(&e.jar.nested_java))
            .filter(|n| n.id == "java")
            .collect();
        let floor = |n: &Need| (8..=40).find(|v| n.accepts(&v.to_string())).unwrap_or(0);
        needs.into_iter().map(floor).max().unwrap_or(0).max(compiled)
    }
}

/// The newest build in the wanted range. Page versions don't always match the
/// version inside the jar, so the newest overall is the second guess.
fn pick(builds: Vec<Build>, need: &Need) -> Option<Build> {
    builds.iter().find(|b| need.accepts(&b.version_number)).or(builds.first()).cloned()
}

pub fn local_record(file: &str, title: &str) -> SpaceMod {
    SpaceMod {
        project_id: format!("local:{file}"),
        title: title.to_string(),
        icon_url: String::new(),
        version_number: String::new(),
        file_name: file.to_string(),
        kind: "mod".into(),
        world: None,
        disabled: None,
    }
}

fn read_entry(dir: &PathBuf, name: &str) -> Option<Entry> {
    if !name.to_lowercase().ends_with(".jar") {
        return None;
    }
    let path = dir.join(name);
    let raw = std::fs::read(&path).ok()?;
    use sha1::{Digest, Sha1};
    let sha1 = crate::download::hex(&Sha1::digest(&raw));
    // An unreadable jar stays: the game's own message about it is clearer.
    let jar = modmeta::read_jar(&path).unwrap_or_default();
    Some(Entry { file: name.to_string(), sha1, jar })
}
