//! Reads what a mod jar says about itself: its id, which loader it is for and
//! what it needs. Also the two version-range dialects those files use.

use serde_json::Value;
use std::cmp::Ordering;
use std::io::{Cursor, Read, Seek};
use std::path::Path;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Family {
    Fabric,
    Quilt,
    Forge,
    NeoForge,
    /// Forge for Minecraft 1.12.2 and older (mcmod.info).
    OldForge,
}

#[derive(Debug, Clone, Default)]
pub struct Need {
    pub id: String,
    /// Any of these ranges is fine; empty means any version.
    pub ranges: Vec<String>,
    pub maven: bool,
}

impl Need {
    /// Ranges we can't read count as satisfied: a parsing gap must never
    /// switch off a mod that works.
    pub fn accepts(&self, version: &str) -> bool {
        self.ranges.is_empty()
            || self.ranges.iter().any(|r| {
                if self.maven { maven_range(r, version) } else { fabric_range(r, version) }.unwrap_or(true)
            })
    }
    /// The other way round, for "breaks": only a range we understood counts.
    pub fn surely_accepts(&self, version: &str) -> bool {
        self.ranges.is_empty()
            || self.ranges.iter().any(|r| {
                r == "*" || if self.maven { maven_range(r, version) } else { fabric_range(r, version) } == Some(true)
            })
    }
    pub fn wants(&self) -> String {
        self.ranges.join(" or ")
    }
}

#[derive(Debug, Clone)]
pub struct Meta {
    pub family: Family,
    pub id: String,
    pub name: String,
    pub version: String,
    pub provides: Vec<String>,
    pub needs: Vec<Need>,
    pub breaks: Vec<Need>,
    nested: Vec<String>,
}

#[derive(Debug, Clone, Default)]
pub struct Jar {
    pub metas: Vec<Meta>,
    /// (mod id, version) of everything packed inside this jar.
    pub nested: Vec<(String, String)>,
    /// `java` requirements of the packed-in mods.
    pub nested_java: Vec<Need>,
    /// Java version most of its classes are compiled for; 0 when unknown.
    pub java: u32,
}

pub fn read_jar(path: &Path) -> Result<Jar, String> {
    let file = std::fs::File::open(path).map_err(|e| e.to_string())?;
    read(std::io::BufReader::new(file), 0)
}

fn read<R: Read + Seek>(reader: R, depth: u8) -> Result<Jar, String> {
    let mut zip = zip::ZipArchive::new(reader).map_err(|e| e.to_string())?;
    let mut jar = Jar::default();
    if let Some(m) = text(&mut zip, "fabric.mod.json").and_then(|s| fabric_meta(&s)) {
        jar.metas.push(m);
    }
    if let Some(m) = text(&mut zip, "quilt.mod.json").and_then(|s| quilt_meta(&s)) {
        jar.metas.push(m);
    }
    let manifest_version = text(&mut zip, "META-INF/MANIFEST.MF").and_then(|s| {
        s.lines().find_map(|l| l.strip_prefix("Implementation-Version:").map(|v| v.trim().to_string()))
    });
    for (name, family) in [("META-INF/neoforge.mods.toml", Family::NeoForge), ("META-INF/mods.toml", Family::Forge)] {
        if let Some(raw) = text(&mut zip, name) {
            jar.metas.extend(forge_metas(&raw, family, manifest_version.as_deref().unwrap_or("")));
        }
    }
    if jar.metas.is_empty() {
        if let Some(m) = text(&mut zip, "mcmod.info").and_then(|s| old_forge_meta(&s)) {
            jar.metas.push(m);
        }
    }

    if depth == 0 {
        jar.java = class_java(&mut zip);
    }
    if depth < 3 {
        let mut inner: Vec<String> = jar.metas.iter().flat_map(|m| m.nested.clone()).collect();
        inner.extend(zip.file_names().filter(|n| n.starts_with("META-INF/jarjar/") && n.ends_with(".jar")).map(str::to_string));
        inner.sort();
        inner.dedup();
        for name in inner {
            let Some(bytes) = bytes(&mut zip, &name) else { continue };
            let Ok(child) = read(Cursor::new(bytes), depth + 1) else { continue };
            for m in &child.metas {
                jar.nested_java.extend(m.needs.iter().filter(|n| n.id == "java").cloned());
                jar.nested.push((m.id.clone(), m.version.clone()));
                jar.nested.extend(m.provides.iter().map(|p| (p.clone(), m.version.clone())));
            }
            jar.nested.extend(child.nested);
            jar.nested_java.extend(child.nested_java);
        }
    }
    Ok(jar)
}

