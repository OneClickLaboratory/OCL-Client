#![cfg_attr(all(not(debug_assertions), windows), windows_subsystem = "windows")]

mod config;
mod fabric;
mod github;
#[allow(dead_code)]
mod icons;
mod installer;
mod jar;
mod scan;

use config::{Config, ManualBuild};
use eframe::egui::{
    self, pos2, vec2, Align, Align2, Color32, FontFamily, FontId, Layout, Rect, RichText, Rounding,
    Sense, Stroke, Ui,
};
use github::Found;
use scan::Build;
use std::sync::mpsc::{channel, Receiver, Sender};

// ───────────────────────── Палитра (взята с фона) ─────────────────────────
const ACCENT: Color32 = Color32::from_rgb(236, 134, 56);
const ACCENT_HOVER: Color32 = Color32::from_rgb(247, 152, 78);
const ON_ACCENT: Color32 = Color32::from_rgb(30, 17, 8);
const TEXT: Color32 = Color32::from_rgb(244, 238, 232);
const DIM: Color32 = Color32::from_rgb(190, 178, 170);
const GREEN: Color32 = Color32::from_rgb(128, 214, 140);
const AMBER: Color32 = Color32::from_rgb(244, 196, 80);
const RED: Color32 = Color32::from_rgb(244, 104, 96);

fn glass(alpha: u8) -> Color32 {
    Color32::from_rgba_unmultiplied(16, 11, 10, alpha)
}
/// Обводка карточек и кнопок — убрана (раньше была тонкая белая рамка).
fn border() -> Stroke {
    Stroke::NONE
}
fn bold_font(size: f32) -> FontId {
    FontId::new(size, FontFamily::Name("bold".into()))
}
fn b(text: impl Into<String>, size: f32) -> RichText {
    RichText::new(text).font(bold_font(size))
}

enum Msg {
    Scanned(Vec<Build>),
    Found(Result<Found, String>),
    Progress(f32, String),
    Done(Result<installer::Outcome, String>),
    LauncherChecked(Result<Option<github::LauncherFound>, String>),
    LauncherProgress(f32),
    LauncherUpdated(Result<(), String>),
    Online(bool),
}

#[derive(Clone, Copy, PartialEq)]
enum Screen {
    Home,
    Builds,
    Settings,
}

#[derive(Clone, Copy, PartialEq)]
enum Op {
    Idle,
    Scanning,
    Checking,
    Installing(f32),
}

enum Act {
    None,
    Check,
    Install,
    Screen(Screen),
}

struct Draft {
    dir: String,
    name: String,
    version: String,
}

struct App {
    cfg: Config,
    builds: Vec<Build>,
    screen: Screen,
    op: Op,
    found: Option<Found>,
    status: Option<(String, bool)>,           // (текст, это ошибка?)
    installing_for: Option<(String, String)>, // (id сборки, тег)
    draft: Option<Draft>,
    phase: String,
    auto_checked: bool,
    silent_check: bool,
    launcher_checking: bool,
    launcher_status: Option<(String, bool)>,
    launcher_found: Option<github::LauncherFound>,
    launcher_auto: bool,    // авто-проверка лаунчера при запуске уже сделана
    launcher_silent: bool,  // идущая проверка лаунчера — тихая (без ошибок в статусе)
    launcher_progress: Option<f32>, // Some — идёт скачивание обновления лаунчера
    online: bool,
    net_checking: bool,
    last_net: std::time::Instant,
    icon_tex: egui::TextureHandle, // иконка в собственной шапке окна
    bgs: Vec<egui::TextureHandle>, // сначала встроенные фоны (BACKGROUNDS), затем свои
    bg_error: Option<String>,
    tx: Sender<Msg>,
    rx: Receiver<Msg>,
    ctx: egui::Context,
}

impl App {
    fn new(ctx: egui::Context) -> Self {
        let (tx, rx) = channel();
        let mut cfg = Config::load();
        let bgs = load_bgs(&ctx, &mut cfg);
        cfg.background = cfg.background.min(bgs.len() - 1);
        let mut app = Self {
            cfg,
            builds: vec![],
            screen: Screen::Home,
            op: Op::Idle,
            found: None,
            status: None,
            installing_for: None,
            draft: None,
            phase: String::new(),
            auto_checked: false,
            silent_check: false,
            launcher_checking: false,
            launcher_status: None,
            launcher_found: None,
            launcher_auto: false,
            launcher_silent: false,
            launcher_progress: None,
            online: true,
            net_checking: false,
            last_net: std::time::Instant::now(),
            icon_tex: load_icon_tex(&ctx),
            bgs,
            bg_error: None,
            tx,
            rx,
            ctx,
        };
        app.start_scan();
        app.start_net_check();
        app
    }

