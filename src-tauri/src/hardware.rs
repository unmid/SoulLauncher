//! Hardware scan + FPS optimization presets.
//! Applies either JVM flags or Minecraft's own options.txt (render distance,
//! particles, vsync...) inside the Space before launch.

use serde::{Deserialize, Serialize};
use std::path::PathBuf;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HardwareInfo {
    pub cpu_name: String,
    pub cpu_cores: u32,
    pub ram_total_gb: f64,
    pub gpu_name: String,
    /// Minecraft 26 and newer are moving to Vulkan; old cards don't have it.
    #[serde(default)]
    pub vulkan: bool,
}

/// Recommended memory (GB) for this PC: a quarter of the system RAM,
/// clamped to a sane Minecraft range.
pub fn recommended_ram(ram_total_gb: f64) -> u32 {
    ((ram_total_gb / 4.0).round() as u32).clamp(4, 12)
}

/// Drivers that support Vulkan install its loader system-wide.
pub fn has_vulkan() -> bool {
    if !cfg!(windows) {
        return true;
    }
    let windows = std::env::var_os("SystemRoot").map(PathBuf::from).unwrap_or_else(|| "C:/Windows".into());
    windows.join("System32").join("vulkan-1.dll").exists()
}

/// Sodium refuses to start with the Intel drivers for 3rd and 4th generation
/// chips before 10.18.10.5161, and hangs when its check is skipped.
/// Looked up once, and only where such a driver is installed at all.
pub fn intel_driver_too_old_for_sodium() -> bool {
    static OLD: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    #[cfg(windows)]
    return *OLD.get_or_init(|| {
        let windows = std::env::var_os("SystemRoot").map(PathBuf::from).unwrap_or_else(|| "C:/Windows".into());
        if !windows.join("System32").join("ig7icd64.dll").exists() {
            return false;
        }
        let script = "Get-CimInstance Win32_VideoController | ForEach-Object { $_.PNPDeviceID + ' ' + $_.DriverVersion }";
        let mut cmd = std::process::Command::new("powershell");
        cmd.args(["-NoProfile", "-NonInteractive", "-Command", script]);
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(0x08000000); // CREATE_NO_WINDOW
        cmd.output().is_ok_and(|out| old_intel_only(&String::from_utf8_lossy(&out.stdout)))
    });
    #[cfg(not(windows))]
    *OLD.get_or_init(|| false)
}

/// One graphics card per line: device id and driver version. With a second
/// card from AMD or NVIDIA the game most likely runs on that one.
fn old_intel_only(cards: &str) -> bool {
    let cards = cards.to_uppercase();
    let old = |l: &str| {
        let build = l.rsplit_once(" 10.18.10.").and_then(|(_, b)| b.trim().parse::<u32>().ok());
        l.contains("VEN_8086") && build.is_some_and(|b| b < 5161)
    };
    cards.lines().any(old) && !cards.contains("VEN_10DE") && !cards.contains("VEN_1002")
}