fn bytes<R: Read + Seek>(zip: &mut zip::ZipArchive<R>, name: &str) -> Option<Vec<u8>> {
    let mut out = Vec::new();
    zip.by_name(name).ok()?.take(128 * 1024 * 1024).read_to_end(&mut out).ok()?;
    Some(out)
}

fn text<R: Read + Seek>(zip: &mut zip::ZipArchive<R>, name: &str) -> Option<String> {
    let raw = bytes(zip, name)?;
    Some(String::from_utf8_lossy(&raw).trim_start_matches('\u{feff}').to_string())
}

/// Some mods ship a few classes for a newer Java, so look at a sample and
/// take the version at least half of them need.
fn class_java<R: Read + Seek>(zip: &mut zip::ZipArchive<R>) -> u32 {
    let names: Vec<String> = zip
        .file_names()
        .filter(|n| n.ends_with(".class") && !n.starts_with("META-INF/") && !n.ends_with("-info.class"))
        .map(str::to_string)
        .collect();
    let mut found: Vec<u32> = Vec::new();
    for name in names.iter().step_by((names.len() / 24).max(1)) {
        let mut head = [0u8; 8];
        if let Ok(mut f) = zip.by_name(name) {
            if f.read_exact(&mut head).is_ok() && head[..4] == [0xCA, 0xFE, 0xBA, 0xBE] {
                found.push(u32::from(u16::from_be_bytes([head[6], head[7]])).saturating_sub(44));
            }
        }
    }
    found.sort_unstable();
    found.get(found.len() / 2).copied().unwrap_or(0)
}

/// Fabric reads these files leniently: raw line breaks inside strings are common.
fn lenient_json(raw: &str) -> Option<Value> {
    serde_json::from_str(raw).ok().or_else(|| {
        let clean: String = raw.chars().map(|c| if c.is_control() { ' ' } else { c }).collect();
        serde_json::from_str(&clean).ok()
    })
}

fn string(v: &Value, key: &str) -> String {
    v.get(key).and_then(Value::as_str).unwrap_or("").to_string()
}

fn strings(v: Option<&Value>) -> Vec<String> {
    match v {
        Some(Value::String(s)) => vec![s.clone()],
        Some(Value::Array(a)) => a.iter().filter_map(|x| x.as_str().map(str::to_string)).collect(),
        _ => vec![],
    }
}

fn fabric_meta(raw: &str) -> Option<Meta> {
    let v = lenient_json(raw)?;
    let v = v.as_array().and_then(|a| a.first()).cloned().unwrap_or(v);
    let id = string(&v, "id");
    if id.is_empty() {
        return None;
    }
    let table = |key: &str| -> Vec<Need> {
        v.get(key)
            .and_then(Value::as_object)
            .map(|o| {
                o.iter()
                    .map(|(id, r)| Need { id: id.clone(), ranges: strings(Some(r)), maven: false })
                    .collect()
            })
            .unwrap_or_default()
    };
    let name = string(&v, "name");
    Some(Meta {
        family: Family::Fabric,
        name: if name.is_empty() { id.clone() } else { name },
        version: string(&v, "version"),
        provides: strings(v.get("provides")),
        needs: table("depends"),
        breaks: table("breaks"),
        nested: v
            .get("jars")
            .and_then(Value::as_array)
            .map(|a| a.iter().map(|j| string(j, "file")).filter(|f| !f.is_empty()).collect())
            .unwrap_or_default(),
        id,
    })
}