    /// Кнопка «+»: выбрать свою картинку, размыть, скопировать в папку лаунчера и выбрать её.
    fn add_custom_background(&mut self) {
        let Some(path) = rfd::FileDialog::new()
            .set_title("Выбери картинку для фона")
            .add_filter("Картинки", &["png", "jpg", "jpeg", "webp", "bmp"])
            .pick_file()
        else {
            return;
        };
        self.bg_error = None;
        let bytes = match std::fs::read(&path) {
            Ok(b) => b,
            Err(e) => {
                self.bg_error = Some(format!("Не удалось прочитать файл: {e}"));
                return;
            }
        };
        let img = match blurred_image(&bytes) {
            Ok(i) => i,
            Err(e) => {
                self.bg_error = Some(e);
                return;
            }
        };
        let ext = path
            .extension()
            .map(|e| e.to_string_lossy().to_lowercase())
            .unwrap_or_else(|| "img".into());
        let stamp = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_millis())
            .unwrap_or(0);
        let file = format!("bg-{stamp}.{ext}");
        let dir = config::backgrounds_dir();
        let _ = std::fs::create_dir_all(&dir);
        if let Err(e) = std::fs::write(dir.join(&file), &bytes) {
            self.bg_error = Some(format!("Не удалось сохранить фон: {e}"));
            return;
        }
        let tex = self.ctx.load_texture(format!("bg-custom-{stamp}"), img, egui::TextureOptions::LINEAR);
        self.bgs.push(tex);
        self.cfg.custom_backgrounds.push(file);
        self.cfg.background = self.bgs.len() - 1;
        self.cfg.save();
    }

    /// Удаляет свой фон по номеру в общем списке.
    fn remove_custom_background(&mut self, i: usize) {
        let first = BACKGROUNDS.len();
        if i < first || i >= self.bgs.len() {
            return;
        }
        let file = self.cfg.custom_backgrounds.remove(i - first);
        let _ = std::fs::remove_file(config::backgrounds_dir().join(file));
        self.bgs.remove(i);
        if self.cfg.background == i {
            self.cfg.background = 0;
        } else if self.cfg.background > i {
            self.cfg.background -= 1;
        }
        self.cfg.save();
    }

    fn start_net_check(&mut self) {
        self.net_checking = true;
        self.last_net = std::time::Instant::now();
        let (tx, ctx) = (self.tx.clone(), self.ctx.clone());
        std::thread::spawn(move || {
            let _ = tx.send(Msg::Online(github::is_online()));
            ctx.request_repaint();
        });
    }

    fn selected(&self) -> Option<&Build> {
        let id = self.cfg.selected.as_ref()?;
        self.builds.iter().find(|b| &b.id == id)
    }

    fn start_scan(&mut self) {
        self.op = Op::Scanning;
        let manual = self.cfg.manual_builds.clone();
        let (tx, ctx) = (self.tx.clone(), self.ctx.clone());
        std::thread::spawn(move || {
            let _ = tx.send(Msg::Scanned(scan::scan_all(&manual)));
            ctx.request_repaint();
        });
    }

    fn start_check(&mut self) {
        let Some(build) = self.selected().cloned() else { return };
        self.op = Op::Checking;
        self.found = None;
        self.status = None;
        let pre = self.cfg.allow_prerelease;
        let (tx, ctx) = (self.tx.clone(), self.ctx.clone());
        std::thread::spawn(move || {
            let _ = tx.send(Msg::Found(github::find(pre, &build.mc_version)));
            ctx.request_repaint();
        });
    }

    fn start_launcher_check(&mut self) {
        self.launcher_checking = true;
        self.launcher_status = None;
        self.launcher_found = None;
        let pre = self.cfg.allow_prerelease;
        let (tx, ctx) = (self.tx.clone(), self.ctx.clone());
        std::thread::spawn(move || {
            let _ = tx.send(Msg::LauncherChecked(github::find_launcher(pre)));
            ctx.request_repaint();
        });
    }

    fn start_launcher_update(&mut self) {
        let Some(f) = self.launcher_found.clone() else { return };
        self.launcher_progress = Some(0.0);
        self.launcher_status = None;
        let (tx, ctx) = (self.tx.clone(), self.ctx.clone());
        std::thread::spawn(move || {
            let (tx2, ctx2) = (tx.clone(), ctx.clone());
            let res = installer::update_launcher(&f, &mut |p| {
                let _ = tx2.send(Msg::LauncherProgress(p));
                ctx2.request_repaint();
            });
            let _ = tx.send(Msg::LauncherUpdated(res));
            ctx.request_repaint();
        });
    }

    fn start_install(&mut self) {
        let (Some(build), Some(f)) = (self.selected().cloned(), self.found.clone()) else { return };
        self.installing_for = Some((build.id.clone(), f.tag.clone()));
        self.op = Op::Installing(0.0);
        self.phase = "Готовимся…".into();
        self.status = None;
        let (tx, ctx) = (self.tx.clone(), self.ctx.clone());
        std::thread::spawn(move || {
            let (tx2, ctx2) = (tx.clone(), ctx.clone());
            let res = installer::install(&build, &f, &mut |p, label| {
                let _ = tx2.send(Msg::Progress(p, label.to_string()));
                ctx2.request_repaint();
            });
            let _ = tx.send(Msg::Done(res));
            ctx.request_repaint();
        });
    }

    fn on_msg(&mut self, m: Msg) {
        match m {
            Msg::Scanned(builds) => {
                self.builds = builds;
                self.op = Op::Idle;
                let ok = self.selected().map_or(false, |b| b.supported());
                if !ok {
                    self.cfg.selected = self.builds.iter().find(|b| b.supported()).map(|b| b.id.clone());
                    self.cfg.save();
                }
                // один раз при запуске тихо проверяем обновление уже установленного мода
                if !self.auto_checked {
                    self.auto_checked = true;
                    if self.selected().map_or(false, |b| b.supported() && b.installed.is_some()) {
                        self.silent_check = true;
                        self.start_check();
                    }
                }
            }
            Msg::LauncherChecked(res) => {
                self.launcher_checking = false;
                let silent = std::mem::take(&mut self.launcher_silent);
                match res {
                    Ok(Some(f)) if github::is_newer(&f.version, github::VERSION) => {
                        self.launcher_status = Some((format!("Доступна новая версия лаунчера: {}", f.version), false));
                        self.launcher_found = Some(f);
                    }
                    Ok(Some(_)) if !silent => {
                        self.launcher_status = Some(("У тебя последняя версия лаунчера".into(), false));
                    }
                    Ok(None) if !silent => {
                        self.launcher_status = Some(("В релизах нет файла лаунчера (ocl-launcher-X.Y.Z.exe)".into(), true));
                    }
                    Ok(_) => {}
                    Err(e) => {
                        if e.starts_with("Нет связи") {
                            self.online = false;
                        }
                        if !silent {
                            self.launcher_status = Some((e, true));
                        }
                    }
                }
            }
            Msg::LauncherProgress(p) => self.launcher_progress = Some(p),
            Msg::LauncherUpdated(res) => {
                self.launcher_progress = None;
                match res {
                    // новая копия уже запущена — закрываем эту
                    Ok(()) => self.ctx.send_viewport_cmd(egui::ViewportCommand::Close),
                    Err(e) => self.launcher_status = Some((e, true)),
                }
            }
            Msg::Online(ok) => {
                self.net_checking = false;
                self.online = ok;
                // как только появился интернет — один раз тихо проверяем обновление лаунчера
                if ok && !self.launcher_auto && !self.launcher_checking {
                    self.launcher_auto = true;
                    self.launcher_silent = true;
                    self.start_launcher_check();
                }
            }
            Msg::Found(res) => {
                let silent = std::mem::take(&mut self.silent_check);
                self.op = Op::Idle;
                match res {
                    Ok(f) => {
                        // версия, которая стоит сейчас (None — мод не установлен)
                        let local = self.selected().and_then(|b| {
                            b.installed.as_ref()?;
                            github::local_version(
                                b.installed.as_deref(),
                                self.cfg.installed.get(&b.id).map(|s| s.as_str()),
                            )
                        });
                        match local {
                            Some(l) if !github::is_newer(&f.tag, &l) => {
                                if !silent {
                                    self.status = Some((format!("Уже установлена актуальная версия {l}"), false));
                                }
                            }
                            Some(l) => {
                                self.status = Some((format!("Вышло обновление: {l} → {}", f.tag), false));
                                self.found = Some(f);
                            }
                            None => {
                                let mc = self.selected().map(|b| b.mc_version.clone()).unwrap_or_default();
                                self.status = Some((format!("Найдена версия {} для Minecraft {mc}", f.tag), false));
                                self.found = Some(f);
                            }
                        }
                    }
                    Err(e) => {
                        if e.starts_with("Нет связи") {
                            self.online = false;
                        }
                        if !silent {
                            self.status = Some((e, true));
                        }
                    }
                }
            }
            Msg::Progress(p, label) => {
                self.op = Op::Installing(p);
                self.phase = label;
            }
            Msg::Done(res) => match res {
                Ok(out) => {
                    if let Some((id, tag)) = self.installing_for.take() {
                        let key = out.new_build_id.clone().unwrap_or(id);
                        self.cfg.installed.insert(key, tag);
                        if let Some(n) = &out.new_build_id {
                            self.cfg.selected = Some(n.clone());
                        }
                        self.cfg.save();
                    }
                    self.found = None;
                    self.status = Some((out.message, false));
                    self.start_scan();
                }
                Err(e) => {
                    self.op = Op::Idle;
                    self.status = Some((e, true));
                }
            },
        }
    }

    fn paint_background(&self, ctx: &egui::Context) {
        let screen = ctx.screen_rect();
        let p = ctx.layer_painter(egui::LayerId::background());
        let bg = &self.bgs[self.cfg.background.min(self.bgs.len() - 1)];
        let ts = bg.size_vec2();
        let (ta, sa) = (ts.x / ts.y, screen.width() / screen.height());
        let uv = if sa > ta {
            let vh = ta / sa;
            Rect::from_min_max(pos2(0.0, (1.0 - vh) / 2.0), pos2(1.0, (1.0 + vh) / 2.0))
        } else {
            let uw = sa / ta;
            Rect::from_min_max(pos2((1.0 - uw) / 2.0, 0.0), pos2((1.0 + uw) / 2.0, 1.0))
        };
        p.image(bg.id(), screen, uv, Color32::WHITE);
        // лёгкое затемнение, чтобы текст читался
        p.rect_filled(screen, 0.0, Color32::from_black_alpha(105));
    }

    // ───────────────────────── Главный экран ─────────────────────────
    fn home(&mut self, ui: &mut Ui) {
        let sel = self.selected().cloned();
        let mut act = Act::None;

        ui.label(b("Добро пожаловать!", 40.0));
        ui.label(RichText::new("Управляй установкой и обновлениями OCL Client.").size(14.5).color(DIM));
        ui.add_space(16.0);

        card(ui, |ui| {
            ui.label(b("Твоя игра", 15.0));
            ui.add_space(6.0);
            match &sel {
                Some(build) => {
                    row(ui, "Сборка", |ui| {
                        ui.label(b(&build.name, 14.0));
                    });
                    row(ui, "Версия Minecraft", |ui| {
                        ui.label(b(&build.mc_version, 14.0));
                    });
                    row(ui, "Загрузчик", |ui| {
                        if build.needs_fabric() {
                            badge(ui, "Fabric установится сам", AMBER);
                        }
                        ui.label(b(&build.loader, 14.0));
                    });
                    row(ui, "OCL Client", |ui| match &build.installed {
                        Some(v) => badge(ui, &format!("Установлен {v}"), GREEN),
                        None => badge(ui, "Не установлен", DIM),
                    });
                }
                None => {
                    let t = if self.op == Op::Scanning {
                        "Ищем сборки на компьютере…"
                    } else {
                        "Fabric-сборки не найдены. Добавь вручную в «Мои сборки»."
                    };
                    ui.label(RichText::new(t).color(DIM));
                }
            }
        });
        ui.add_space(12.0);

        let needs = sel.as_ref().map_or(false, |s| s.needs_fabric());
        let can = matches!(self.op, Op::Idle) && sel.as_ref().map_or(false, |s| s.supported());
        let w = ui.available_width();
        match self.op {
            Op::Installing(p) => card(ui, |ui| {
                ui.label(b(self.phase.clone(), 15.0));
                ui.add_space(8.0);
                ui.add(egui::ProgressBar::new(p).fill(ACCENT).show_percentage());
            }),
            Op::Checking => {
                big_button(ui, Some(icons::DOWNLOAD), "Проверяем GitHub…", "", Kind::Primary, false, 104.0, w);
            }
            _ => {
                if !self.online {
                    big_button(ui, Some(icons::DOWNLOAD), "Нет доступа к интернету", "Проверьте ваше интернет-соединение и попробуйте ещё раз", Kind::Primary, false, 104.0, w);
                } else if let Some(f) = &self.found {
                    let (title, sub) = if needs {
                        (format!("Установить Fabric и OCL {}", f.tag), format!("+ Fabric API · {}", f.asset_name))
                    } else {
                        let upd = sel.as_ref().map_or(false, |s| s.installed.is_some());
                        (format!("{} OCL {}", if upd { "Обновить до" } else { "Установить" }, f.tag), f.asset_name.clone())
                    };
                    if big_button(ui, Some(icons::DOWNLOAD), &title, &sub, Kind::Primary, can, 104.0, w) {
                        act = Act::Install;
                    }
                } else if big_button(ui, Some(icons::DOWNLOAD), "Проверить обновления", if needs { "Найти OCL — Fabric поставим автоматически" } else { "Найти подходящую версию OCL" }, Kind::Primary, can, 104.0, w) {
                    act = Act::Check;
                }
            }
        }
        ui.add_space(10.0);

        let half = (ui.available_width() - ui.spacing().item_spacing.x) / 2.0;
        ui.horizontal(|ui| {
            if big_button(ui, Some(icons::FOLDER), "Мои сборки", "", Kind::Glass, true, 86.0, half) {
                act = Act::Screen(Screen::Builds);
            }
            if big_button(ui, Some(icons::SETTINGS), "Настройки", "", Kind::Glass, true, 86.0, half) {
                act = Act::Screen(Screen::Settings);
            }
        });

        ui.add_space(12.0);
        if let Some((t, err)) = &self.status {
            ui.label(RichText::new(t).color(if *err { RED } else { GREEN }));
        } else if self.op == Op::Idle && !can {
            let hint = match &sel {
                None => "Выбери сборку в «Мои сборки»".to_string(),
                Some(s) if s.loader.eq_ignore_ascii_case("vanilla") => format!(
                    "В {} добавь загрузчик Fabric в настройках сборки — после этого я установлю мод",
                    s.launcher
                ),
                Some(s) => format!("Сборка на {} — OCL работает только на Fabric", s.loader),
            };
            ui.label(RichText::new(hint).color(DIM));
        }

        match act {
            Act::Check => self.start_check(),
            Act::Install => self.start_install(),
            Act::Screen(s) => self.screen = s,
            Act::None => {}
        }
    }

    // ───────────────────────── Мои сборки ─────────────────────────
    fn builds_ui(&mut self, ui: &mut Ui) {
        let mut back = false;
        let mut rescan = false;
        let mut select: Option<String> = None;
        let mut remove: Option<String> = None;
        let mut browse = false;
        let mut add_draft = false;
        let mut cancel_draft = false;

        ui.horizontal(|ui| {
            if ui.button("← Назад").clicked() {
                back = true;
            }
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                if ui.add_enabled(self.op == Op::Idle, egui::Button::new("Пересканировать")).clicked() {
                    rescan = true;
                }
            });
        });
        ui.add_space(10.0);
        ui.label(b("Мои сборки", 30.0));
        ui.label(RichText::new("Найдены автоматически: Minecraft Launcher, Prism/MultiMC, CurseForge, Modrinth.").color(DIM).size(12.5));
        ui.add_space(10.0);

        let selected = self.cfg.selected.clone();
        egui::ScrollArea::vertical().max_height(ui.available_height() - 10.0).show(ui, |ui| {
            if self.builds.is_empty() {
                ui.label(RichText::new(if self.op == Op::Scanning { "Поиск…" } else { "Ничего не найдено." }).color(DIM));
            }
            for build in &self.builds {
                let is_sel = selected.as_ref() == Some(&build.id);
                egui::Frame::none()
                    .fill(glass(if is_sel { 190 } else { 150 }))
                    .stroke(if is_sel { Stroke::new(1.5_f32, ACCENT) } else { border() })
                    .rounding(Rounding::same(10.0))
                    .inner_margin(egui::Margin::same(13.0))
                    .show(ui, |ui| {
                        ui.set_width(ui.available_width());
                        ui.horizontal(|ui| {
                            ui.vertical(|ui| {
                                ui.label(b(&build.name, 14.5));
                                ui.label(RichText::new(format!("{} · {} · {}", build.mc_version, build.loader, build.launcher)).color(DIM).size(12.0));
                                match &build.installed {
                                    Some(v) => ui.label(RichText::new(format!("OCL Client {v} установлен")).color(GREEN).size(12.0)),
                                    None => ui.label(RichText::new("OCL Client не установлен").color(DIM).size(12.0)),
                                };
                                if build.needs_fabric() {
                                    ui.label(RichText::new("Fabric и Fabric API установятся автоматически").color(AMBER).size(12.0));
                                }
                            });
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                if !build.supported() {
                                    ui.label(RichText::new("нужен Fabric").color(DIM).size(12.0));
                                } else if is_sel {
                                    ui.label(b("Выбрана", 13.0).color(ACCENT));
                                } else if ui.button("Выбрать").clicked() {
                                    select = Some(build.id.clone());
                                }
                                if build.manual && ui.small_button("Убрать").clicked() {
                                    remove = Some(build.id.clone());
                                }
                            });
                        });
                    });
                ui.add_space(6.0);
            }

            ui.add_space(6.0);
            match &mut self.draft {
                None => {
                    if ui.button("+ Добавить сборку вручную").clicked() {
                        browse = true;
                    }
                }
                Some(d) => {
                    egui::Frame::none().fill(glass(150)).stroke(border()).rounding(Rounding::same(10.0)).inner_margin(egui::Margin::same(13.0)).show(ui, |ui| {
                        ui.set_width(ui.available_width());
                        ui.label(b("Новая сборка", 14.5));
                        ui.label(RichText::new(&d.dir).color(DIM).size(12.0));
                        ui.add_space(4.0);
                        ui.horizontal(|ui| {
                            ui.label("Название");
                            ui.text_edit_singleline(&mut d.name);
                        });
                        ui.horizontal(|ui| {
                            ui.label("Версия Minecraft");
                            ui.add(egui::TextEdit::singleline(&mut d.version).hint_text("1.21.4").desired_width(90.0));
                        });
                        ui.horizontal(|ui| {
                            let ok = !d.version.trim().is_empty() && !d.name.trim().is_empty();
                            if ui.add_enabled(ok, egui::Button::new("Добавить")).clicked() {
                                add_draft = true;
                            }
                            if ui.button("Отмена").clicked() {
                                cancel_draft = true;
                            }
                        });
                    });
                }
            }
        });

        if browse {
            if let Some(dir) = rfd::FileDialog::new().set_title("Папка сборки (где лежит mods)").pick_folder() {
                let name = dir.file_name().map(|n| n.to_string_lossy().to_string()).unwrap_or_default();
                self.draft = Some(Draft { dir: dir.to_string_lossy().to_string(), name, version: String::new() });
            }
        }
        if add_draft {
            if let Some(d) = self.draft.take() {
                self.cfg.manual_builds.push(ManualBuild { name: d.name.trim().into(), dir: d.dir, mc_version: d.version.trim().into() });
                self.cfg.save();
                self.start_scan();
            }
        }
        if cancel_draft {
            self.draft = None;
        }
        if let Some(id) = remove {
            self.cfg.manual_builds.retain(|m| format!("manual:{}:{}", m.dir, m.mc_version) != id);
            self.cfg.save();
            self.start_scan();
        }
        if let Some(id) = select {
            self.cfg.selected = Some(id);
            self.cfg.save();
            self.found = None;
            self.status = None;
        }
        if rescan {
            self.start_scan();
        }
        if back {
            self.screen = Screen::Home;
        }
    }

    // ───────────────────────── Настройки ─────────────────────────
    fn settings_ui(&mut self, ui: &mut Ui) {
        if ui.button("← Назад").clicked() {
            self.screen = Screen::Home;
        }
        ui.add_space(10.0);
        ui.label(b("Настройки", 30.0));
        ui.add_space(12.0);

        let mut changed = false;
        card(ui, |ui| {
            changed |= ui.checkbox(&mut self.cfg.allow_prerelease, "Показывать пре-релизы").changed();
        });
        if changed {
            self.cfg.save();
            self.found = None;
        }
        ui.add_space(10.0);
        card(ui, |ui| {
            ui.label(b("Фон", 14.5));
            ui.add_space(8.0);
            let mut picked = None;
            let mut remove = None;
            let mut add = false;
            ui.horizontal_wrapped(|ui| {
                ui.spacing_mut().item_spacing = vec2(10.0, 10.0);
                for i in 0..self.bgs.len() {
                    let name = BACKGROUNDS.get(i).map_or("Свой фон", |(n, _)| *n);
                    let tex = &self.bgs[i];
                    let (rect, resp) = ui.allocate_exact_size(vec2(76.0, 76.0), Sense::click());
                    // квадратный кадр по центру картинки
                    let ts = tex.size_vec2();
                    let uv = if ts.x > ts.y {
                        let w = ts.y / ts.x;
                        Rect::from_min_max(pos2((1.0 - w) / 2.0, 0.0), pos2((1.0 + w) / 2.0, 1.0))
                    } else {
                        let h = ts.x / ts.y;
                        Rect::from_min_max(pos2(0.0, (1.0 - h) / 2.0), pos2(1.0, (1.0 + h) / 2.0))
                    };
                    let p = ui.painter();
                    p.image(tex.id(), rect, uv, Color32::WHITE);
                    if self.cfg.background == i {
                        p.rect_stroke(rect.expand(2.0), Rounding::same(2.0), Stroke::new(2.0_f32, ACCENT));
                    } else if resp.hovered() {
                        p.rect_stroke(rect, Rounding::same(0.0), Stroke::new(1.5_f32, ACCENT.gamma_multiply(0.7)));
                    }
                    if resp.hovered() {
                        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                    }
                    let resp = resp.on_hover_text(name);
                    if resp.clicked() {
                        picked = Some(i);
                    }
                    if i >= BACKGROUNDS.len() {
                        resp.context_menu(|ui| {
                            if ui.button("Удалить фон").clicked() {
                                remove = Some(i);
                                ui.close_menu();
                            }
                        });
                    }
                }

                // квадратик «+» — добавить свою картинку
                let (rect, resp) = ui.allocate_exact_size(vec2(76.0, 76.0), Sense::click());
                let hov = resp.hovered();
                let col = if hov { ACCENT } else { Color32::from_gray(190) };
                let p = ui.painter();
                p.rect_filled(rect, 0.0, glass(if hov { 210 } else { 160 }));
                let c = rect.center();
                p.rect_filled(Rect::from_center_size(c, vec2(32.0, 5.0)), Rounding::same(2.0), col);
                p.rect_filled(Rect::from_center_size(c, vec2(5.0, 32.0)), Rounding::same(2.0), col);
                if hov {
                    ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                }
                if resp.on_hover_text("Добавить свою картинку").clicked() {
                    add = true;
                }
            });
            if let Some(e) = &self.bg_error {
                ui.add_space(6.0);
                ui.label(RichText::new(e).color(RED).size(12.0));
            }
            if let Some(i) = remove {
                self.remove_custom_background(i);
            } else if let Some(i) = picked {
                self.cfg.background = i;
                self.cfg.save();
            }
            if add {
                self.add_custom_background();
            }
        });
        ui.add_space(10.0);
        card(ui, |ui| {
            ui.label(b(format!("Версия лаунчера: {}", github::VERSION), 14.5));
        });
    }
}

