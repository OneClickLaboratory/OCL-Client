use crate::{config::ManualBuild, jar};
use serde_json::Value;
use std::{
    fs,
    path::{Path, PathBuf},
};

pub const MOD_ID: &str = "oclclient";

#[derive(Clone, Copy, PartialEq)]
pub enum Src {
    Official,
    Mmc,
    CurseForge,
    Modrinth,
    Manual,
}

#[derive(Clone)]
pub struct Build {
    pub id: String,
    pub name: String,
    pub launcher: String,
    pub mc_version: String,
    pub loader: String,
    pub mods_dir: PathBuf,
    /// версия установленного OCL Client (из fabric.mod.json)
    pub installed: Option<String>,
    pub manual: bool,
    pub src: Src,
    /// Official: папка .minecraft; Mmc: папка инстанса; остальное: папка сборки
    pub root: PathBuf,
}

impl Build {
    pub fn is_fabric(&self) -> bool {
        self.loader.eq_ignore_ascii_case("fabric")
    }
    /// Чистая ваниль, куда мы умеем сами поставить Fabric.
    pub fn needs_fabric(&self) -> bool {
        self.loader.eq_ignore_ascii_case("vanilla") && matches!(self.src, Src::Official | Src::Mmc)
    }
    /// Сюда можно ставить OCL (сразу или после автоустановки Fabric).
    pub fn supported(&self) -> bool {
        self.is_fabric() || self.needs_fabric()
    }
}

fn env(name: &str) -> Option<PathBuf> {
    std::env::var_os(name).map(PathBuf::from)
}

fn read_json(p: &Path) -> Option<Value> {
    let s = fs::read_to_string(p).ok()?;
    serde_json::from_str(s.trim_start_matches('\u{feff}')).ok()
}

fn dirs_in(p: &Path) -> Vec<PathBuf> {
    fs::read_dir(p)
        .map(|rd| rd.flatten().map(|e| e.path()).filter(|p| p.is_dir()).collect())
        .unwrap_or_default()
}