fn quilt_meta(raw: &str) -> Option<Meta> {
    let v = lenient_json(raw)?;
    let q = v.get("quilt_loader")?;
    let id = string(q, "id");
    if id.is_empty() {
        return None;
    }
    let needs = q
        .get("depends")
        .and_then(Value::as_array)
        .map(|a| {
            a.iter()
                .filter_map(|d| match d {
                    Value::String(s) => Some(Need { id: s.rsplit(':').next()?.into(), ..Default::default() }),
                    // "optional" and "unless" entries can't be judged from here.
                    Value::Object(o) if !o.contains_key("unless") && !o.get("optional").and_then(Value::as_bool).unwrap_or(false) => Some(Need {
                        id: string(d, "id").rsplit(':').next()?.into(),
                        // Quilt's object form ({"any": [...]}) reads as "any version".
                        ranges: strings(d.get("versions")),
                        maven: false,
                    }),
                    _ => None,
                })
                .filter(|n| !n.id.is_empty())
                .collect()
        })
        .unwrap_or_default();
    let name = q.get("metadata").map(|m| string(m, "name")).unwrap_or_default();
    Some(Meta {
        family: Family::Quilt,
        name: if name.is_empty() { id.clone() } else { name },
        version: string(q, "version"),
        provides: q
            .get("provides")
            .and_then(Value::as_array)
            .map(|a| a.iter().map(|p| p.as_str().map(str::to_string).unwrap_or_else(|| string(p, "id"))).collect())
            .unwrap_or_default(),
        needs,
        breaks: vec![],
        nested: strings(q.get("jars")),
        id,
    })
}

fn forge_metas(raw: &str, family: Family, jar_version: &str) -> Vec<Meta> {
    let Ok(t) = raw.parse::<toml::Table>() else { return vec![] };
    let get = |t: &toml::Table, k: &str| t.get(k).and_then(|x| x.as_str()).unwrap_or("").to_string();
    let deps = t.get("dependencies").and_then(|d| d.as_table());
    t.get("mods")
        .and_then(|m| m.as_array())
        .map(|mods| {
            mods.iter()
                .filter_map(|m| m.as_table())
                .filter(|m| !get(m, "modId").is_empty())
                .map(|m| {
                    let id = get(m, "modId");
                    let list: Vec<&toml::Table> = deps
                        .and_then(|d| d.get(&id))
                        .and_then(|d| d.as_array())
                        .map(|a| a.iter().filter_map(|x| x.as_table()).collect())
                        .unwrap_or_default();
                    let pick = |kind: &str| -> Vec<Need> {
                        list.iter()
                            .filter(|d| get(d, "side") != "SERVER")
                            .filter(|d| {
                                let ty = get(d, "type").to_lowercase();
                                let ty = if !ty.is_empty() {
                                    ty
                                } else if d.get("mandatory").and_then(|x| x.as_bool()).unwrap_or(true) {
                                    "required".into()
                                } else {
                                    "optional".into()
                                };
                                ty == kind
                            })
                            .map(|d| {
                                let range = get(d, "versionRange");
                                Need {
                                    id: get(d, "modId"),
                                    ranges: if range.is_empty() || range.contains("${") { vec![] } else { vec![range] },
                                    maven: true,
                                }
                            })
                            .collect()
                    };
                    let version = get(m, "version");
                    let name = get(m, "displayName");
                    Meta {
                        family,
                        name: if name.is_empty() { id.clone() } else { name },
                        version: if version.contains("${") || version.is_empty() { jar_version.to_string() } else { version },
                        provides: vec![],
                        needs: pick("required"),
                        breaks: pick("incompatible"),
                        nested: vec![],
                        id,
                    }
                })
                .collect()
        })
        .unwrap_or_default()
}

fn old_forge_meta(raw: &str) -> Option<Meta> {
    let v = lenient_json(raw)?;
    let first = v.as_array().or_else(|| v.get("modList").and_then(Value::as_array))?.first()?.clone();
    let id = string(&first, "modid");
    if id.is_empty() {
        return None;
    }
    // This field is often wrong in the last digit or never filled in, so it
    // only says something when the major version differs .
    let mc = string(&first, "mcversion");
    let line: Vec<&str> = mc.split('.').collect();
    let clean = line.len() >= 2 && line.iter().all(|p| !p.is_empty() && p.chars().all(|c| c.is_ascii_digit()));
    let name = string(&first, "name");
    Some(Meta {
        family: Family::OldForge,
        name: if name.is_empty() { id.clone() } else { name },
        version: string(&first, "version"),
        provides: vec![],
        needs: if clean {
            vec![Need { id: "minecraft".into(), ranges: vec![format!("{}.{}.x", line[0], line[1])], maven: false }]
        } else {
            vec![]
        },
        breaks: vec![],
        nested: vec![],
        id,
    })
}

// ---------------------------------------------------------------------------
// versions

struct Ver {
    nums: Vec<u64>,
    pre: Option<String>,
}

