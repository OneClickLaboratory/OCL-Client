use crate::{
    fabric, github, jar,
    scan::{Build, Src},
};
use serde_json::{json, Value};
use std::{
    fs,
    path::Path,
    time::{SystemTime, UNIX_EPOCH},
};

pub struct Outcome {
    pub message: String,
    /// Если установка Fabric поменяла id сборки (официальный лаунчер)
    pub new_build_id: Option<String>,
}

/// Сначала пишем новый файл рядом как .part, и только потом удаляем старую версию:
/// если запись упадёт, старый мод останется на месте.
fn install_jar(mods: &Path, name: &str, bytes: &[u8], id: &str) -> Result<(), String> {
    fs::create_dir_all(mods).map_err(|e| format!("Не удалось создать папку mods: {e}"))?;
    let tmp = mods.join(format!("{name}.part"));
    if let Err(e) = fs::write(&tmp, bytes) {
        let _ = fs::remove_file(&tmp);
        return Err(format!("Не удалось записать файл: {e}"));
    }
    if let Err(e) = remove_old(mods, id) {
        let _ = fs::remove_file(&tmp);
        return Err(e);
    }
    fs::rename(&tmp, mods.join(name)).map_err(|e| format!("Не удалось сохранить файл: {e}"))
}

fn remove_old(mods: &Path, id: &str) -> Result<(), String> {
    for (old, _) in jar::find_mod(mods, id) {
        fs::remove_file(&old).map_err(|e| {
            format!(
                "Не удалось удалить старый файл ({}). Закрой Minecraft и повтори: {e}",
                old.file_name().unwrap_or_default().to_string_lossy()
            )
        })?;
    }
    Ok(())
}

/// Fabric API уже стоит и подходит под эту версию Minecraft?
fn api_ok(mods: &Path, mc: &str) -> bool {
    let suffix = format!("+{mc}");
    jar::find_mod(mods, "fabric-api")
        .iter()
        .any(|(_, v)| v.ends_with(&suffix))
}

fn iso_now() -> String {
    let secs = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    let (days, rem) = (secs.div_euclid(86400), secs.rem_euclid(86400));
    let z = days + 719468;
    let era = z.div_euclid(146097);
    let doe = z.rem_euclid(146097);
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = yoe + era * 400 + if m <= 2 { 1 } else { 0 };
    format!(
        "{y:04}-{m:02}-{d:02}T{:02}:{:02}:{:02}.000Z",
        rem / 3600,
        rem % 3600 / 60,
        rem % 60
    )
}

/// Официальный лаунчер: кладём профиль Fabric в versions/ и добавляем запись в launcher_profiles.json.
fn official_fabric(build: &Build, mc: &str, loader: &str) -> Result<String, String> {
    let (pid, text) = fabric::profile_json(mc, loader)?;
    let dir = build.root.join("versions").join(&pid);
    fs::create_dir_all(&dir).map_err(|e| format!("Не удалось создать папку версии: {e}"))?;
    fs::write(dir.join(format!("{pid}.json")), text)
        .map_err(|e| format!("Не удалось записать профиль Fabric: {e}"))?;
    let jar_path = dir.join(format!("{pid}.jar"));
    if !jar_path.exists() {
        let _ = fs::write(&jar_path, b"");
    }

    // профиль в лаунчере — по возможности, не критично
    let lp = build.root.join("launcher_profiles.json");
    if let Ok(txt) = fs::read_to_string(&lp) {
        if let Ok(mut v) = serde_json::from_str::<Value>(txt.trim_start_matches('\u{feff}')) {
            let mut changed = false;
            if let Some(obj) = v.as_object_mut() {
                let profiles = obj.entry("profiles").or_insert_with(|| json!({}));
                if let Some(p) = profiles.as_object_mut() {
                    let now = iso_now();
                    p.insert(
                        format!("ocl-fabric-{mc}"),
                        json!({
                            "name": format!("Fabric {mc}"),
                            "type": "custom",
                            "created": now,
                            "lastUsed": now,
                            "icon": "Furnace",
                            "lastVersionId": pid,
                        }),
                    );
                    changed = true;
                }
            }
            if changed {
                let _ = fs::copy(&lp, build.root.join("launcher_profiles.json.ocl-backup"));
                if let Ok(out) = serde_json::to_string_pretty(&v) {
                    let _ = fs::write(&lp, out);
                }
            }
        }
    }
    Ok(pid)
}

/// Prism / PolyMC / MultiMC: добавляем компоненты Fabric Loader и Intermediary в mmc-pack.json.
fn mmc_fabric(build: &Build, mc: &str, loader: &str) -> Result<(), String> {
    let path = build.root.join("mmc-pack.json");
    let txt = fs::read_to_string(&path).map_err(|e| format!("Не удалось прочитать mmc-pack.json: {e}"))?;
    let mut v: Value = serde_json::from_str(txt.trim_start_matches('\u{feff}'))
        .map_err(|e| format!("mmc-pack.json повреждён: {e}"))?;
    let comps = v["components"]
        .as_array_mut()
        .ok_or("В mmc-pack.json нет списка components")?;
    if comps.iter().any(|c| c["uid"].as_str() == Some("net.fabricmc.fabric-loader")) {
        return Ok(());
    }
    let pos = comps
        .iter()
        .position(|c| c["uid"].as_str() == Some("net.minecraft"))
        .map(|i| i + 1)
        .unwrap_or(comps.len());
    comps.insert(
        pos,
        json!({
            "uid": "net.fabricmc.fabric-loader",
            "version": loader,
            "cachedName": "Fabric Loader",
            "cachedRequires": [{ "uid": "net.fabricmc.intermediary" }]
        }),
    );
    comps.insert(
        pos,
        json!({
            "uid": "net.fabricmc.intermediary",
            "version": mc,
            "dependencyOnly": true,
            "cachedName": "Intermediary Mappings",
            "cachedRequires": [{ "equals": mc, "uid": "net.minecraft" }]
        }),
    );
    let _ = fs::copy(&path, build.root.join("mmc-pack.json.ocl-backup"));
    let out = serde_json::to_string_pretty(&v).map_err(|e| e.to_string())?;
    fs::write(&path, out).map_err(|e| format!("Не удалось записать mmc-pack.json: {e}"))
}