pub fn scan_all(manual: &[ManualBuild]) -> Vec<Build> {
    let mut out = Vec::new();
    let appdata = env("APPDATA");
    let local = env("LOCALAPPDATA");
    let home = env("USERPROFILE");

    if let Some(a) = &appdata {
        vanilla(&mut out, &a.join(".minecraft"));
        for (dir, name) in [
            ("PrismLauncher", "Prism Launcher"),
            ("PolyMC", "PolyMC"),
            ("MultiMC", "MultiMC"),
        ] {
            mmc_like(&mut out, a.join(dir), name);
        }
        modrinth(&mut out, &a.join("ModrinthApp"));
    }
    if let Some(l) = &local {
        mmc_like(&mut out, l.join("PrismLauncher"), "Prism Launcher");
    }
    if let Some(h) = &home {
        curseforge(&mut out, &h.join("curseforge").join("minecraft").join("Instances"));
        curseforge(
            &mut out,
            &h.join("Documents").join("curseforge").join("minecraft").join("Instances"),
        );
    }

    for m in manual {
        let dir = PathBuf::from(&m.dir);
        let mods_dir = if dir.file_name().map_or(false, |n| n == "mods") {
            dir.clone()
        } else {
            dir.join("mods")
        };
        out.push(Build {
            id: format!("manual:{}:{}", m.dir, m.mc_version),
            name: m.name.clone(),
            launcher: "Вручную".into(),
            mc_version: m.mc_version.clone(),
            loader: "Fabric".into(),
            mods_dir,
            installed: None,
            manual: true,
            src: Src::Manual,
            root: dir,
        });
    }

    // убираем дубли (одна и та же папка mods + версия)
    let mut seen = std::collections::HashSet::new();
    out.retain(|b| seen.insert((b.mods_dir.clone(), b.mc_version.clone(), b.loader.clone())));

    for b in &mut out {
        b.installed = jar::find_mod(&b.mods_dir, MOD_ID)
            .into_iter()
            .next()
            .map(|(_, v)| v);
    }

    out.sort_by(|a, b| {
        a.launcher
            .cmp(&b.launcher)
            .then(a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });
    out
}

/// Официальный лаунчер: Fabric-профили и чистые версии из .minecraft/versions
fn vanilla(out: &mut Vec<Build>, root: &Path) {
    let mut local: Vec<Build> = Vec::new();
    let mut fabric_mcs = std::collections::HashSet::new();
    for dir in dirs_in(&root.join("versions")) {
        let id = dir.file_name().unwrap().to_string_lossy().to_string();
        let Some(v) = read_json(&dir.join(format!("{id}.json"))) else { continue };
        if id.to_lowercase().contains("fabric-loader") {
            let mc = v["inheritsFrom"]
                .as_str()
                .map(String::from)
                .or_else(|| id.rsplit('-').next().map(String::from))
                .unwrap_or_default();
            if mc.is_empty() {
                continue;
            }
            fabric_mcs.insert(mc.clone());
            local.push(Build {
                id: format!("vanilla:{id}"),
                name: format!("Minecraft ({id})"),
                launcher: "Minecraft Launcher".into(),
                mc_version: mc,
                loader: "Fabric".into(),
                mods_dir: root.join("mods"),
                installed: None,
                manual: false,
                src: Src::Official,
                root: root.to_path_buf(),
            });
        } else if v.get("inheritsFrom").is_none()
            && id.chars().next().map_or(false, |c| c.is_ascii_digit())
        {
            local.push(Build {
                id: format!("vanilla:{id}"),
                name: format!("Minecraft {id}"),
                launcher: "Minecraft Launcher".into(),
                mc_version: id.clone(),
                loader: "Vanilla".into(),
                mods_dir: root.join("mods"),
                installed: None,
                manual: false,
                src: Src::Official,
                root: root.to_path_buf(),
            });
        }
    }
    // если для версии уже есть Fabric-профиль, чистую ваниль не показываем
    local.retain(|b| !(b.loader == "Vanilla" && fabric_mcs.contains(&b.mc_version)));
    out.extend(local);
}

/// Prism Launcher / PolyMC / MultiMC
fn mmc_like(out: &mut Vec<Build>, root: PathBuf, launcher: &str) {
    if !root.exists() {
        return;
    }
    let mut inst_root = root.join("instances");
    let cfg = fs::read_to_string(root.join("prismlauncher.cfg"))
        .or_else(|_| fs::read_to_string(root.join("multimc.cfg")));
    if let Ok(cfg) = cfg {
        for l in cfg.lines() {
            if let Some(p) = l.strip_prefix("InstanceDir=") {
                let p = PathBuf::from(p.trim());
                inst_root = if p.is_absolute() { p } else { root.join(p) };
            }
        }
    }

    for dir in dirs_in(&inst_root) {
        let Some(pack) = read_json(&dir.join("mmc-pack.json")) else { continue };
        let Some(comps) = pack["components"].as_array() else { continue };
        let mut mc = String::new();
        let mut loader = "Vanilla".to_string();
        for c in comps {
            let ver = c["version"].as_str().unwrap_or("");
            match c["uid"].as_str().unwrap_or("") {
                "net.minecraft" => mc = ver.to_string(),
                "net.fabricmc.fabric-loader" => loader = "Fabric".into(),
                "org.quiltmc.quilt-loader" => loader = "Quilt".into(),
                "net.minecraftforge" => loader = "Forge".into(),
                "net.neoforged" => loader = "NeoForge".into(),
                _ => {}
            }
        }
        if mc.is_empty() {
            continue;
        }
        let fallback = dir.file_name().unwrap().to_string_lossy().to_string();
        let name = fs::read_to_string(dir.join("instance.cfg"))
            .ok()
            .and_then(|s| {
                s.lines()
                    .find_map(|l| l.strip_prefix("name=").map(|n| n.trim().to_string()))
            })
            .unwrap_or(fallback);
        let game = if dir.join(".minecraft").exists() {
            dir.join(".minecraft")
        } else {
            dir.join("minecraft")
        };
        out.push(Build {
            id: format!("mmc:{}", dir.display()),
            name,
            launcher: launcher.into(),
            mc_version: mc,
            loader,
            mods_dir: game.join("mods"),
            installed: None,
            manual: false,
            src: Src::Mmc,
            root: dir.clone(),
        });
    }
}

fn curseforge(out: &mut Vec<Build>, root: &Path) {
    for dir in dirs_in(root) {
        let Some(v) = read_json(&dir.join("minecraftinstance.json")) else { continue };
        let mc = v["gameVersion"].as_str().unwrap_or("").to_string();
        if mc.is_empty() {
            continue;
        }
        let loader = v["baseModLoader"]["name"]
            .as_str()
            .and_then(|n| n.split('-').next())
            .map(|l| {
                let mut c = l.chars();
                c.next()
                    .map(|f| f.to_uppercase().collect::<String>() + c.as_str())
                    .unwrap_or_default()
            })
            .unwrap_or_else(|| "Vanilla".into());
        let fallback = dir.file_name().unwrap().to_string_lossy().to_string();
        out.push(Build {
            id: format!("cf:{}", dir.display()),
            name: v["name"].as_str().map(String::from).unwrap_or(fallback),
            launcher: "CurseForge".into(),
            mc_version: mc,
            loader,
            mods_dir: dir.join("mods"),
            installed: None,
            manual: false,
            src: Src::CurseForge,
            root: dir.clone(),
        });
    }
}

/// Modrinth App хранит профили в sqlite (app.db)
fn modrinth(out: &mut Vec<Build>, root: &Path) {
    let db = root.join("app.db");
    if !db.exists() {
        return;
    }
    let Ok(conn) = rusqlite::Connection::open_with_flags(
        &db,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY,
    ) else {
        return;
    };
    let Ok(mut st) = conn.prepare("SELECT path, name, game_version, mod_loader FROM profiles")
    else {
        return;
    };
    let rows = st.query_map([], |r| {
        Ok((
            r.get::<_, String>(0)?,
            r.get::<_, String>(1)?,
            r.get::<_, String>(2)?,
            r.get::<_, String>(3)?,
        ))
    });
    let Ok(rows) = rows else { return };
    for (path, name, mc, loader) in rows.flatten() {
        let dir = root.join("profiles").join(&path);
        let mut l = loader.clone();
        if let Some(f) = l.get(0..1) {
            l = f.to_uppercase() + &l[1..];
        }
        out.push(Build {
            id: format!("modrinth:{path}"),
            name,
            launcher: "Modrinth App".into(),
            mc_version: mc,
            loader: l,
            mods_dir: dir.join("mods"),
            installed: None,
            manual: false,
            src: Src::Modrinth,
            root: dir.clone(),
        });
    }
}
