use serde::Deserialize;
use std::{io::Read, time::Duration};

pub const UA: &str = "OneClickLaboratory/OCL-Launcher/0.1";

#[derive(Deserialize)]
struct Release {
    tag_name: String,
    name: Option<String>,
    #[serde(default)]
    prerelease: bool,
    #[serde(default)]
    draft: bool,
    #[serde(default)]
    assets: Vec<Asset>,
}

#[derive(Deserialize)]
struct Asset {
    name: String,
    browser_download_url: String,
}

#[derive(Clone)]
pub struct Found {
    pub tag: String,
    pub asset_name: String,
    pub url: String,
}

pub fn agent() -> ureq::Agent {
    ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(15))
        .timeout_read(Duration::from_secs(30))
        .build()
}

/// Версия должна встречаться как отдельное число: «1.21.1» не должно совпадать с «1.21.11».
fn has_version(s: &str, v: &str) -> bool {
    let b = s.as_bytes();
    let mut start = 0;
    while let Some(i) = s[start..].find(v) {
        let a = start + i;
        let e = a + v.len();
        let before_ok = a == 0 || !(b[a - 1].is_ascii_digit() || b[a - 1] == b'.');
        let after_ok = e >= b.len()
            || (!b[e].is_ascii_digit()
                && !(b[e] == b'.' && b.get(e + 1).map_or(false, |c| c.is_ascii_digit())));
        if before_ok && after_ok {
            return true;
        }
        start = a + 1;
    }
    false
}

fn is_mod_jar(name: &str) -> bool {
    let n = name.to_lowercase();
    n.ends_with(".jar") && !["sources", "javadoc", "-dev", "-all"].iter().any(|x| n.contains(x))
}

/// Ищет в релизах (от новых к старым) jar под нужную версию Minecraft.
pub fn find(prerelease: bool, mc: &str) -> Result<Found, String> {
    let repo = crate::config::REPO;
    let url = format!("https://api.github.com/repos/{repo}/releases?per_page=50");
    let req = agent()
        .get(&url)
        .set("User-Agent", UA)
        .set("Accept", "application/vnd.github+json");
    let releases: Vec<Release> = match req.call() {
        Ok(r) => r.into_json().map_err(|e| format!("Не удалось разобрать ответ GitHub: {e}"))?,
        Err(ureq::Error::Status(404, _)) => {
            return Err(format!("Репозиторий {repo} не найден"))
        }
        Err(ureq::Error::Status(403, _)) | Err(ureq::Error::Status(429, _)) => {
            return Err("Лимит запросов GitHub. Подожди немного и попробуй снова".into())
        }
        Err(e) => return Err(format!("Нет связи с GitHub: {e}")),
    };

    for r in releases.iter().filter(|r| !r.draft && (prerelease || !r.prerelease)) {
        let jars: Vec<&Asset> = r.assets.iter().filter(|a| is_mod_jar(&a.name)).collect();
        let by_asset = jars.iter().find(|a| has_version(&a.name, mc));
        let release_matches = has_version(&r.tag_name, mc)
            || r.name.as_deref().map_or(false, |n| has_version(n, mc));
        let pick = by_asset.copied().or_else(|| if release_matches { jars.first().copied() } else { None });
        if let Some(a) = pick {
            return Ok(Found {
                tag: r.tag_name.clone(),
                asset_name: a.name.clone(),
                url: a.browser_download_url.clone(),
            });
        }
    }
    Err(format!("В релизах {repo} нет мода для Minecraft {mc}"))
}

pub fn download(url: &str, progress: &mut dyn FnMut(f32)) -> Result<Vec<u8>, String> {
    let resp = agent()
        .get(url)
        .set("User-Agent", UA)
        .call()
        .map_err(|e| format!("Ошибка загрузки: {e}"))?;
    let total: Option<u64> = resp.header("Content-Length").and_then(|s| s.parse().ok());
    let mut reader = resp.into_reader();
    let mut buf = Vec::new();
    let mut chunk = [0u8; 32 * 1024];
    loop {
        let n = reader.read(&mut chunk).map_err(|e| format!("Ошибка загрузки: {e}"))?;
        if n == 0 {
            break;
        }
        buf.extend_from_slice(&chunk[..n]);
        if let Some(t) = total.filter(|t| *t > 0) {
            progress((buf.len() as f32 / t as f32).min(1.0));
        }
    }
    Ok(buf)
}