impl eframe::App for App {
    fn clear_color(&self, _visuals: &egui::Visuals) -> [f32; 4] {
        [0.05, 0.04, 0.04, 1.0]
    }

    fn update(&mut self, ctx: &egui::Context, _: &mut eframe::Frame) {
        while let Ok(m) = self.rx.try_recv() {
            self.on_msg(m);
        }
        // пока нет интернета — раз в 5 секунд проверяем, не появился ли
        if !self.online {
            if !self.net_checking && self.last_net.elapsed() >= std::time::Duration::from_secs(5) {
                self.start_net_check();
            }
            ctx.request_repaint_after(std::time::Duration::from_secs(1));
        }
        // F11 — полноэкранный режим без заголовка окна (повторное нажатие возвращает обратно)
        if ctx.input(|i| i.key_pressed(egui::Key::F11)) {
            let full = ctx.input(|i| i.viewport().fullscreen.unwrap_or(false));
            ctx.send_viewport_cmd(egui::ViewportCommand::Fullscreen(!full));
        }
        self.paint_background(ctx);
        let full = ctx.input(|i| i.viewport().fullscreen.unwrap_or(false));
        if !full {
            self.title_bar(ctx);
        }
        let side = ((ctx.screen_rect().width() - 640.0) / 2.0).max(24.0);
        egui::CentralPanel::default()
            .frame(egui::Frame::none().inner_margin(egui::Margin { left: side, right: side, top: if full { 26.0 } else { 14.0 }, bottom: 20.0 }))
            .show(ctx, |ui| match self.screen {
                Screen::Home => self.home(ui),
                Screen::Builds => self.builds_ui(ui),
                Screen::Settings => self.settings_ui(ui),
            });
        self.update_notice(ctx);
    }
}

