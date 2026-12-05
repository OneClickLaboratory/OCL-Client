use crate::github::{agent, UA};
use serde::Deserialize;
use serde_json::Value;

pub struct ApiFile {
    pub url: String,
    pub filename: String,
}

/// Последняя стабильная версия Fabric Loader для данной версии Minecraft.
pub fn latest_loader(mc: &str) -> Result<String, String> {
    let url = format!("https://meta.fabricmc.net/v2/versions/loader/{mc}");
    let resp = agent()
        .get(&url)
        .set("User-Agent", UA)
        .call()
        .map_err(|e| match e {
            ureq::Error::Status(_, _) => format!("Fabric не поддерживает Minecraft {mc}"),
            e => format!("Нет связи с сервером Fabric: {e}"),
        })?;
    let v: Value = resp
        .into_json()
        .map_err(|e| format!("Не удалось разобрать ответ Fabric: {e}"))?;
    let arr = v.as_array().cloned().unwrap_or_default();
    let pick = arr
        .iter()
        .find(|e| e["loader"]["stable"].as_bool().unwrap_or(false))
        .or_else(|| arr.first());
    pick.and_then(|e| e["loader"]["version"].as_str())
        .map(String::from)
        .ok_or_else(|| format!("Fabric пока не поддерживает Minecraft {mc}"))
}

/// Профиль запуска Fabric для официального лаунчера: (id профиля, json-текст).
pub fn profile_json(mc: &str, loader: &str) -> Result<(String, String), String> {
    let url = format!("https://meta.fabricmc.net/v2/versions/loader/{mc}/{loader}/profile/json");
    let text = agent()
        .get(&url)
        .set("User-Agent", UA)
        .call()
        .map_err(|e| format!("Не удалось скачать профиль Fabric: {e}"))?
        .into_string()
        .map_err(|e| format!("Не удалось прочитать профиль Fabric: {e}"))?;
    let v: Value = serde_json::from_str(&text).map_err(|e| format!("Профиль Fabric повреждён: {e}"))?;
    let id = v["id"]
        .as_str()
        .ok_or("В профиле Fabric нет id")?
        .to_string();
    Ok((id, text))
}

#[derive(Deserialize)]
struct MrVersion {
    #[serde(default)]
    version_type: String,
    #[serde(default)]
    files: Vec<MrFile>,
}

#[derive(Deserialize)]
struct MrFile {
    url: String,
    filename: String,
    #[serde(default)]
    primary: bool,
}

/// Ищет Fabric API под версию Minecraft на Modrinth (предпочитает release).
pub fn find_api(mc: &str) -> Result<ApiFile, String> {
    let versions: Vec<MrVersion> = agent()
        .get("https://api.modrinth.com/v2/project/fabric-api/version")
        .set("User-Agent", UA)
        .query("game_versions", &format!("[\"{mc}\"]"))
        .query("loaders", "[\"fabric\"]")
        .call()
        .map_err(|e| format!("Не удалось найти Fabric API на Modrinth: {e}"))?
        .into_json()
        .map_err(|e| format!("Не удалось разобрать ответ Modrinth: {e}"))?;

    let pick = versions
        .iter()
        .find(|v| v.version_type == "release")
        .or_else(|| versions.first())
        .ok_or_else(|| format!("Для Minecraft {mc} нет Fabric API"))?;
    let file = pick
        .files
        .iter()
        .find(|f| f.primary && f.filename.ends_with(".jar"))
        .or_else(|| pick.files.iter().find(|f| f.filename.ends_with(".jar")))
        .ok_or("У версии Fabric API нет jar-файла")?;
    Ok(ApiFile {
        url: file.url.clone(),
        filename: file.filename.clone(),
    })
}