fn parse(v: &str) -> Option<Ver> {
    let v = v.trim().trim_start_matches(['v', 'V']);
    let v = v.split('+').next().unwrap_or(v);
    let (core, pre) = match v.split_once('-') {
        Some((c, p)) => (c, Some(p.to_string())),
        None => (v, None),
    };
    let nums = core.split('.').map(|p| p.parse::<u64>().ok()).collect::<Option<Vec<_>>>()?;
    Some(Ver { nums, pre })
}

fn cmp(a: &Ver, b: &Ver) -> Ordering {
    for i in 0..a.nums.len().max(b.nums.len()) {
        let o = a.nums.get(i).unwrap_or(&0).cmp(b.nums.get(i).unwrap_or(&0));
        if o != Ordering::Equal {
            return o;
        }
    }
    match (&a.pre, &b.pre) {
        (None, None) => Ordering::Equal,
        // "1.0-beta" comes before "1.0"
        (None, Some(_)) => Ordering::Greater,
        (Some(_), None) => Ordering::Less,
        (Some(x), Some(y)) => {
            let (mut x, mut y) = (x.split('.').filter(|s| !s.is_empty()), y.split('.').filter(|s| !s.is_empty()));
            loop {
                match (x.next(), y.next()) {
                    (None, None) => return Ordering::Equal,
                    (None, Some(_)) => return Ordering::Less,
                    (Some(_), None) => return Ordering::Greater,
                    (Some(p), Some(q)) => {
                        let o = match (p.parse::<u64>(), q.parse::<u64>()) {
                            (Ok(p), Ok(q)) => p.cmp(&q),
                            (Ok(_), Err(_)) => Ordering::Less,
                            (Err(_), Ok(_)) => Ordering::Greater,
                            _ => p.cmp(q),
                        };
                        if o != Ordering::Equal {
                            return o;
                        }
                    }
                }
            }
        }
    }
}

/// Orders two versions; ones that aren't plain numbers count as oldest.
pub fn newer(a: &str, b: &str) -> Ordering {
    match (parse(a), parse(b)) {
        (Some(a), Some(b)) => cmp(&a, &b),
        (Some(_), None) => Ordering::Greater,
        (None, Some(_)) => Ordering::Less,
        _ => Ordering::Equal,
    }
}

/// Fabric's syntax: ">=1.21 <1.21.2", "~1.20", "^1", "1.21.x", "*".
pub fn fabric_range(range: &str, version: &str) -> Option<bool> {
    let v = parse(version)?;
    for term in range.split_whitespace() {
        let (op, rest) = [">=", "<=", ">", "<", "=", "~", "^"]
            .iter()
            .find_map(|op| term.strip_prefix(op).map(|r| (*op, r)))
            .unwrap_or(("", term));
        if rest == "*" || rest.is_empty() {
            continue;
        }
        let parts: Vec<&str> = rest.split('.').collect();
        if let Some(wild) = parts.iter().position(|p| matches!(*p, "x" | "X" | "*")) {
            let nums = parts[..wild].iter().map(|p| p.parse::<u64>().ok()).collect::<Option<Vec<_>>>()?;
            if nums.iter().enumerate().any(|(i, n)| v.nums.get(i).unwrap_or(&0) != n) {
                return Some(false);
            }
            continue;
        }
        let r = parse(rest)?;
        let o = cmp(&v, &r);
        let same = |count: usize| (0..count).all(|i| v.nums.get(i).unwrap_or(&0) == r.nums.get(i).unwrap_or(&0));
        let ok = match op {
            ">=" => o != Ordering::Less,
            "<=" => o != Ordering::Greater,
            ">" => o == Ordering::Greater,
            "<" => o == Ordering::Less,
            "~" => o != Ordering::Less && same(2),
            "^" => o != Ordering::Less && same(1),
            _ => o == Ordering::Equal,
        };
        if !ok {
            return Some(false);
        }
    }
    Some(true)
}