impl App {
    /// Собственная шапка окна: фон продолжается под ней, слева иконка и название,
    /// справа — свернуть / развернуть / закрыть. Таскать окно можно за любое место шапки.
    fn title_bar(&mut self, ctx: &egui::Context) {
        let maximized = ctx.input(|i| i.viewport().maximized.unwrap_or(false));
        egui::TopBottomPanel::top("titlebar")
            .exact_height(34.0)
            .frame(egui::Frame::none())
            .show(ctx, |ui| {
                let bar = ui.max_rect();
                let (btn_w, p) = (46.0, ui.painter().clone());

                // перетаскивание окна и двойной клик — развернуть/восстановить
                let drag_rect = Rect::from_min_max(bar.min, pos2(bar.max.x - btn_w * 3.0, bar.max.y));
                let drag = ui.interact(drag_rect, egui::Id::new("titlebar_drag"), Sense::click_and_drag());
                if drag.drag_started() {
                    ctx.send_viewport_cmd(egui::ViewportCommand::StartDrag);
                }
                if drag.double_clicked() {
                    ctx.send_viewport_cmd(egui::ViewportCommand::Maximized(!maximized));
                }

                let icon = Rect::from_center_size(pos2(bar.min.x + 21.0, bar.center().y), vec2(18.0, 18.0));
                let full_uv = Rect::from_min_max(pos2(0.0, 0.0), pos2(1.0, 1.0));
                p.image(self.icon_tex.id(), icon, full_uv, Color32::WHITE);
                p.text(pos2(icon.max.x + 9.0, bar.center().y), Align2::LEFT_CENTER, "OCL Launcher", FontId::proportional(13.0), TEXT);

                for k in 0..3 {
                    let x = bar.max.x - btn_w * (3 - k) as f32;
                    let r = Rect::from_min_size(pos2(x, bar.min.y), vec2(btn_w, bar.height()));
                    let resp = ui.interact(r, egui::Id::new(("window_btn", k)), Sense::click());
                    let hot = resp.hovered();
                    if hot {
                        let fill = if k == 2 { Color32::from_rgb(232, 17, 35) } else { Color32::from_white_alpha(28) };
                        p.rect_filled(r, 0.0, fill);
                    }
                    let s = Stroke::new(1.2_f32, if hot && k == 2 { Color32::WHITE } else { TEXT });
                    let c = r.center();
                    match k {
                        0 => {
                            p.line_segment([pos2(c.x - 5.0, c.y), pos2(c.x + 5.0, c.y)], s);
                        }
                        1 if !maximized => {
                            p.rect_stroke(Rect::from_center_size(c, vec2(10.0, 10.0)), 0.0, s);
                        }
                        1 => {
                            // «восстановить»: два наложенных квадрата
                            p.rect_stroke(Rect::from_min_max(pos2(c.x - 5.0, c.y - 3.0), pos2(c.x + 3.0, c.y + 5.0)), 0.0, s);
                            for seg in [
                                [pos2(c.x - 3.0, c.y - 3.0), pos2(c.x - 3.0, c.y - 5.0)],
                                [pos2(c.x - 3.0, c.y - 5.0), pos2(c.x + 5.0, c.y - 5.0)],
                                [pos2(c.x + 5.0, c.y - 5.0), pos2(c.x + 5.0, c.y + 3.0)],
                                [pos2(c.x + 5.0, c.y + 3.0), pos2(c.x + 3.0, c.y + 3.0)],
                            ] {
                                p.line_segment(seg, s);
                            }
                        }
                        _ => {
                            p.line_segment([pos2(c.x - 5.0, c.y - 5.0), pos2(c.x + 5.0, c.y + 5.0)], s);
                            p.line_segment([pos2(c.x + 5.0, c.y - 5.0), pos2(c.x - 5.0, c.y + 5.0)], s);
                        }
                    }
                    if resp.clicked() {
                        match k {
                            0 => ctx.send_viewport_cmd(egui::ViewportCommand::Minimized(true)),
                            1 => ctx.send_viewport_cmd(egui::ViewportCommand::Maximized(!maximized)),
                            _ => ctx.send_viewport_cmd(egui::ViewportCommand::Close),
                        }
                    }
                }
            });
    }

