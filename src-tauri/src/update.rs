//! Is there a newer release? Installing it is the updater plugin's job (src/updater.js).

use crate::remote::RELEASES_REPO;
use serde::Serialize;
use serde_json::Value;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateInfo {
    pub available: bool,
    pub latest: String,
    pub current: String,
    /// release page
    pub url: String,
    pub notes: String,
}

fn parse_semver(s: &str) -> Vec<u64> {
    s.trim_start_matches(['v', 'V'])
        .split('.')
        .map(|p| {
            p.chars()
                .take_while(|c| c.is_ascii_digit())
                .collect::<String>()
                .parse()
                .unwrap_or(0)
        })
        .collect()
}

/// Is `latest` strictly newer than `current`?
pub fn is_newer(current: &str, latest: &str) -> bool {
    let a = parse_semver(current);
    let b = parse_semver(latest);
    for i in 0..3 {
        let x = *a.get(i).unwrap_or(&0);
        let y = *b.get(i).unwrap_or(&0);
        if y != x {
            return y > x;
        }
    }
    false
}

/// Reads latest.json from the newest release. That is a plain download: the
/// GitHub API would allow only 60 requests an hour per network.
pub async fn check(http: &reqwest::Client, current: &str) -> Result<UpdateInfo, String> {
    let v: Value = http
        .get(format!("https://github.com/{RELEASES_REPO}/releases/latest/download/latest.json"))
        .header("User-Agent", "SoulLauncher")
        .send()
        .await
        .map_err(|e| format!("Can't reach GitHub: {e}"))?
        .error_for_status()
        .map_err(|e| format!("GitHub error: {e}"))?
        .json()
        .await
        .map_err(|e| e.to_string())?;
    parse(&v, current)
}

fn parse(v: &Value, current: &str) -> Result<UpdateInfo, String> {
    let latest = v["version"].as_str().ok_or("Bad release data")?.trim_start_matches('v').to_string();
    Ok(UpdateInfo {
        available: is_newer(current, &latest),
        current: current.to_string(),
        url: format!("https://github.com/{RELEASES_REPO}/releases/tag/v{latest}"),
        notes: v["notes"].as_str().unwrap_or("").chars().take(4000).collect(),
        latest,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_the_release_feed() {
        let v = serde_json::json!({ "version": "1.2.0", "notes": "New", "platforms": {} });
        let info = parse(&v, "1.1.1").unwrap();
        assert!(info.available && info.url.ends_with("/v1.2.0"));
        assert!(!parse(&v, "1.2.0").unwrap().available);
        assert!(parse(&serde_json::json!({ "message": "rate limit" }), "1.1.1").is_err());
    }

    #[test]
    fn semver_compare() {
        assert!(is_newer("3.0.0", "v3.1.0"));
        assert!(is_newer("3.0.0", "3.0.1"));
        assert!(!is_newer("3.0.0", "3.0.0"));
        assert!(!is_newer("3.1.0", "3.0.9"));
    }
}
