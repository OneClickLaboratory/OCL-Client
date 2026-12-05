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
fn border() -> Stroke {
    Stroke::new(1.0, Color32::from_rgba_unmultiplied(255, 255, 255, 30))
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
    bg: egui::TextureHandle,
    tx: Sender<Msg>,
    rx: Receiver<Msg>,
    ctx: egui::Context,
}

impl App {
    fn new(ctx: egui::Context) -> Self {
        let (tx, rx) = channel();
        let mut app = Self {
            cfg: Config::load(),
            builds: vec![],
            screen: Screen::Home,
            op: Op::Idle,
            found: None,
            status: None,
            installing_for: None,
            draft: None,
            phase: String::new(),
            bg: load_bg(&ctx),
            tx,
            rx,
            ctx,
        };
        app.start_scan();
        app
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
            }
            Msg::Found(res) => {
                self.op = Op::Idle;
                match res {
                    Ok(f) => {
                        let up_to_date = self.selected().map_or(false, |b| {
                            b.installed.is_some() && self.cfg.installed.get(&b.id) == Some(&f.tag)
                        });
                        if up_to_date {
                            self.status = Some((format!("Уже установлена актуальная версия {}", f.tag), false));
                        } else {
                            let mc = self.selected().map(|b| b.mc_version.clone()).unwrap_or_default();
                            self.status = Some((format!("Найдена версия {} для Minecraft {mc}", f.tag), false));
                            self.found = Some(f);
                        }
                    }
                    Err(e) => self.status = Some((e, true)),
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
        let ts = self.bg.size_vec2();
        let (ta, sa) = (ts.x / ts.y, screen.width() / screen.height());
        let uv = if sa > ta {
            let vh = ta / sa;
            Rect::from_min_max(pos2(0.0, (1.0 - vh) / 2.0), pos2(1.0, (1.0 + vh) / 2.0))
        } else {
            let uw = sa / ta;
            Rect::from_min_max(pos2((1.0 - uw) / 2.0, 0.0), pos2((1.0 + uw) / 2.0, 1.0))
        };
        p.image(self.bg.id(), screen, uv, Color32::WHITE);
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
                if let Some(f) = &self.found {
                    let (title, sub) = if needs {
                        (format!("Установить Fabric и OCL {}", f.tag), format!("+ Fabric API · {}", f.asset_name))
                    } else {
                        (format!("Установить OCL {}", f.tag), f.asset_name.clone())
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
                    .stroke(if is_sel { Stroke::new(1.5, ACCENT) } else { border() })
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
        ui.add_space(12.0);
        ui.label(RichText::new(format!("Обновления: github.com/{}", config::REPO)).color(DIM).size(12.0));
        ui.label(RichText::new(format!("Конфиг: {}", config::config_path().display())).color(DIM).size(11.0));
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
        self.paint_background(ctx);
        let side = ((ctx.screen_rect().width() - 640.0) / 2.0).max(24.0);
        egui::CentralPanel::default()
            .frame(egui::Frame::none().inner_margin(egui::Margin { left: side, right: side, top: 26.0, bottom: 20.0 }))
            .show(ctx, |ui| match self.screen {
                Screen::Home => self.home(ui),
                Screen::Builds => self.builds_ui(ui),
                Screen::Settings => self.settings_ui(ui),
            });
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
        .stroke(Stroke::new(1.0, color.gamma_multiply(0.35)))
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
            if hovered { Stroke::new(1.0, ACCENT.gamma_multiply(0.7)) } else { border() },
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
fn load_bg(ctx: &egui::Context) -> egui::TextureHandle {
    let img = image::load_from_memory(include_bytes!("../assets/bg.jpg"))
        .expect("bg.jpg")
        .to_rgba8();
    let size = [img.width() as usize, img.height() as usize];
    ctx.load_texture(
        "bg",
        egui::ColorImage::from_rgba_unmultiplied(size, img.as_raw()),
        egui::TextureOptions::LINEAR,
    )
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
    v.selection.stroke = Stroke::new(1.0, ACCENT);
    let r = Rounding::same(8.0);
    v.widgets.noninteractive.fg_stroke = Stroke::new(1.0, TEXT);
    for (w, fill, stroke) in [
        (&mut v.widgets.inactive, glass(150), border()),
        (&mut v.widgets.hovered, glass(205), Stroke::new(1.0, ACCENT.gamma_multiply(0.7))),
        (&mut v.widgets.active, glass(230), Stroke::new(1.0, ACCENT)),
    ] {
        w.weak_bg_fill = fill;
        w.bg_fill = fill;
        w.bg_stroke = stroke;
        w.rounding = r;
        w.fg_stroke = Stroke::new(1.0, TEXT);
    }
    ctx.set_visuals(v);
    ctx.style_mut(|s| {
        s.spacing.item_spacing = vec2(10.0, 8.0);
        s.spacing.button_padding = vec2(14.0, 6.0);
    });
}

fn main() -> eframe::Result<()> {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([780.0, 720.0])
            .with_resizable(false),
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