pub fn scan() -> HardwareInfo {
    let mut info = HardwareInfo {
        cpu_name: String::new(),
        cpu_cores: std::thread::available_parallelism()
            .map(|n| n.get() as u32)
            .unwrap_or(4),
        ram_total_gb: 0.0,
        gpu_name: String::new(),
        vulkan: has_vulkan(),
    };
    #[cfg(windows)]
    {
        // One PowerShell call — JSON with CPU / RAM / GPU.
        let script = r#"
$c = Get-CimInstance Win32_Processor | Select-Object -First 1
$m = Get-CimInstance Win32_ComputerSystem
$g = Get-CimInstance Win32_VideoController | Where-Object { $_.Name -notmatch 'Remote|Virtual' } | Select-Object -First 1
[pscustomobject]@{ cpu = $c.Name; cores = $c.NumberOfLogicalProcessors; ram = [math]::Round($m.TotalPhysicalMemory / 1GB, 1); gpu = $g.Name } | ConvertTo-Json -Compress
"#;
        let mut cmd = std::process::Command::new("powershell");
        cmd.args(["-NoProfile", "-NonInteractive", "-Command", script]);
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(0x08000000); // CREATE_NO_WINDOW
        if let Ok(out) = cmd.output() {
            if let Ok(v) = serde_json::from_slice::<serde_json::Value>(&out.stdout) {
                if let Some(c) = v.get("cpu").and_then(|x| x.as_str()) {
                    info.cpu_name = c.trim().to_string();
                }
                if let Some(c) = v.get("cores").and_then(|x| x.as_u64()) {
                    info.cpu_cores = c as u32;
                }
                if let Some(r) = v.get("ram").and_then(|x| x.as_f64()) {
                    info.ram_total_gb = r;
                }
                if let Some(g) = v.get("gpu").and_then(|x| x.as_str()) {
                    info.gpu_name = g.trim().to_string();
                }
            }
        }
    }
    if info.ram_total_gb <= 0.0 {
        info.ram_total_gb = 8.0;
    }
    if info.cpu_name.is_empty() {
        info.cpu_name = "Unknown CPU".into();
    }
    if info.gpu_name.is_empty() {
        info.gpu_name = "Unknown GPU".into();
    }
    info
}

/// Aikar-style tuned JVM flags for Minecraft. `performance` uses the full set.
pub fn jvm_flags(mode: &str) -> String {
    let base = [
        // Java 8 to 25 don't all know the same options.
        "-XX:+IgnoreUnrecognizedVMOptions",
        "-XX:+UseG1GC",
        "-XX:+ParallelRefProcEnabled",
        "-XX:MaxGCPauseMillis=200",
        "-XX:+UnlockExperimentalVMOptions",
        "-XX:+DisableExplicitGC",
        "-XX:+AlwaysPreTouch",
    ];
    let extra = [
        "-XX:G1NewSizePercent=30",
        "-XX:G1MaxNewSizePercent=40",
        "-XX:G1HeapRegionSize=8M",
        "-XX:G1ReservePercent=20",
        "-XX:G1HeapWastePercent=5",
        "-XX:G1MixedGCCountTarget=4",
        "-XX:InitiatingHeapOccupancyPercent=15",
        "-XX:G1MixedGCLiveThresholdPercent=90",
        "-XX:G1RSetUpdatingPauseTimePercent=5",
        "-XX:SurvivorRatio=32",
        "-XX:+PerfDisableSharedMem",
        "-XX:MaxTenuringThreshold=1",
    ];
    match mode {
        "performance" => base.iter().chain(extra.iter()).cloned().collect::<Vec<_>>().join(" "),
        "balanced" => base.join(" "),
        _ => String::new(),
    }
}

/// Unless it should run on every launch, a preset is applied once per choice:
/// anything changed in the game afterwards has to stick.
pub fn apply_preset(space_dir: &PathBuf, mode: &str, render_distance: u32, mc: &str, every_launch: bool) -> Result<(), String> {
    if !matches!(mode, "balanced" | "performance") {
        return Ok(());
    }
    let marker = space_dir.join(".soul-preset");
    let now = format!("{mode} {render_distance} {mc}");
    if !every_launch && std::fs::read_to_string(&marker).is_ok_and(|old| old == now) && space_dir.join("options.txt").exists() {
        return Ok(());
    }
    apply_options_txt(space_dir, mode, render_distance, mc)?;
    std::fs::write(marker, now).map_err(|e| e.to_string())
}