/// Forge's syntax: "[1.20,1.21)", "[47,)", "(,2.0]", "[1.20.1]". A bare
/// version is only a recommendation there.
pub fn maven_range(range: &str, version: &str) -> Option<bool> {
    let range = range.trim();
    if range.is_empty() || range == "*" || !range.starts_with(['[', '(']) {
        return Some(true);
    }
    let v = loose(version)?;
    let mut rest = range;
    while let Some(start) = rest.find(['[', '(']) {
        let end = start + rest[start..].find([']', ')'])?;
        let (open, close) = (rest.as_bytes()[start], rest.as_bytes()[end]);
        let body = &rest[start + 1..end];
        let ok = match body.split_once(',') {
            None => cmp(&v, &loose(body)?) == Ordering::Equal,
            Some((lo, hi)) => {
                let low = lo.trim().is_empty() || {
                    let o = cmp(&v, &loose(lo)?);
                    o == Ordering::Greater || open == b'[' && o == Ordering::Equal
                };
                let high = hi.trim().is_empty() || {
                    let o = cmp(&v, &loose(hi)?);
                    o == Ordering::Less || close == b']' && o == Ordering::Equal
                };
                low && high
            }
        };
        if ok {
            return Some(true);
        }
        rest = &rest[end + 1..];
    }
    Some(false)
}

/// Forge mod versions come as "1.20.1-2.3.4", "mc1.21-0.5" and worse. Only
/// plain ones are compared.
fn loose(v: &str) -> Option<Ver> {
    let p = parse(v)?;
    // "1.20.1-2.3.4": which half counts is anyone's guess.
    if p.pre.as_deref().is_some_and(|s| s.starts_with(|c: char| c.is_ascii_digit()) && s.contains('.')) {
        return None;
    }
    Some(p)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fabric_ranges() {
        for (range, version, want) in [
            (">=1.21 <1.21.2", "1.21.1", true),
            (">=1.21 <1.21.2", "1.21.2", false),
            ("~1.20.1", "1.20.4", true),
            ("~1.20.1", "1.21", false),
            ("1.19.4", "1.21.1", false),
            ("1.21.x", "1.21.8", true),
            ("1.21.x", "1.20", false),
            ("^0.92", "0.99.1", true),
            ("*", "1.8.9", true),
            (">=1.21.2-", "1.21.2", true),
            ("<1.21.2-", "1.21.1", true),
            (">=0.19.5", "0.19.4", false),
            (">=1.0.0-beta.2", "1.0.0-beta.10", true),
            (">=0.5.8+mc1.20.1", "0.5.11+mc1.20.1", true),
        ] {
            assert_eq!(fabric_range(range, version), Some(want), "{range} vs {version}");
        }
        assert_eq!(fabric_range(">=weird", "1.0"), None);
    }

    #[test]
    fn maven_ranges() {
        for (range, version, want) in [
            ("[1.20,1.21)", "1.20.1", true),
            ("[1.20,1.21)", "1.21", false),
            ("[47,)", "47.2.0", true),
            ("[47.3,)", "47.2.0", false),
            ("(,2.0]", "2.0", true),
            ("[1.20.1]", "1.20.1", true),
            ("[1.20.1]", "1.20.2", false),
            ("[1.18],[1.19.2,1.20)", "1.19.4", true),
            ("1.20.1", "1.16.5", true),
        ] {
            assert_eq!(maven_range(range, version), Some(want), "{range} vs {version}");
        }
        assert_eq!(maven_range("[1.0,)", "1.20.1-2.3.4"), None);
    }

    #[test]
    fn metadata_survives_sloppy_files() {
        let m = fabric_meta("{\"id\":\"a\",\"version\":\"1\",\"description\":\"two\nlines\",\"depends\":{\"minecraft\":[\"1.20\",\"1.20.1\"]}}").unwrap();
        assert!(m.needs[0].accepts("1.20.1") && !m.needs[0].accepts("1.21"));
        let f = forge_metas("[[mods]]\nmodId=\"b\"\nversion=\"${file.jarVersion}\"\n[[dependencies.b]]\nmodId=\"forge\"\nmandatory=true\nversionRange=\"[47,)\"\nside=\"BOTH\"\n[[dependencies.b]]\nmodId=\"jei\"\nmandatory=false\n", Family::Forge, "3.1");
        assert_eq!((f[0].version.as_str(), f[0].needs.len()), ("3.1", 1));
        let o = old_forge_meta(r#"[{"modid":"c","mcversion":"1.8.9"}]"#).unwrap();
        assert!(o.needs[0].accepts("1.8") && !o.needs[0].accepts("1.12.2"));
        assert!(old_forge_meta(r#"[{"modid":"c","mcversion":"${mcversion}"}]"#).unwrap().needs.is_empty());
    }
}