    /// Плашка в левом нижнем углу: «Доступно обновление X.Y.Z» + кнопка «Обновить».
    fn update_notice(&mut self, ctx: &egui::Context) {
        let Some(f) = self.launcher_found.clone() else { return };
        let progress = self.launcher_progress;
        let error = self.launcher_status.as_ref().filter(|(_, e)| *e).map(|(t, _)| t.clone());
        let mut click = false;
        egui::Area::new(egui::Id::new("launcher_update_notice"))
            .anchor(Align2::LEFT_BOTTOM, vec2(16.0, -14.0))
            .show(ctx, |ui| {
                egui::Frame::none()
                    .fill(glass(200))
                    .stroke(border())
                    .rounding(Rounding::same(10.0))
                    .inner_margin(egui::Margin::symmetric(12.0, 8.0))
                    .show(ui, |ui| {
                        ui.horizontal(|ui| {
                            // белый круг с чёрным восклицательным знаком
                            let (rect, _) = ui.allocate_exact_size(vec2(24.0, 24.0), Sense::hover());
                            let (p, c) = (ui.painter(), rect.center());
                            p.circle_filled(c, 12.0, Color32::WHITE);
                            p.rect_filled(Rect::from_center_size(pos2(c.x, c.y - 3.0), vec2(3.6, 10.0)), Rounding::same(1.5), Color32::BLACK);
                            p.rect_filled(Rect::from_center_size(pos2(c.x, c.y + 6.5), vec2(3.6, 3.6)), Rounding::same(1.0), Color32::BLACK);
                            match progress {
                                Some(pr) => {
                                    ui.label(RichText::new(format!("Обновляем лаунчер… {}%", (pr * 100.0) as u32)).color(TEXT));
                                }
                                None => {
                                    ui.label(RichText::new(format!("Доступно обновление {}", f.version)).color(TEXT));
                                    let btn = egui::Button::new(RichText::new("Обновить").color(ON_ACCENT)).fill(ACCENT);
                                    if ui.add(btn).clicked() {
                                        click = true;
                                    }
                                }
                            }
                        });
                        if let (Some(e), None) = (&error, progress) {
                            ui.label(RichText::new(e).color(RED).size(12.0));
                        }
                    });
            });
        if click {
            self.start_launcher_update();
        }
    }
}