/// Write the optimized options.txt into the Space folder.
/// Keeps already-user-set keys we do not manage.
fn apply_options_txt(space_dir: &PathBuf, mode: &str, render_distance: u32, mc: &str) -> Result<(), String> {
    let path = space_dir.join("options.txt");
    let mut lines: Vec<(String, String)> = Vec::new();
    if let Ok(raw) = std::fs::read_to_string(&path) {
        for line in raw.lines() {
            if let Some((k, v)) = line.split_once(':') {
                lines.push((k.to_string(), v.to_string()));
            }
        }
    }
    // 1.12.2 and older use other names and values.
    let old = crate::loaders::needs_legacy_fabric(mc) && !mc.starts_with("1.13");
    let fast = match mode {
        "performance" => true,
        "balanced" => false,
        _ => return Ok(()),
    };
    let pick = |a: &'static str, b: &'static str| if fast { a } else { b };
    let rd = render_distance.to_string();
    let mut managed: Vec<(&str, &str)> = vec![
        ("renderDistance", &rd),
        ("particles", pick("1", "0")),
        // Every version reads true/false here; newer ones reject numbers.
        ("ao", pick("false", "true")),
        ("maxFps", pick("260", "144")),
        ("enableVsync", "false"),
        ("mipmapLevels", pick("2", "4")),
    ];
    if old {
        managed.extend([("fancyGraphics", pick("false", "true")), ("renderClouds", pick("false", "fast")), ("useVbo", "true")]);
    } else {
        managed.extend([
            ("graphicsMode", pick("0", "1")),
            ("renderClouds", pick("\"false\"", "\"fast\"")),
            ("simulationDistance", pick("5", "8")),
            ("entityDistanceScaling", pick("0.75", "1.0")),
        ]);
    }

    for (k, v) in &managed {
        if let Some(slot) = lines.iter_mut().find(|(lk, _)| lk == k) {
            slot.1 = v.to_string();
        } else {
            lines.push((k.to_string(), v.to_string()));
        }
    }
    let out: String = lines
        .into_iter()
        .map(|(k, v)| format!("{k}:{v}\n"))
        .collect();
    std::fs::write(&path, out).map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_dir(tag: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!("soul-hw-{tag}-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn presets_use_the_configured_render_distance() {
        for mode in ["balanced", "performance"] {
            let dir = temp_dir(mode);
            std::fs::write(dir.join("options.txt"), "fov:70.0\nrenderDistance:12\n").unwrap();
            apply_options_txt(&dir, mode, 5, "1.21.1").unwrap();
            let raw = std::fs::read_to_string(dir.join("options.txt")).unwrap();
            assert!(raw.contains("renderDistance:5"), "{mode} ignored the setting: {raw}");
            assert!(raw.contains("fov:70.0"), "{mode} must keep unmanaged keys");
            let _ = std::fs::remove_dir_all(&dir);
        }
    }

    #[test]
    fn presets_speak_each_versions_language_and_apply_once() {
        let dir = temp_dir("versions");
        apply_preset(&dir, "performance", 6, "1.8.9", false).unwrap();
        let read = || std::fs::read_to_string(dir.join("options.txt")).unwrap();
        assert!(read().contains("fancyGraphics:false") && !read().contains("graphicsMode") && !read().contains("ao:0"));
        // A change made in the game survives the next launch...
        std::fs::write(dir.join("options.txt"), "renderDistance:9\n").unwrap();
        apply_preset(&dir, "performance", 6, "1.8.9", false).unwrap();
        assert_eq!(read(), "renderDistance:9\n");
        // ...until another preset is chosen.
        apply_preset(&dir, "balanced", 6, "1.8.9", false).unwrap();
        assert!(read().contains("renderDistance:6"));
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn old_intel_drivers_are_recognized() {
        let intel = |v: &str| format!("PCI\\VEN_8086&DEV_0152&SUBSYS_01 {v}\r\n");
        assert!(old_intel_only(&intel("10.18.10.4252")));
        assert!(!old_intel_only(&intel("10.18.10.5161")));
        assert!(!old_intel_only(&intel("31.0.101.2111")));
        assert!(!old_intel_only(&(intel("10.18.10.4252") + "PCI\\VEN_10DE&DEV_1C82 32.0.15.6094\r\n")));
        assert!(!old_intel_only(""));
    }

    #[test]
    fn unknown_presets_do_nothing() {
        let dir = temp_dir("off");
        std::fs::write(dir.join("options.txt"), "fov:70.0\n").unwrap();
        apply_options_txt(&dir, "off", 5, "1.21.1").unwrap();
        assert_eq!(std::fs::read_to_string(dir.join("options.txt")).unwrap(), "fov:70.0\n");
        let _ = std::fs::remove_dir_all(&dir);
    }
}
