use serde::Deserialize;
use std::{io::Read, time::Duration};

/// Версия лаунчера — меняй только здесь (должна совпадать с числом в имени ocl-launcher-X.Y.Z.exe).
macro_rules! launcher_version {
    () => {
        "1.1.0"
    };
}
pub const VERSION: &str = launcher_version!();
pub const UA: &str = concat!("OneClickLaboratory/OCL-Launcher/", launcher_version!());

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
    #[serde(default)]
    size: Option<u64>,
}


#[derive(Clone)]
pub struct Found {
    pub tag: String,
    pub asset_name: String,
    pub url: String,
    /// Размер файла по данным GitHub — для проверки, что скачалось целиком.
    pub size: Option<u64>,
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

/// Разбирает тег вроде «v0.1.1», «0.1.1-beta» или «1.2.3+mc1.21.4» в числа [0, 1, 1].
/// Берётся первая группа из цифр и точек; всё после неё (суффиксы) игнорируется.
pub fn parse_ver(s: &str) -> Option<Vec<u64>> {
    let start = s.find(|c: char| c.is_ascii_digit())?;
    let part: String = s[start..]
        .chars()
        .take_while(|c| c.is_ascii_digit() || *c == '.')
        .collect();
    let nums: Vec<u64> = part
        .split('.')
        .filter(|p| !p.is_empty())
        .map(|p| p.parse().ok())
        .collect::<Option<_>>()?;
    if nums.is_empty() { None } else { Some(nums) }
}

fn cmp_ver(a: &[u64], b: &[u64]) -> std::cmp::Ordering {
    for i in 0..a.len().max(b.len()) {
        let (x, y) = (a.get(i).copied().unwrap_or(0), b.get(i).copied().unwrap_or(0));
        if x != y {
            return x.cmp(&y);
        }
    }
    std::cmp::Ordering::Equal
}

/// Тег `remote` новее, чем `local`? Если версию нельзя разобрать — просто сравниваем строки.
pub fn is_newer(remote: &str, local: &str) -> bool {
    match (parse_ver(remote), parse_ver(local)) {
        (Some(r), Some(l)) => cmp_ver(&r, &l).is_gt(),
        _ => remote.trim() != local.trim(),
    }
}

/// Какая версия мода сейчас стоит: из fabric.mod.json внутри jar, а если там
/// не число (например «${version}») — тег, который мы сами ставили раньше.
pub fn local_version(jar: Option<&str>, cfg_tag: Option<&str>) -> Option<String> {
    if let Some(j) = jar.filter(|j| parse_ver(j).is_some()) {
        return Some(j.to_string());
    }
    cfg_tag.or(jar).map(|s| s.to_string())
}

/// Упоминается ли в строке версия Minecraft вида «1.21» / «1.21.4» (минор из двух цифр).
fn mentions_mc(s: &str) -> bool {
    let b = s.as_bytes();
    (0..b.len().saturating_sub(3)).any(|i| {
        b[i] == b'1'
            && b[i + 1] == b'.'
            && b[i + 2].is_ascii_digit()
            && b[i + 3].is_ascii_digit()
            && (i == 0 || !(b[i - 1].is_ascii_digit() || b[i - 1] == b'.'))
    })
}

fn is_mod_jar(name: &str) -> bool {
    let n = name.to_lowercase();
    n.ends_with(".jar") && !["sources", "javadoc", "-dev", "-all"].iter().any(|x| n.contains(x))
}

fn fetch_releases() -> Result<Vec<Release>, String> {
    let repo = crate::config::REPO;
    let url = format!("https://api.github.com/repos/{repo}/releases?per_page=50");
    let req = agent()
        .get(&url)
        .set("User-Agent", UA)
        .set("Accept", "application/vnd.github+json");
    match req.call() {
        Ok(r) => r.into_json().map_err(|e| format!("Не удалось разобрать ответ GitHub: {e}")),
        Err(ureq::Error::Status(404, _)) => Err(format!("Репозиторий {repo} не найден")),
        Err(ureq::Error::Status(403, _)) | Err(ureq::Error::Status(429, _)) => {
            Err("Лимит запросов GitHub. Подожди немного и попробуй снова".into())
        }
        Err(e) => Err(format!("Нет связи с GitHub: {e}")),
    }
}

/// Ищет самый новый (по номеру тега, а не по порядку на GitHub) релиз с jar под нужную версию Minecraft.
pub fn find(prerelease: bool, mc: &str) -> Result<Found, String> {
    let repo = crate::config::REPO;
    let releases = fetch_releases()?;

    let mut best: Option<Found> = None;
    for r in releases.iter().filter(|r| !r.draft && (prerelease || !r.prerelease)) {
        let jars: Vec<&Asset> = r.assets.iter().filter(|a| is_mod_jar(&a.name)).collect();
        if jars.is_empty() {
            continue;
        }
        let by_asset = jars.iter().find(|a| has_version(&a.name, mc));
        let release_matches = has_version(&r.tag_name, mc)
            || r.name.as_deref().map_or(false, |n| has_version(n, mc));
        // Если нигде (в именах файлов и названии релиза) не указана версия Minecraft —
        // релиз «универсальный», подходит под любую версию, берём его jar.
        let universal = !jars.iter().any(|a| mentions_mc(&a.name))
            && !r.name.as_deref().map_or(false, mentions_mc);
        let pick = by_asset
            .copied()
            .or_else(|| if release_matches || universal { jars.first().copied() } else { None });
        if let Some(a) = pick {
            let cand = Found {
                tag: r.tag_name.clone(),
                asset_name: a.name.clone(),
                url: a.browser_download_url.clone(),
                size: a.size,
            };
            if best.as_ref().map_or(true, |b| is_newer(&cand.tag, &b.tag)) {
                best = Some(cand);
            }
        }
    }
    best.ok_or_else(|| format!("В релизах {repo} нет мода для Minecraft {mc}"))
}

/// Лаунчер лежит в тех же релизах, что и моды, файлом вида ocl-launcher-1.0.0.exe.
#[derive(Clone)]
pub struct LauncherFound {
    pub version: String,
    pub name: String,
    pub url: String,
    pub size: Option<u64>,
}

/// Версия из имени файла «ocl-launcher-1.0.0.exe» → «1.0.0».
fn launcher_asset_version(name: &str) -> Option<String> {
    let n = name.to_lowercase();
    let rest = n.strip_prefix("ocl-launcher")?;
    if !n.ends_with(".exe") {
        return None;
    }
    let nums = parse_ver(rest)?;
    Some(nums.iter().map(|x| x.to_string()).collect::<Vec<_>>().join("."))
}

/// Ищет в релизах самый новый ocl-launcher-X.Y.Z.exe. Ok(None) — таких файлов нет вообще.
pub fn find_launcher(prerelease: bool) -> Result<Option<LauncherFound>, String> {
    let releases = fetch_releases()?;
    let mut best: Option<LauncherFound> = None;
    for r in releases.iter().filter(|r| !r.draft && (prerelease || !r.prerelease)) {
        for a in &r.assets {
            if let Some(v) = launcher_asset_version(&a.name) {
                if best.as_ref().map_or(true, |b| is_newer(&v, &b.version)) {
                    best = Some(LauncherFound {
                        version: v,
                        name: a.name.clone(),
                        url: a.browser_download_url.clone(),
                        size: a.size,
                    });
                }
            }
        }
    }
    Ok(best)
}

/// Есть ли выход в интернет (быстрая проверка: DNS + TCP до GitHub).
pub fn is_online() -> bool {
    use std::net::{TcpStream, ToSocketAddrs};
    let Ok(mut addrs) = "api.github.com:443".to_socket_addrs() else { return false };
    addrs.any(|a| TcpStream::connect_timeout(&a, Duration::from_secs(4)).is_ok())
}

/// `expected` — ожидаемый размер файла (если известен); иначе берётся Content-Length.
pub fn download(url: &str, expected: Option<u64>, progress: &mut dyn FnMut(f32)) -> Result<Vec<u8>, String> {
    let resp = agent()
        .get(url)
        .set("User-Agent", UA)
        .call()
        .map_err(|e| format!("Ошибка загрузки: {e}"))?;
    let total: Option<u64> = expected.or_else(|| resp.header("Content-Length").and_then(|s| s.parse().ok()));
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
    if let Some(t) = total.filter(|t| *t > 0) {
        if buf.len() as u64 != t {
            return Err(format!(
                "Файл скачан не полностью ({} из {} байт). Попробуй ещё раз",
                buf.len(),
                t
            ));
        }
    }
    Ok(buf)
}