// ───────────────────────── Виджеты ─────────────────────────
fn card(ui: &mut Ui, add: impl FnOnce(&mut Ui)) {
    egui::Frame::none()
        .fill(glass(150))
        .stroke(border())
        .rounding(Rounding::same(10.0))
        .inner_margin(egui::Margin::same(15.0))
        .show(ui, |ui| {
            ui.set_width(ui.available_width());
            add(ui);
        });
}

fn row(ui: &mut Ui, label: &str, right: impl FnOnce(&mut Ui)) {
    ui.horizontal(|ui| {
        ui.label(RichText::new(label).color(DIM));
        ui.with_layout(Layout::right_to_left(Align::Center), right);
    });
}

fn badge(ui: &mut Ui, text: &str, color: Color32) {
    egui::Frame::none()
        .fill(color.gamma_multiply(0.16))
        .stroke(Stroke::new(1.0_f32, color.gamma_multiply(0.35)))
        .rounding(Rounding::same(20.0))
        .inner_margin(egui::Margin::symmetric(10.0, 2.0))
        .show(ui, |ui| {
            ui.label(RichText::new(text).color(color).size(12.0));
        });
}

#[derive(Clone, Copy, PartialEq)]
enum Kind {
    Primary,
    Glass,
}

fn draw_icon(p: &egui::Painter, icon: icons::Icon, center: egui::Pos2, size: f32, color: Color32) {
    let s = size / 24.0;
    let o = center - vec2(12.0, 12.0) * s;
    let w = (2.0 * s).max(1.4);
    for (closed, pts) in icon {
        let v: Vec<egui::Pos2> = pts.iter().map(|q| pos2(o.x + q[0] * s, o.y + q[1] * s)).collect();
        if v.len() == 1 {
            p.circle_filled(v[0], w / 2.0, color);
            continue;
        }
        if *closed {
            p.add(egui::Shape::closed_line(v, Stroke::new(w, color)));
        } else {
            p.add(egui::Shape::line(v.clone(), Stroke::new(w, color)));
            p.circle_filled(v[0], w / 2.0, color);
            p.circle_filled(*v.last().unwrap(), w / 2.0, color);
        }
    }
}