/// Полная установка: Fabric Loader (если нужно) → Fabric API (если нет) → OCL Client.
pub fn install(
    build: &Build,
    found: &github::Found,
    progress: &mut dyn FnMut(f32, &str),
) -> Result<Outcome, String> {
    let mc = build.mc_version.clone();
    let need_loader = build.needs_fabric();
    let need_api = !api_ok(&build.mods_dir, &mc);
    let n = (1 + need_loader as usize + need_api as usize) as f32;
    let mut step = 0f32;
    let mut report = |s: f32, p: f32, label: &str| progress((s + p) / n, label);

    // сначала всё находим — чтобы при ошибке ничего не менять на диске
    report(0.0, 0.0, "Подбираем версии…");
    let loader_ver = if need_loader { Some(fabric::latest_loader(&mc)?) } else { None };
    let api = if need_api { Some(fabric::find_api(&mc)?) } else { None };

    let mut parts: Vec<String> = Vec::new();
    let mut notes: Vec<String> = Vec::new();
    let mut new_id = None;

    if let Some(lv) = &loader_ver {
        report(step, 0.0, &format!("Устанавливаем Fabric Loader {lv}…"));
        match build.src {
            Src::Official => {
                let pid = official_fabric(build, &mc, lv)?;
                notes.push(format!("В Minecraft Launcher выбери профиль «Fabric {mc}» (версия {pid})"));
                new_id = Some(format!("vanilla:{pid}"));
            }
            Src::Mmc => {
                mmc_fabric(build, &mc, lv)?;
                notes.push(format!("Если {} открыт — перезапусти его", build.launcher));
            }
            _ => return Err("Для этого лаунчера автоустановка Fabric недоступна".into()),
        }
        parts.push(format!("Fabric Loader {lv}"));
        step += 1.0;
    }

    if let Some(a) = &api {
        let label = "Скачиваем Fabric API…";
        report(step, 0.0, label);
        let bytes = github::download(&a.url, None, &mut |p| report(step, p, label))?;
        match jar::mod_info_bytes(&bytes) {
            Some((id, _)) if id == "fabric-api" => {}
            _ => return Err("Скачанный файл не похож на Fabric API".into()),
        }
        install_jar(&build.mods_dir, &a.filename, &bytes, "fabric-api")?;
        parts.push("Fabric API".into());
        step += 1.0;
    }

    let label = "Скачиваем OCL Client…";
    report(step, 0.0, label);
    let bytes = github::download(&found.url, found.size, &mut |p| report(step, p, label))?;
    let (id, _) = jar::mod_info_bytes(&bytes)
        .ok_or("Скачанный файл не похож на Fabric-мод (нет fabric.mod.json)")?;
    install_jar(&build.mods_dir, &found.asset_name, &bytes, &id)?;
    parts.push(format!("OCL Client {}", found.tag));

    let mut msg = format!("Установлено: {}.", parts.join(", "));
    for n in notes {
        msg.push(' ');
        msg.push_str(&n);
        msg.push('.');
    }
    Ok(Outcome { message: msg, new_build_id: new_id })
}

/// Обновление самого лаунчера: качаем новый exe, подменяем текущий (работающий exe в Windows
/// можно переименовать, но нельзя перезаписать) и запускаем новую копию.
pub fn update_launcher(
    found: &github::LauncherFound,
    progress: &mut dyn FnMut(f32),
) -> Result<(), String> {
    let exe = std::env::current_exe()
        .map_err(|e| format!("Не удалось определить путь к лаунчеру: {e}"))?;
    let bytes = github::download(&found.url, found.size, progress)?;
    if bytes.len() < 2 || &bytes[..2] != b"MZ" {
        return Err("Скачанный файл не похож на программу (exe)".into());
    }
    let new = exe.with_extension("new");
    let old = exe.with_extension("old");
    fs::write(&new, &bytes).map_err(|e| format!("Не удалось записать файл рядом с лаунчером: {e}"))?;
    let _ = fs::remove_file(&old);
    if let Err(e) = fs::rename(&exe, &old) {
        let _ = fs::remove_file(&new);
        return Err(format!("Не удалось заменить лаунчер (нет прав на папку?): {e}"));
    }
    if let Err(e) = fs::rename(&new, &exe) {
        let _ = fs::rename(&old, &exe); // откат
        return Err(format!("Не удалось заменить лаунчер: {e}"));
    }
    std::process::Command::new(&exe)
        .arg("--after-update")
        .spawn()
        .map_err(|e| format!("Лаунчер обновлён, но не запустился сам ({e}). Запусти его вручную"))?;
    Ok(())
}
