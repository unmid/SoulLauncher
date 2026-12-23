//! Turns a crashed game's log into one sentence a player can act on.

use std::path::Path;

pub fn explain(log_file: &Path) -> Option<String> {
    let raw = std::fs::read(log_file).ok()?;
    // Startup problems sit at the top, the crash itself at the bottom.
    let head = &raw[..raw.len().min(256 * 1024)];
    let tail = &raw[raw.len().saturating_sub(256 * 1024)..];
    let log = format!("{}\n{}", String::from_utf8_lossy(head), String::from_utf8_lossy(tail));
    reason(&log)
}

const OLD_INTEL: &str = "The Intel graphics driver is too old for Sodium. Update it from Intel's website, or play Soul Client 1.8.9, which works with it.";

fn reason(log: &str) -> Option<String> {
    let has = |s: &str| log.contains(s);
    let line = |s: &str| log.lines().find(|l| l.contains(s)).map(|l| clean(l));

    // Sodium shows its own dialog and logs only the driver it found.
    let old_intel = log.lines().filter(|l| l.contains("ig7icd")).filter_map(|l| l.split("10.18.10.").nth(1)).any(|b| {
        b.chars().take_while(char::is_ascii_digit).collect::<String>().parse::<u32>().is_ok_and(|b| b < 5161)
    });
    if old_intel && has("for Sodium") && !has("Sound engine started") {
        return Some(OLD_INTEL.into());
    }
    if has("Intel") && (has("driver") || has("Driver")) && has("Sodium") && (has("outdated") || has("too old") || has("not compatible") || has("PreLaunchChecks")) {
        return Some(OLD_INTEL.into());
    }
    if let Some(l) = log.lines().find(|l| l.contains("# C  [") && ["ig", "nvoglv", "atio", "atig"].iter().any(|d| l.to_lowercase().contains(&format!("[{d}")))) {
        let dll = l.split('[').nth(1).and_then(|x| x.split(['+', ']']).next()).unwrap_or("the driver");
        return Some(format!("The graphics driver crashed ({dll}). Update the driver, and turn off shaders if any are on."));
    }
    if has("OutOfMemoryError") || has("insufficient memory for the Java Runtime") || has("Could not reserve enough space") {
        return Some(if has("OutOfMemoryError") {
            "Minecraft ran out of memory. Give it more RAM in Settings, or lower the render distance.".into()
        } else {
            "This PC doesn't have enough free memory for the RAM set in Settings. Lower it or close other programs.".into()
        });
    }
    if has("There is not enough space on the disk") || has("No space left on device") {
        return Some("The disk is full. Free up some space and try again.".into());
    }
    if has("UnsupportedClassVersionError") {
        return Some(format!("A mod needs a newer Java. {}", line("UnsupportedClassVersionError").unwrap_or_default()));
    }
    if has("Pixel format not accelerated") || has("GLFW error 65542") || has("GLFW error 65543") || has("does not appear to support OpenGL") {
        return Some("This graphics card or driver doesn't offer the OpenGL version Minecraft needs. Update the driver or pick an older Minecraft version.".into());
    }
    if has("vkCreateInstance") || has("Failed to locate the Vulkan loader") || has("No Vulkan") || has("VK_ERROR") {
        return Some("This Minecraft version needs Vulkan, which this graphics card doesn't have. Pick an older Minecraft version.".into());
    }
    // Fabric lists exactly what to do; Forge names the mod.
    if let Some(at) = log.find("A potential solution has been determined") {
        let steps: Vec<String> = log[at..].lines().skip(1).take_while(|l| l.contains("- ")).take(3).map(clean).collect();
        if !steps.is_empty() {
            return Some(steps.join(" "));
        }
    }
    for hint in ["requires version", "requires any version of", "Missing or unsupported mandatory dependencies", "is missing the following mods", "breaks with", "Incompatible mods found"] {
        if let Some(l) = line(hint) {
            return Some(l);
        }
    }
    if let Some(l) = log.lines().find(|l| l.contains("Mixin apply for mod ") && l.contains("failed")) {
        let id = l.split("Mixin apply for mod ").nth(1)?.split_whitespace().next()?;
        return Some(format!("The mod \"{id}\" doesn't work with this setup. Turn it off or update it."));
    }
    // Forge and NeoForge put the mod's id in every stack frame.
    let mut frames = log.lines().skip_while(|l| !l.contains("Exception in thread \"main\"") && !l.contains("Failed to start Minecraft") && !l.contains("Caused by:"));
    if let Some(id) = frames.find_map(|l| {
        let id = l.split("TRANSFORMER/").nth(1)?.split('@').next()?;
        (!["minecraft", "forge", "neoforge"].contains(&id)).then_some(id)
    }) {
        return Some(format!("The mod \"{id}\" crashed the game. Try another version of it, or remove it."));
    }
    None
}

/// "[stdout] [12:00:01] [main/ERROR]: - Install x" -> "Install x"
fn clean(l: &str) -> String {
    let mut s = l.trim();
    while let Some(rest) = s.strip_prefix('[').and_then(|r| r.split_once(']')).map(|x| x.1) {
        s = rest.trim_start_matches(':').trim();
    }
    s.trim_start_matches(['-', '\t', ' ']).chars().take(240).collect()
}

#[cfg(test)]
mod tests {
    use super::reason;

    #[test]
    fn explains_common_crashes() {
        let fabric = "[stdout] [12:00:01] [main/ERROR]: Incompatible mods found!\n[stdout] A potential solution has been determined, this may resolve your problem:\n[stdout] \t - Replace mod 'Fabric Loader' (fabricloader) 0.19.4 with version 0.19.5 or later.\n[stdout] More details:";
        assert_eq!(reason(fabric).unwrap(), "Replace mod 'Fabric Loader' (fabricloader) 0.19.4 with version 0.19.5 or later.");
        assert!(reason("# C  [ig7icd64.dll+0x1234]").unwrap().contains("ig7icd64.dll"));
        assert!(reason("java.lang.OutOfMemoryError: Java heap space").unwrap().contains("RAM"));
        assert!(reason("Mixin apply for mod foo failed foo.mixins.json").unwrap().contains("\"foo\""));
        assert!(reason("Loaded configuration file for Sodium\nopenglIcdFilePath='ig7icd64.dll', openglIcdVersion=10.18.10.4252}").unwrap().contains("Intel"));
        assert!(reason("Loaded configuration file for Sodium\nopenglIcdFilePath='ig7icd64.dll', openglIcdVersion=10.18.10.5161}").is_none());
        let forge = "Exception in thread \"main\" java.lang.NoClassDefFoundError\n at TRANSFORMER/minecraft@1.20.1/a.b\n at TRANSFORMER/railways@1.7.4/x.y";
        assert!(reason(forge).unwrap().contains("\"railways\""));
        assert!(reason("Stopping!").is_none());
    }
}