#[allow(clippy::too_many_arguments)]
fn big_button(ui: &mut Ui, icon: Option<icons::Icon>, title: &str, sub: &str, kind: Kind, enabled: bool, h: f32, w: f32) -> bool {
    let sense = if enabled { Sense::click() } else { Sense::hover() };
    let (rect, resp) = ui.allocate_exact_size(vec2(w, h), sense);
    let hovered = enabled && resp.hovered();

    let (fill, stroke, title_c, sub_c) = match (kind, enabled) {
        (Kind::Primary, true) => (if hovered { ACCENT_HOVER } else { ACCENT }, Stroke::NONE, ON_ACCENT, Color32::from_rgb(78, 44, 18)),
        (Kind::Primary, false) => (Color32::from_rgba_unmultiplied(236, 134, 56, 60), border(), Color32::from_gray(165), Color32::from_gray(130)),
        (Kind::Glass, true) => (
            glass(if hovered { 200 } else { 150 }),
            if hovered { Stroke::new(1.0_f32, ACCENT.gamma_multiply(0.7)) } else { border() },
            TEXT,
            DIM,
        ),
        (Kind::Glass, false) => (glass(110), border(), Color32::from_gray(140), Color32::from_gray(110)),
    };
    let p = ui.painter();
    p.rect(rect, Rounding::same(10.0), fill, stroke);

    let c = rect.center_top();
    let has_sub = !sub.is_empty();
    let (iy, ty) = if has_sub { (0.27, 0.58) } else { (0.34, 0.70) };
    if let Some(ic) = icon {
        draw_icon(p, ic, pos2(c.x, rect.top() + h * iy), 24.0, title_c);
    }
    p.text(pos2(c.x, rect.top() + h * ty), Align2::CENTER_CENTER, title, bold_font(16.0), title_c);
    if has_sub {
        p.text(pos2(c.x, rect.top() + h * 0.80), Align2::CENTER_CENTER, sub, FontId::proportional(12.5), sub_c);
    }
    if hovered {
        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
    }
    enabled && resp.clicked()
}

// ───────────────────────── Ресурсы ─────────────────────────
/// Доступные фоны: (название для подсказки, файл). Чтобы добавить фон — положи картинку в assets и допиши сюда.
const BACKGROUNDS: [(&str, &[u8]); 4] = [
    ("Пещера", include_bytes!("../assets/bg.jpg")),
    ("Океан", include_bytes!("../assets/bg_ocean.jpg")),
    ("Рассвет", include_bytes!("../assets/bg_dawn.jpg")),
	("Эндер мир", include_bytes!("../assets/bg_end.jpg")),
];

fn load_icon_tex(ctx: &egui::Context) -> egui::TextureHandle {
    ctx.load_texture(
        "app-icon",
        egui::ColorImage::from_rgba_unmultiplied([256, 256], include_bytes!("../assets/icon.rgba")),
        egui::TextureOptions::LINEAR,
    )
}

/// Сила размытия фона (на ширине 1280 px) — как у встроенных фонов.
const BG_BLUR_SIGMA: f32 = 3.0;

/// Декодирует картинку и размывает её. Сначала уменьшаем до 1280 px: так быстрее,
/// а на размытом фоне потери резкости всё равно не видно.
fn blurred_image(bytes: &[u8]) -> Result<egui::ColorImage, String> {
    let img = image::load_from_memory(bytes)
        .map_err(|e| format!("Не удалось открыть картинку (подойдут PNG, JPG, WEBP, BMP): {e}"))?;
    let img = img.resize(1280, 1280, image::imageops::FilterType::Triangle);
    let blurred = image::imageops::blur(&img.to_rgba8(), BG_BLUR_SIGMA);
    let size = [blurred.width() as usize, blurred.height() as usize];
    Ok(egui::ColorImage::from_rgba_unmultiplied(size, blurred.as_raw()))
}

