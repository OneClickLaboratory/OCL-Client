use serde::{Deserialize, Serialize};
use std::{collections::HashMap, fs, path::PathBuf};

/// Репозиторий, откуда лаунчер скачивает OCL Client.
pub const REPO: &str = "OneClickLaboratory/OCL-Client";

#[derive(Serialize, Deserialize, Clone)]
pub struct ManualBuild {
    pub name: String,
    pub dir: String,
    pub mc_version: String,
}

#[derive(Serialize, Deserialize, Clone)]
#[serde(default)]
pub struct Config {
    pub allow_prerelease: bool,
    pub selected: Option<String>,
    pub manual_builds: Vec<ManualBuild>,
    /// id сборки -> тег релиза, который мы туда ставили
    pub installed: HashMap<String, String>,
    /// Номер выбранного фона в списке BACKGROUNDS (main.rs)
    pub background: usize,
    /// Свои фоны: имена файлов в папке backgrounds рядом с конфигом
    pub custom_backgrounds: Vec<String>,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            allow_prerelease: false,
            selected: None,
            manual_builds: Vec::new(),
            installed: HashMap::new(),
            background: 0,
            custom_backgrounds: Vec::new(),
        }
    }
}

pub fn config_path() -> PathBuf {
    let base = std::env::var_os("APPDATA")
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from("."));
    base.join("OCLLauncher").join("config.json")
}

/// Папка, куда копируются выбранные пользователем фоны.
pub fn backgrounds_dir() -> PathBuf {
    config_path().with_file_name("backgrounds")
}

impl Config {
    pub fn load() -> Self {
        fs::read_to_string(config_path())
            .ok()
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_default()
    }

    pub fn save(&self) {
        let path = config_path();
        if let Some(dir) = path.parent() {
            let _ = fs::create_dir_all(dir);
        }
        if let Ok(s) = serde_json::to_string_pretty(self) {
            let _ = fs::write(path, s);
        }
    }
}
