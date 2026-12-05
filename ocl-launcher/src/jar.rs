use serde_json::Value;
use std::{
    fs,
    io::{Cursor, Read, Seek},
    path::{Path, PathBuf},
};

fn read_info<R: Read + Seek>(reader: R) -> Option<(String, String)> {
    let mut z = zip::ZipArchive::new(reader).ok()?;
    let mut e = z.by_name("fabric.mod.json").ok()?;
    let mut s = String::new();
    e.read_to_string(&mut s).ok()?;
    let v: Value = serde_json::from_str(s.trim_start_matches('\u{feff}')).ok()?;
    Some((
        v["id"].as_str()?.to_string(),
        v["version"].as_str().unwrap_or("?").to_string(),
    ))
}

/// (id, version) из fabric.mod.json внутри jar-файла.
pub fn mod_info(path: &Path) -> Option<(String, String)> {
    read_info(fs::File::open(path).ok()?)
}

pub fn mod_info_bytes(bytes: &[u8]) -> Option<(String, String)> {
    read_info(Cursor::new(bytes))
}

fn jars(mods_dir: &Path) -> Vec<PathBuf> {
    let Ok(rd) = fs::read_dir(mods_dir) else { return vec![] };
    rd.flatten()
        .map(|e| e.path())
        .filter(|p| {
            p.is_file()
                && p.extension()
                    .map_or(false, |x| x.eq_ignore_ascii_case("jar"))
        })
        .collect()
}

/// Все jar-файлы мода с данным id (даже если файл переименован).
pub fn find_mod(mods_dir: &Path, id: &str) -> Vec<(PathBuf, String)> {
    jars(mods_dir)
        .into_iter()
        .filter_map(|p| {
            let (mid, ver) = mod_info(&p)?;
            (mid == id).then_some((p, ver))
        })
        .collect()
}