/// Встроенные фоны, затем свои. Своих, которые не удалось открыть, из конфига убираем.
fn load_bgs(ctx: &egui::Context, cfg: &mut Config) -> Vec<egui::TextureHandle> {
    let mut out: Vec<egui::TextureHandle> = BACKGROUNDS
        .iter()
        .enumerate()
        .map(|(i, (name, bytes))| {
            let img = image::load_from_memory(bytes)
                .unwrap_or_else(|_| panic!("фон {name}"))
                .to_rgba8();
            let size = [img.width() as usize, img.height() as usize];
            ctx.load_texture(
                format!("bg{i}"),
                egui::ColorImage::from_rgba_unmultiplied(size, img.as_raw()),
                egui::TextureOptions::LINEAR,
            )
        })
        .collect();
    let dir = config::backgrounds_dir();
    let mut kept = Vec::new();
    for file in &cfg.custom_backgrounds {
        let img = std::fs::read(dir.join(file)).ok().and_then(|b| blurred_image(&b).ok());
        if let Some(img) = img {
            out.push(ctx.load_texture(format!("bg-custom-{file}"), img, egui::TextureOptions::LINEAR));
            kept.push(file.clone());
        }
    }
    cfg.custom_backgrounds = kept;
    out
}

/// Берём системный Segoe UI (есть на любом Windows) — выглядит нативно и поддерживает кириллицу.
fn setup_fonts(ctx: &egui::Context) {
    let mut fonts = egui::FontDefinitions::default();
    let dir = std::env::var_os("WINDIR")
        .map(std::path::PathBuf::from)
        .unwrap_or_else(|| "C:\\Windows".into())
        .join("Fonts");

    if let Ok(bytes) = std::fs::read(dir.join("segoeui.ttf")) {
        fonts.font_data.insert("segoe".into(), egui::FontData::from_owned(bytes).into());
        fonts.families.get_mut(&FontFamily::Proportional).unwrap().insert(0, "segoe".into());
    }
    let mut bold_list: Vec<String> = Vec::new();
    if let Ok(bytes) = std::fs::read(dir.join("segoeuib.ttf")) {
        fonts.font_data.insert("segoe-bold".into(), egui::FontData::from_owned(bytes).into());
        bold_list.push("segoe-bold".into());
    }
    bold_list.extend(fonts.families[&FontFamily::Proportional].clone());
    fonts.families.insert(FontFamily::Name("bold".into()), bold_list);
    ctx.set_fonts(fonts);
}

fn setup_style(ctx: &egui::Context) {
    let mut v = egui::Visuals::dark();
    v.panel_fill = Color32::TRANSPARENT;
    v.extreme_bg_color = Color32::from_rgb(20, 14, 13);
    v.selection.bg_fill = ACCENT.gamma_multiply(0.45);
    v.selection.stroke = Stroke::new(1.0_f32, ACCENT);
    let r = Rounding::same(8.0);
    v.widgets.noninteractive.fg_stroke = Stroke::new(1.0_f32, TEXT);
    for (w, fill, stroke) in [
        (&mut v.widgets.inactive, glass(150), border()),
        (&mut v.widgets.hovered, glass(205), Stroke::new(1.0_f32, ACCENT.gamma_multiply(0.7))),
        (&mut v.widgets.active, glass(230), Stroke::new(1.0_f32, ACCENT)),
    ] {
        w.weak_bg_fill = fill;
        w.bg_fill = fill;
        w.bg_stroke = stroke;
        w.rounding = r;
        w.fg_stroke = Stroke::new(1.0_f32, TEXT);
    }
    ctx.set_visuals(v);
    ctx.style_mut(|s| {
        s.spacing.item_spacing = vec2(10.0, 8.0);
        s.spacing.button_padding = vec2(14.0, 6.0);
    });
}

/// Запрещает второй экземпляр лаунчера. Файл-замок открывается с эксклюзивным доступом
/// (share_mode(0)): пока лаунчер жив, второй процесс открыть его не сможет, а при закрытии
/// или падении Windows снимает замок сама, так что «залипнуть» он не может.
/// Err(()) — лаунчер уже запущен. Ok(файл) нужно держать до конца работы программы.
#[cfg(windows)]
fn acquire_single_instance(after_update: bool) -> Result<Option<std::fs::File>, ()> {
    use std::os::windows::fs::OpenOptionsExt;
    const ERROR_SHARING_VIOLATION: i32 = 32;
    let path = config::config_path().with_file_name("instance.lock");
    if let Some(dir) = path.parent() {
        let _ = std::fs::create_dir_all(dir);
    }
    // после самообновления старая копия ещё несколько мгновений держит замок — ждём её выхода
    let attempts = if after_update { 25 } else { 1 };
    for i in 0..attempts {
        match std::fs::OpenOptions::new()
            .write(true)
            .create(true)
            .share_mode(0)
            .open(&path)
        {
            Ok(f) => return Ok(Some(f)),
            Err(e) if e.raw_os_error() == Some(ERROR_SHARING_VIOLATION) => {
                if i + 1 < attempts {
                    std::thread::sleep(std::time::Duration::from_millis(200));
                }
            }
            // другая ошибка (нет прав и т.п.) — не мешаем запуску
            Err(_) => return Ok(None),
        }
    }
    Err(())
}

#[cfg(not(windows))]
fn acquire_single_instance(_after_update: bool) -> Result<Option<std::fs::File>, ()> {
    Ok(None)
}

/// Иконка окна и панели задач: 256×256 RGBA (assets/icon.rgba), круг с прозрачными углами.
fn app_icon() -> egui::IconData {
    egui::IconData {
        rgba: include_bytes!("../assets/icon.rgba").to_vec(),
        width: 256,
        height: 256,
    }
}

fn main() -> eframe::Result<()> {
    let after_update = std::env::args().any(|a| a == "--after-update");
    let _instance = match acquire_single_instance(after_update) {
        Ok(guard) => guard,
        Err(()) => return Ok(()), // уже запущен — второе окно не открываем
    };
    // убираем старую копию после самообновления (если не вышло сейчас — уберём при следующем запуске)
    if let Ok(exe) = std::env::current_exe() {
        let _ = std::fs::remove_file(exe.with_extension("old"));
    }
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([780.0, 744.0])
            .with_min_inner_size([780.0, 744.0])
            .with_decorations(false) // своя шапка вместо стандартного title
            .with_resizable(true)
            .with_maximize_button(true)
            .with_icon(app_icon()),
        centered: true, // окно при запуске — по центру экрана
        ..Default::default()
    };
    eframe::run_native(
        "OCL Launcher",
        options,
        Box::new(|cc| {
            setup_fonts(&cc.egui_ctx);
            setup_style(&cc.egui_ctx);
            Ok(Box::new(App::new(cc.egui_ctx.clone())))
        }),
    )
}
