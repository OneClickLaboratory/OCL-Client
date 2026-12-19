package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.util.Compat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.MenuSounds;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.misc.ActionSoundsModule;
import dev.ocl.client.module.misc.KeySoundsModule;
import dev.ocl.client.module.misc.MenuSoundsModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.SoundStudio;
import dev.ocl.client.util.WaveEdit;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Sounds — студия звуков. Вкладки: «Мир» (любой звук игры: выключить, громкость, высота тона, замена), «Клавиши», «Действия», «Меню».
 * Справа всегда библиотека звуков: клик — прослушать, перетащи звук на слот («Замена» или клавиша/действие), чтобы назначить.
 */
public final class SoundsPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, int cy1, int cy2, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h && my >= cy1 && my < cy2; }
    }

    private record Drop(int x, int y, int w, int h, Consumer<String> accept) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Slider(String id, int x, int y, int w, double min, double max, double step, DoubleConsumer set) {}

    private record Row(String selKey, String target, String title, String sub) {}

    private final List<Hit> hits = new ArrayList<>();
    private final List<Drop> drops = new ArrayList<>();
    private final List<Slider> sliders = new ArrayList<>();

    private int tab;               // 0 мир, 1 клавиши, 2 действия, 3 меню
    private int cat;               // 0..6 категории, 7 — недавние
    private int libTab;            // 0 свои, 1 пресеты, 2 все звуки игры
    private String selKey = "";    // выбранная группа
    private String target = "";    // что настраиваем: группа или конкретный звук
    private String listQuery = "", libQuery = "";
    private int focus;             // 1 поиск списка, 2 поиск библиотеки
    private final SmoothScroll listScroll = new SmoothScroll();
    private final SmoothScroll libScroll = new SmoothScroll();
    private final SmoothScroll slotScroll = new SmoothScroll();
    private double listMax, libMax, slotMax;
    private int mx, my;

    private String pressRef, dragRef;
    private int pressX, pressY;
    private String dragSlider;

    private boolean libOpen;       // выдвижная библиотека (узкое окно)
    private WaveEdit edit;         // открытый редактор обрезки
    private int dragHandle;        // 1 — начало, 2 — конец
    private long playStart, playUntil;
    private int libX1, libX2;      // где сейчас видна библиотека (для прокрутки)
    private int listX2;            // правая граница списка звуков (вкладка «Мир»)

    // ------------------------------------------------------------------ вспомогательное

    private void clip(DrawContext ctx, int x1, int y1, int x2, int y2) { ctx.enableScissor(x1, y1, x2, y2); }

    private void btn(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String label, boolean on, Runnable run) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(on ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD));
        String t = tr.trimToWidth(label, w - 6);
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2, on ? Theme.TEXT : hov ? Theme.TEXT : 0xFFB4B4BE, false);
        hits.add(new Hit(x, y, w, h, 0, 100000, run));
    }

    private void toggle(DrawContext ctx, TextRenderer tr, int x, int y, String label, boolean on, Runnable run) {
        Render2D.round(ctx, x, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? x + 10 : x + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
        ctx.drawText(tr, label, x + 24, y + 1, Theme.TEXT, false);
        hits.add(new Hit(x, y - 2, 24 + tr.getWidth(label), 13, 0, 100000, run));
    }

    private void slider(DrawContext ctx, TextRenderer tr, String id, int x, int y, int w, String label, double min, double max,
                        double step, double cur, String shown, DoubleConsumer set) {
        ctx.drawText(tr, label, x, y, Theme.TEXT_DIM, false);
        String s = shown;
        ctx.drawText(tr, s, x + w - tr.getWidth(s), y, Theme.TEXT, false);
        int by = y + 11;
        Render2D.round(ctx, x, by, w, 6, Theme.OFF);
        double f = Math.max(0, Math.min(1, (cur - min) / (max - min)));
        int fw = (int) (w * f);
        if (fw > 0) Render2D.round(ctx, x, by, fw, 6, Theme.ACCENT);
        ctx.fill(x + Math.max(0, fw - 2), by - 2, x + Math.max(0, fw - 2) + 4, by + 8, Theme.TEXT);
        sliders.add(new Slider(id, x, by - 4, w, min, max, step, set));
    }

    private void applySlider(Slider s, double mouseX) {
        double f = Math.max(0, Math.min(1, (mouseX - s.x()) / s.w()));
        double v = s.min() + f * (s.max() - s.min());
        v = Math.round(v / s.step()) * s.step();
        v = Math.max(s.min(), Math.min(s.max(), v));
        s.set().accept(v);
    }

    private void panel(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String title) {
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, title, x + 8, y + 7, Theme.TEXT_DIM, false);
    }

    private boolean dragging() { return dragRef != null; }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(PageContext c, int mouseX, int mouseY) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        mx = mouseX; my = mouseY;
        hits.clear(); drops.clear(); sliders.clear();
        SoundStudio.pageOpen();

        // перетаскивание: пока кнопка зажата на строке библиотеки — ждём сдвига
        if (pressRef != null && dragRef == null && Math.abs(mx - pressX) + Math.abs(my - pressY) > 6) dragRef = pressRef;
        for (Slider s : sliders) { /* заполняется ниже, перетаскивание применяется после построения */ }

        int x = c.x(), y = c.y(), w = c.w(), h = c.h();

        // ---------- верхняя панель ----------
        String[] tabs = {"Мир", "Клавиши", "Действия", "Меню"};
        int tx = x;
        for (int i = 0; i < tabs.length; i++) {
            int tw = tr.getWidth(tabs[i]) + 22;
            boolean sel = tab == i, hov = mx >= tx && mx < tx + tw && my >= y && my < y + 20;
            Render2D.round(ctx, tx, y, tw, 20, MenuBackground.panel(sel || hov ? Theme.CARD_HI : Theme.CARD));
            if (sel) ctx.fill(tx + 2, y + 18, tx + tw - 2, y + 20, Theme.ACCENT);
            ctx.drawText(tr, tabs[i], tx + 11, y + 6, sel ? Theme.TEXT : Theme.TEXT_DIM, false);
            int idx = i;
            hits.add(new Hit(tx, y, tw, 20, 0, 100000, () -> { tab = idx; slotScroll.reset(); }));
            tx += tw + 4;
        }
        boolean wide = w >= 640;
        String tl = "Студия";
        int togW = 24 + tr.getWidth(tl);
        int rxs = x + w - togW;
        toggle(ctx, tr, rxs, y + 5, tl, SoundStudio.enabled(), () -> SoundStudio.setEnabled(!SoundStudio.enabled()));
        if (!wide) {
            String lb = libOpen ? "× Библиотека" : "♪ Библиотека";
            int lw = tr.getWidth(lb) + 14;
            if (rxs - 8 - lw < tx) { lb = libOpen ? "×" : "♪"; lw = 22; }
            btn(ctx, tr, rxs - 8 - lw, y + 2, lw, 16, lb, libOpen, () -> libOpen = !libOpen);
        }

        int by = y + 26, bh = h - 26;
        int gap = 6;
        libX1 = libX2 = 0;
        if (wide) {
            int libW = Math.max(190, (int) (w * 0.28));
            int mainW = w - libW - gap;
            int leftW = Math.max(150, (int) (mainW * 0.42));
            listX2 = x + leftW;
            if (tab == 0) renderWorld(ctx, tr, x, by, mainW, bh, leftW, false);
            else renderSlots(ctx, tr, x, by, mainW, bh);
            libX1 = x + w - libW; libX2 = x + w;
            renderLibrary(ctx, tr, libX1, by, libW, bh, false);
        } else if (tab == 0) {
            int leftW = Math.max(150, (int) (w * 0.46));
            listX2 = x + leftW;
            renderWorld(ctx, tr, x, by, w, bh, leftW, libOpen);
            if (libOpen) { libX1 = x; libX2 = x + leftW; renderLibrary(ctx, tr, x, by, leftW, bh, true); }
        } else if (libOpen) {
            int libW = Math.max(160, (int) (w * 0.42));
            int mainW = w - libW - gap;
            renderSlots(ctx, tr, x, by, mainW, bh);
            libX1 = x + mainW + gap; libX2 = x + w;
            renderLibrary(ctx, tr, libX1, by, libW, bh, true);
        } else {
            renderSlots(ctx, tr, x, by, w, bh);
        }

        // применяем перетаскивание ползунка (после того как все ползунки построены)
        if (dragSlider != null) for (Slider s : sliders) if (s.id().equals(dragSlider)) applySlider(s, mx);

        if (edit != null) renderEditor(ctx, tr, x, y, w, h);

        // ---------- плавающая «фишка» перетаскиваемого звука ----------
        if (dragging()) {
            for (Drop d : drops) {
                boolean over = d.in(mx, my);
                int a = over ? 0xFF : 0x70;
                int col = (a << 24) | (Theme.ACCENT & 0xFFFFFF);
                ctx.fill(d.x(), d.y(), d.x() + d.w(), d.y() + 1, col);
                ctx.fill(d.x(), d.y() + d.h() - 1, d.x() + d.w(), d.y() + d.h(), col);
                ctx.fill(d.x(), d.y(), d.x() + 1, d.y() + d.h(), col);
                ctx.fill(d.x() + d.w() - 1, d.y(), d.x() + d.w(), d.y() + d.h(), col);
                if (over) ctx.fill(d.x() + 1, d.y() + 1, d.x() + d.w() - 1, d.y() + d.h() - 1, 0x304C8DFF);
            }
            String lab = SoundStudio.refLabel(dragRef);
            int cw = Math.min(180, tr.getWidth(lab) + 22);
            Compat.push(ctx);
            Compat.translate(ctx, 0f, 0f, 300f);
            Render2D.round(ctx, mx + 8, my + 6, cw, 16, 0xF0262E3E);
            ctx.drawText(tr, "♪ " + tr.trimToWidth(lab, cw - 20), mx + 14, my + 10, Theme.TEXT, false);
            Compat.pop(ctx);
        }
    }

    // ------------------------------------------------------------------ вкладка «Мир»

    private List<Row> buildRows() {
        List<Row> rows = new ArrayList<>();
        String q = listQuery.trim().toLowerCase(Locale.ROOT);
        if (cat == 7) {
            java.util.Set<String> seen = new java.util.LinkedHashSet<>();
            for (String id : SoundStudio.recent()) {
                if (!seen.add(id)) continue;
                if (!q.isEmpty() && !id.contains(q)) continue;
                String gk = SoundStudio.groupKey(id);
                rows.add(new Row(gk, id, id, SoundStudio.title(gk)));
            }
            return rows;
        }
        for (SoundStudio.Group g : SoundStudio.groups()) {
            if (cat != 0 && g.cat() != cat) continue;
            if (!q.isEmpty() && !g.title().toLowerCase(Locale.ROOT).contains(q) && !g.key().contains(q)) continue;
            rows.add(new Row(g.key(), g.key(), g.title(), g.key()));
        }
        return rows;
    }

    private static String tag(SoundStudio.Rule r) {
        if (r == null || !r.active()) return "";
        if (r.mute) return "выкл";
        StringBuilder b = new StringBuilder();
        if (!r.repl.isEmpty()) b.append("⇄ ");
        if (r.vol != 100) b.append(r.vol).append("% ");
        if (r.pitch != 100) b.append("♫");
        return b.toString().trim();
    }

    private void renderWorld(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, int leftW, boolean listCovered) {
        int gap = 6;
        int centerW = w - leftW - gap;

        // ---------- список звуков ----------
        if (!listCovered) {
            panel(ctx, tr, x, y, leftW, h, "Звуки игры" + (SoundStudio.activeCount() > 0 ? " · правил: " + SoundStudio.activeCount() : ""));
            int ix = x + 6, iw = leftW - 12;
            boolean f1 = focus == 1;
            Render2D.round(ctx, ix, y + 20, iw, 16, f1 ? 0xFF2C3446 : Theme.CARD_HI);
            String qs = listQuery.isEmpty() && !f1 ? "Поиск: корова, шаги…" : listQuery + (f1 && System.currentTimeMillis() / 500 % 2 == 0 ? "_" : "");
            ctx.drawText(tr, tr.trimToWidth(qs, iw - 8), ix + 4, y + 24, listQuery.isEmpty() && !f1 ? 0xFF6E6E78 : Theme.TEXT, false);
            hits.add(new Hit(ix, y + 20, iw, 16, 0, 100000, () -> focus = 1));
            int cx = ix, cy = y + 40;
            String[] cats = {"Все", "Существа", "Блоки", "Предметы", "Музыка", "Интерфейс", "Прочее", "Недавние"};
            for (int i = 0; i < cats.length; i++) {
                int tw = tr.getWidth(cats[i]) + 10;
                if (cx + tw > ix + iw) { cx = ix; cy += 15; }
                boolean sel = cat == i;
                boolean hov = mx >= cx && mx < cx + tw && my >= cy && my < cy + 13;
                Render2D.round(ctx, cx, cy, tw, 13, sel ? Theme.ACCENT : hov ? Theme.CARD_HI : MenuBackground.panel(Theme.CARD));
                ctx.drawText(tr, cats[i], cx + 5, cy + 3, sel ? Theme.TEXT : 0xFFB4B4BE, false);
                int idx = i;
                hits.add(new Hit(cx, cy, tw, 13, 0, 100000, () -> { cat = idx; listScroll.reset(); }));
                cx += tw + 3;
            }
            int ly = cy + 18, lh = y + h - 6 - ly;
            List<Row> rows = buildRows();
            int rh = 18;
            listMax = Math.max(0, rows.size() * rh - lh);
            int listOff = (int) listScroll.update(listMax);
            clip(ctx, ix, ly, ix + iw, ly + lh);
            int ry = ly - listOff;
            for (Row r : rows) {
                if (ry + rh >= ly && ry <= ly + lh) {
                    boolean sel = r.target().equals(target);
                    boolean hov = mx >= ix && mx < ix + iw && my >= ry && my < ry + rh && my >= ly && my < ly + lh;
                    if (sel || hov) Render2D.round(ctx, ix, ry, iw, rh - 1, sel ? 0xFF2C3446 : Theme.CARD_HI);
                    if (sel) ctx.fill(ix, ry + 3, ix + 2, ry + rh - 4, Theme.ACCENT);
                    SoundStudio.Rule rule = SoundStudio.rule(r.target());
                    String tg = tag(rule);
                    int tgw = tg.isEmpty() ? 0 : tr.getWidth(tg) + 6;
                    ctx.drawText(tr, tr.trimToWidth(r.title(), iw - 12 - tgw), ix + 6, ry + 5, sel ? Theme.TEXT : 0xFFD0D0DA, false);
                    if (!tg.isEmpty()) ctx.drawText(tr, tg, ix + iw - tr.getWidth(tg) - 4, ry + 5, rule.mute ? 0xFFFF6B6B : 0xFF7FD4FF, false);
                    hits.add(new Hit(ix, ry, iw, rh, ly, ly + lh, () -> { selKey = r.selKey(); target = r.target(); }));
                }
                ry += rh;
            }
            if (rows.isEmpty()) ctx.drawText(tr, tr.trimToWidth(cat == 7 ? "Сыграй любой звук — он появится здесь" : "Ничего не найдено", iw - 8), ix + 4, ly + 6, 0xFF6E6E78, false);
            ctx.disableScissor();
        }

        // ---------- студия ----------
        int sx = x + leftW + gap;
        panel(ctx, tr, sx, y, centerW, h, "Студия");
        int px = sx + 10, pw = centerW - 20, yy = y + 22;
        if (target.isEmpty()) {
            String[] t = {"Выбери звук слева — например", "«Корова».", "Здесь его можно выключить, сделать", "тише или громче, поменять тон",
                    "или заменить другим звуком:", "перетащи звук из библиотеки", "на слот «Замена»."};
            for (int i = 0; i < t.length; i++) ctx.drawText(tr, tr.trimToWidth(t[i], pw), px, yy + 4 + i * 11, i < 2 ? Theme.TEXT_DIM : 0xFF6E6E78, false);
            return;
        }
        clip(ctx, sx + 1, y + 1, sx + centerW - 1, y + h - 1);
        SoundStudio.Group grp = SoundStudio.group(selKey);
        ctx.drawText(tr, tr.trimToWidth(SoundStudio.title(selKey), pw), px, yy, Theme.TEXT, false);
        ctx.drawText(tr, tr.trimToWidth(target, pw), px, yy + 11, 0xFF6E6E78, false);
        yy += 25;

        // что настраиваем: вся группа или отдельный звук (листалка ◀ ▶)
        if (grp != null && grp.ids().size() > 1) {
            List<String> opts = new ArrayList<>();
            opts.add(grp.key());
            opts.addAll(grp.ids());
            int idx = Math.max(0, opts.indexOf(target));
            int n = opts.size();
            final int fi = idx;
            btn(ctx, tr, px, yy, 16, 15, "◀", false, () -> target = opts.get((fi - 1 + n) % n));
            btn(ctx, tr, px + pw - 16, yy, 16, 15, "▶", false, () -> target = opts.get((fi + 1) % n));
            Render2D.round(ctx, px + 19, yy, pw - 38, 15, Theme.CARD_HI);
            String lab = idx == 0 ? "вся группа" : opts.get(idx).substring(Math.min(opts.get(idx).length(), grp.key().length() + 1));
            SoundStudio.Rule rr = SoundStudio.rule(target);
            String full = lab + "  " + idx + "/" + (n - 1);
            ctx.drawText(tr, tr.trimToWidth(full, pw - 44), px + 19 + (pw - 38 - Math.min(tr.getWidth(full), pw - 44)) / 2, yy + 4,
                    rr != null && rr.active() ? 0xFF7FD4FF : Theme.TEXT, false);
            yy += 20;
        }

        final String key = target;
        SoundStudio.Rule r = SoundStudio.rule(key);
        boolean mute = r != null && r.mute;
        int vol = r == null ? 100 : r.vol;
        int pitch = r == null ? 100 : r.pitch;
        String repl = r == null ? "" : r.repl;

        toggle(ctx, tr, px, yy, "Выключить этот звук", mute, () -> { SoundStudio.Rule e = SoundStudio.edit(key); e.mute = !e.mute; SoundStudio.changed(key); });
        yy += 17;
        slider(ctx, tr, "vol", px, yy, pw, "Громкость", 0, 300, 5, vol, vol + "%", v -> {
            SoundStudio.Rule e = SoundStudio.edit(key); e.vol = (int) v; SoundStudio.changed(key); });
        yy += 25;
        slider(ctx, tr, "pitch", px, yy, pw, "Высота тона", 50, 200, 5, pitch, pitch + "%", v -> {
            SoundStudio.Rule e = SoundStudio.edit(key); e.pitch = (int) v; SoundStudio.changed(key); });
        yy += 26;

        ctx.drawText(tr, "Замена звука", px, yy, Theme.TEXT_DIM, false);
        yy += 10;
        int dh = 30;
        boolean over = dragging() && mx >= px && mx < px + pw && my >= yy && my < yy + dh;
        Render2D.round(ctx, px, yy, pw, dh, over ? 0xFF2C3446 : Theme.CARD_HI);
        if (repl.isEmpty()) {
            String hint = dragging() ? "Отпусти здесь" : "Перетащи звук из библиотеки";
            hint = tr.trimToWidth(hint, pw - 8);
            ctx.drawText(tr, hint, px + pw / 2 - tr.getWidth(hint) / 2, yy + 11, 0xFF6E6E78, false);
        } else {
            ctx.drawText(tr, "♪ " + tr.trimToWidth(SoundStudio.refLabel(repl), pw - 44), px + 8, yy + 11, Theme.TEXT, false);
            boolean hv = mx >= px + pw - 18 && mx < px + pw - 4 && my >= yy + 7 && my < yy + 23;
            ctx.drawText(tr, "×", px + pw - 14, yy + 11, hv ? 0xFFFF6B6B : Theme.TEXT_DIM, false);
            hits.add(new Hit(px + pw - 18, yy + 7, 14, 16, 0, 100000, () -> { SoundStudio.edit(key).repl = ""; SoundStudio.changed(key); }));
        }
        drops.add(new Drop(px, yy, pw, dh, ref -> { SoundStudio.edit(key).repl = ref; SoundStudio.changed(key); }));
        yy += dh + 8;

        int bw = (pw - 6) / 2;
        btn(ctx, tr, px, yy, bw, 18, "▶ Слушать", false, () -> preview(key, grp));
        btn(ctx, tr, px + bw + 6, yy, bw, 18, "Сбросить", false, () -> SoundStudio.reset(key));
        yy += 22;
        String eff = !SoundStudio.enabled() ? "Студия выключена — правила не действуют"
                : mute ? "Этот звук полностью выключен"
                : (r == null || !r.active()) ? "Звук без изменений" : "Правило действует";
        ctx.drawText(tr, tr.trimToWidth(eff, pw), px, yy, 0xFF6E6E78, false);
        ctx.disableScissor();
    }

    private void preview(String key, SoundStudio.Group grp) {
        String id = key;
        if (grp != null && key.equals(grp.key()) && !grp.ids().isEmpty()) id = grp.ids().get(0);
        net.minecraft.util.Identifier ident = net.minecraft.util.Identifier.tryParse("minecraft:" + id);
        if (ident == null) return;
        try {
            net.minecraft.client.MinecraftClient.getInstance().getSoundManager().play(
                    Compat.uiSound(net.minecraft.sound.SoundEvent.of(ident), 1f, 1f));
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ вкладки «Клавиши», «Действия», «Меню»

    private record SlotRow(String title, ModeSetting choice, NumberSetting vol, float pitch) {}

    private void renderSlots(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h) {
        Module mod;
        String title;
        String note;
        List<SlotRow> rows = new ArrayList<>();
        NumberSetting mainVol = null;
        List<Runnable> extra = new ArrayList<>();
        final DrawContext fctx = ctx;

        if (tab == 1) {
            KeySoundsModule m = KeySoundsModule.INSTANCE;
            if (m == null) return;
            mod = m; title = "Звуки клавиш"; note = "Перетащи звук из библиотеки на нужную клавишу";
            mainVol = m.volumeSetting();
            for (var e : m.slotMap().entrySet()) rows.add(new SlotRow(e.getKey(), e.getValue(), null, 1f));
        } else if (tab == 2) {
            ActionSoundsModule m = ActionSoundsModule.INSTANCE;
            if (m == null) return;
            mod = m; title = "Звуки действий"; note = "Перетащи звук на действие игрока";
            mainVol = m.masterSetting();
            for (ActionSoundsModule.Act a : ActionSoundsModule.Act.values()) rows.add(new SlotRow(a.title, m.choiceOf(a), m.volOf(a), a.pitch));
        } else {
            MenuSoundsModule m = MenuSoundsModule.INSTANCE;
            if (m == null) return;
            mod = m; title = "Звуки меню"; note = "Перетащи звук на действие в меню";
            mainVol = m.volumeSetting();
            for (MenuSounds.Action a : MenuSounds.Action.values()) rows.add(new SlotRow(a.title, m.choiceOf(a), m.volOf(a), a.pitch));
        }

        panel(ctx, tr, x, y, w, h, title);
        int px = x + 10, pw = w - 20, yy = y + 22;
        toggle(ctx, tr, px, yy, mod.isEnabled() ? "Включено" : "Выключено", mod.isEnabled(), mod::toggle);
        int nx = px + 30 + tr.getWidth("Выключено") + 8;
        if (pw - (nx - px) > 60) ctx.drawText(tr, tr.trimToWidth(note, pw - (nx - px)), nx, yy + 1, 0xFF6E6E78, false);
        yy += 16;
        final NumberSetting mv = mainVol;
        slider(ctx, tr, "main", px, yy, Math.min(pw, 260), tab == 2 ? "Общая громкость" : "Громкость", mv.min, mv.max, mv.step, mv.get(), (int) mv.get() + "%", mv::set);
        yy += 24;
        if (tab == 1) {
            KeySoundsModule m = KeySoundsModule.INSTANCE;
            toggle(ctx, tr, px, yy, "Случайный тон", m.randomSetting().get(), () -> m.randomSetting().set(!m.randomSetting().get()));
            toggle(ctx, tr, px + pw / 2, yy, "Повтор при удержании", m.repeatSetting().get(), () -> m.repeatSetting().set(!m.repeatSetting().get()));
            yy += 15;
            btn(ctx, tr, px, yy, pw, 14, "Когда играть: " + m.whereSetting().get(), false, () -> m.whereSetting().cycle());
            yy += 18;
        }
        yy += 4;

        int rh = 30, areaY = yy, areaH = y + h - 6 - areaY;
        slotMax = Math.max(0, rows.size() * rh - areaH);
        int slotOff = (int) slotScroll.update(slotMax);
        clip(ctx, x + 4, areaY, x + w - 4, areaY + areaH);
        int ry = areaY - slotOff;
        for (SlotRow r : rows) {
            if (ry + rh >= areaY && ry <= areaY + areaH) {
                boolean over = dragging() && mx >= px && mx < px + pw && my >= ry && my < ry + rh - 2 && my >= areaY && my < areaY + areaH;
                Render2D.round(ctx, px, ry, pw, rh - 3, over ? 0xFF2C3446 : Theme.CARD_HI);
                ctx.drawText(tr, tr.trimToWidth(r.title(), (int) (pw * 0.30)), px + 8, ry + 10, Theme.TEXT, false);
                String cur = r.choice().get();
                boolean off = cur.equals(MenuSounds.OFF);
                int dx = px + (int) (pw * 0.32);
                int dw = (int) (pw * (r.vol() != null ? 0.32 : 0.46));
                Render2D.round(ctx, dx, ry + 4, dw, rh - 11, 0x40000000);
                String lab = off ? (dragging() ? "Отпусти здесь" : "— выкл —") : "♪ " + MenuSounds.label(cur);
                ctx.drawText(tr, tr.trimToWidth(lab, dw - 8), dx + 5, ry + 10, off ? 0xFF6E6E78 : 0xFF9FD8FF, false);
                int bx = px + pw - 38;
                hits.add(new Hit(bx, ry + 4, 16, rh - 11, areaY, areaY + areaH, () -> MenuSounds.play(r.choice().get(), r.pitch(), 0.8f)));
                ctx.drawText(tr, "▶", bx + 4, ry + 10, mx >= bx && mx < bx + 16 && my >= ry + 4 && my < ry + rh - 7 ? Theme.TEXT : Theme.TEXT_DIM, false);
                int cx2 = px + pw - 20;
                hits.add(new Hit(cx2, ry + 4, 16, rh - 11, areaY, areaY + areaH, () -> r.choice().set(MenuSounds.OFF)));
                ctx.drawText(tr, "×", cx2 + 5, ry + 10, mx >= cx2 && mx < cx2 + 16 && my >= ry + 4 && my < ry + rh - 7 ? 0xFFFF6B6B : Theme.TEXT_DIM, false);
                if (r.vol() != null) {
                    NumberSetting nv = r.vol();
                    int sx = dx + dw + 10, sw = bx - sx - 8;
                    if (sw > 30) {
                        if (my >= areaY - 12 && my < areaY + areaH) {
                            slider(ctx, tr, "slot" + r.title(), sx, ry + 3, sw, "", nv.min, nv.max, nv.step, nv.get(), (int) nv.get() + "%", nv::set);
                        }
                    }
                }
                drops.add(new Drop(px, ry, pw, rh - 3, ref -> {
                    String choice = MenuSounds.choiceFromRef(ref);
                    if (choice.equals(MenuSounds.OFF)) return;
                    String[] all = MenuSounds.choices();
                    for (ModeSetting ms : allChoiceSettings()) ms.setModes(all);
                    r.choice().set(choice);
                    MenuSounds.play(choice, r.pitch(), 0.7f);
                }));
            }
            ry += rh;
        }
        ctx.disableScissor();
    }

    private List<ModeSetting> allChoiceSettings() {
        List<ModeSetting> l = new ArrayList<>();
        if (KeySoundsModule.INSTANCE != null) l.addAll(KeySoundsModule.INSTANCE.slotMap().values());
        if (ActionSoundsModule.INSTANCE != null) for (ActionSoundsModule.Act a : ActionSoundsModule.Act.values()) l.add(ActionSoundsModule.INSTANCE.choiceOf(a));
        if (MenuSoundsModule.INSTANCE != null) for (MenuSounds.Action a : MenuSounds.Action.values()) l.add(MenuSoundsModule.INSTANCE.choiceOf(a));
        return l;
    }

    // ------------------------------------------------------------------ библиотека

    private void renderLibrary(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, boolean drawer) {
        panel(ctx, tr, x, y, w, h, "Библиотека звуков");
        if (drawer) btn(ctx, tr, x + w - 22, y + 3, 18, 14, "×", false, () -> libOpen = false);
        int ix = x + 6, iw = w - 12;
        String[] tabs = {"Свои", "Пресеты", "Все игры"};
        int tx = ix;
        for (int i = 0; i < tabs.length; i++) {
            int tw = tr.getWidth(tabs[i]) + 12;
            boolean sel = libTab == i, hov = mx >= tx && mx < tx + tw && my >= y + 20 && my < y + 34;
            Render2D.round(ctx, tx, y + 20, tw, 14, sel ? Theme.ACCENT : hov ? Theme.CARD_HI : MenuBackground.panel(Theme.CARD_HI));
            ctx.drawText(tr, tabs[i], tx + 6, y + 24, sel ? Theme.TEXT : 0xFFB4B4BE, false);
            int idx = i;
            hits.add(new Hit(tx, y + 20, tw, 14, 0, 100000, () -> { libTab = idx; libScroll.reset(); }));
            tx += tw + 3;
        }
        boolean f2 = focus == 2;
        Render2D.round(ctx, ix, y + 38, iw, 16, f2 ? 0xFF2C3446 : Theme.CARD_HI);
        String qs = libQuery.isEmpty() && !f2 ? "Поиск звука…" : libQuery + (f2 && System.currentTimeMillis() / 500 % 2 == 0 ? "_" : "");
        ctx.drawText(tr, tr.trimToWidth(qs, iw - 8), ix + 4, y + 42, libQuery.isEmpty() && !f2 ? 0xFF6E6E78 : Theme.TEXT, false);
        hits.add(new Hit(ix, y + 38, iw, 16, 0, 100000, () -> focus = 2));

        List<SoundStudio.Lib> all = libTab == 0 ? SoundStudio.libOwn() : libTab == 1 ? SoundStudio.libPresets() : SoundStudio.libGame();
        String q = libQuery.trim().toLowerCase(Locale.ROOT);
        List<SoundStudio.Lib> items = new ArrayList<>();
        for (SoundStudio.Lib l : all) {
            if (!q.isEmpty() && !l.label().toLowerCase(Locale.ROOT).contains(q)) continue;
            items.add(l);
            if (items.size() >= 600) break;
        }
        int ly = y + 58, footer = libTab == 0 ? 34 : 14;
        int lh = y + h - footer - ly;
        int rh = 17;
        libMax = Math.max(0, items.size() * rh - lh);
        int libOff = (int) libScroll.update(libMax);
        clip(ctx, ix, ly, ix + iw, ly + lh);
        int ry = ly - libOff;
        for (SoundStudio.Lib l : items) {
            if (ry + rh >= ly && ry <= ly + lh) {
                boolean hov = mx >= ix && mx < ix + iw && my >= ry && my < ry + rh && my >= ly && my < ly + lh;
                boolean grabbed = dragRef != null && dragRef.equals(l.ref());
                if (hov || grabbed) Render2D.round(ctx, ix, ry, iw, rh - 1, grabbed ? 0xFF2C3446 : Theme.CARD_HI);
                ctx.drawText(tr, "▶", ix + 4, ry + 5, hov ? Theme.ACCENT : Theme.TEXT_DIM, false);
                final String ref = l.ref();
                boolean cut = ref.startsWith("file:") || ref.startsWith("res:");
                ctx.drawText(tr, tr.trimToWidth(l.label(), iw - 24 - (cut ? 14 : 0)), ix + 16, ry + 5, hov ? Theme.TEXT : 0xFFD0D0DA, false);
                hits.add(new Hit(ix, ry, iw, rh, ly, ly + lh, () -> { pressRef = ref; pressX = mx; pressY = my; }));
                if (cut) {
                    int sx = ix + iw - 14;
                    boolean hv = mx >= sx && mx < sx + 12 && my >= ry && my < ry + rh && my >= ly && my < ly + lh;
                    ctx.drawText(tr, "✂", sx + 2, ry + 5, hv ? Theme.ACCENT : Theme.TEXT_DIM, false);
                    hits.add(new Hit(sx, ry, 12, rh, ly, ly + lh, () -> openEditor(ref)));
                }
            }
            ry += rh;
        }
        if (items.isEmpty()) {
            String t = libTab == 0 ? "Пусто. Брось .wav на окно." : "Ничего не найдено";
            ctx.drawText(tr, t, ix + 4, ly + 6, 0xFF6E6E78, false);
        }
        ctx.disableScissor();

        if (libTab == 0) {
            ctx.drawText(tr, "Брось .wav на окно, чтобы добавить", ix, y + h - 31, 0xFF6E6E78, false);
            btn(ctx, tr, ix, y + h - 20, iw, 14, "Открыть папку со звуками", false, () -> {
                try { Util.getOperatingSystem().open(MenuSounds.dir().toURI()); } catch (Throwable ignored) {}
            });
        } else {
            ctx.drawText(tr, "Клик — слушать, тяни на слот", ix, y + h - 12, 0xFF6E6E78, false);
        }
    }

    // ------------------------------------------------------------------ редактор обрезки

    private void openEditor(String ref) {
        WaveEdit e = WaveEdit.load(ref);
        if (e == null) { Toasts.push("Не удалось открыть звук (обрезка работает для .wav)"); return; }
        edit = e;
        dragHandle = 0;
        playUntil = 0;
    }

    private void renderEditor(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h) {
        WaveEdit e = edit;
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 200f);
        // поглощаем клики по всему, что под редактором
        hits.add(new Hit(x, y, w, h, 0, 100000, () -> {}));

        int px = x + 4, py = y + 4, pw = w - 8, ph = Math.min(h - 8, 206);
        Render2D.round(ctx, px - 1, py - 1, pw + 2, ph + 2, 0xFF000000);
        Render2D.round(ctx, px, py, pw, ph, 0xFF181820);
        ctx.drawText(tr, "Обрезка звука", px + 10, py + 8, Theme.TEXT, false);
        String nm = tr.trimToWidth(e.name, pw - 140);
        ctx.drawText(tr, nm, px + 10 + tr.getWidth("Обрезка звука  "), py + 8, 0xFF9FD8FF, false);
        btn(ctx, tr, px + pw - 24, py + 5, 18, 14, "×", false, () -> edit = null);

        // ---------- звукграф ----------
        int wx = px + 12, wy = py + 30, ww = pw - 24, wh = 72;
        Render2D.round(ctx, wx, wy, ww, wh, 0xFF0F0F14);
        if (dragHandle != 0) {
            double f = Math.max(0, Math.min(1, (mx - wx) / (double) ww));
            if (dragHandle == 1) e.start = Math.min(f, e.end - 0.005);
            else e.end = Math.max(f, e.start + 0.005);
        }
        int sxp = wx + (int) Math.round(e.start * ww), exp = wx + (int) Math.round(e.end * ww);
        int mid = wy + wh / 2;
        for (int i = 0; i < ww; i++) {
            float p = e.peaks[Math.min(e.peaks.length - 1, i * e.peaks.length / Math.max(1, ww))];
            int half = Math.max(1, (int) (p * (wh / 2 - 2)));
            int cx = wx + i;
            boolean in = cx >= sxp && cx <= exp;
            ctx.fill(cx, mid - half, cx + 1, mid + half, in ? 0xFF4C8DFF : 0xFF3A3A44);
        }
        ctx.fill(wx, mid, wx + ww, mid + 1, 0x40FFFFFF);
        // вырезанные края затемнены
        ctx.fill(wx, wy, sxp, wy + wh, 0x90000000);
        ctx.fill(exp, wy, wx + ww, wy + wh, 0x90000000);
        // ползунки
        for (int hdl = 1; hdl <= 2; hdl++) {
            int hx = hdl == 1 ? sxp : exp;
            boolean act = dragHandle == hdl || (dragHandle == 0 && Math.abs(mx - hx) <= 5 && my >= wy - 8 && my < wy + wh + 8);
            int col = act ? 0xFFFFFFFF : 0xFFCFE0FF;
            ctx.fill(hx - 1, wy, hx + 1, wy + wh, col);
            Render2D.round(ctx, hx - 4, wy - 6, 8, 12, act ? Theme.ACCENT : 0xFF6FA0FF);
            Render2D.round(ctx, hx - 4, wy + wh - 6, 8, 12, act ? Theme.ACCENT : 0xFF6FA0FF);
        }
        // бегунок воспроизведения
        long now = System.currentTimeMillis();
        if (now < playUntil && playUntil > playStart) {
            double t = (now - playStart) / (double) (playUntil - playStart);
            int bx = sxp + (int) Math.round((exp - sxp) * Math.max(0, Math.min(1, t)));
            ctx.fill(bx, wy, bx + 1, wy + wh, 0xFFFFD84C);
        }
        final int fwx = wx, fww = ww;
        hits.add(new Hit(wx - 8, wy - 8, ww + 16, wh + 16, 0, 100000, () -> {
            double f = Math.max(0, Math.min(1, (mx - fwx) / (double) fww));
            dragHandle = Math.abs(f - e.start) <= Math.abs(f - e.end) ? 1 : 2;
            if (dragHandle == 1) e.start = Math.min(f, e.end - 0.005); else e.end = Math.max(f, e.start + 0.005);
        }));

        // ---------- время ----------
        double t0 = e.start * e.seconds(), t1 = e.end * e.seconds();
        int ty = wy + wh + 6;
        ctx.drawText(tr, String.format(Locale.ROOT, "Начало: %.2f с", t0), wx, ty, Theme.TEXT_DIM, false);
        String mid2 = String.format(Locale.ROOT, "Вырезка: %.2f с из %.2f", e.cutSeconds(), e.seconds());
        ctx.drawText(tr, mid2, wx + (ww - tr.getWidth(mid2)) / 2, ty, Theme.TEXT, false);
        String endS = String.format(Locale.ROOT, "Конец: %.2f с", t1);
        ctx.drawText(tr, endS, wx + ww - tr.getWidth(endS), ty, Theme.TEXT_DIM, false);
        ty += 15;

        // ---------- кнопки ----------
        int gap = 6, bw = (ww - gap * 2) / 3;
        btn(ctx, tr, wx, ty, bw, 18, "▶ Вырезку", false, () -> {
            e.play(false, 0.9f);
            playStart = System.currentTimeMillis();
            playUntil = playStart + (long) (e.cutSeconds() * 1000);
        });
        btn(ctx, tr, wx + bw + gap, ty, bw, 18, "▶ Целиком", false, () -> {
            e.play(true, 0.9f);
            playStart = System.currentTimeMillis();
            playUntil = 0;
        });
        btn(ctx, tr, wx + (bw + gap) * 2, ty, bw, 18, "Сбросить края", false, () -> { e.start = 0; e.end = 1; });
        ty += 24;
        toggle(ctx, tr, wx, ty, "Убрать щелчки на краях", e.declick, () -> e.declick = !e.declick);
        ty += 17;
        boolean canOver = e.file != null;
        int bw2 = canOver ? (ww - gap) / 2 : ww;
        btn(ctx, tr, wx, ty, bw2, 18, "Сохранить как новый", true, () -> {
            String n = e.saveNew();
            if (n == null) Toasts.push("Не удалось сохранить");
            else { Toasts.push("Сохранено: " + n); libTab = 0; libScroll.reset(); }
        });
        if (canOver) {
            btn(ctx, tr, wx + bw2 + gap, ty, bw2, 18, "Перезаписать файл", false, () -> {
                if (e.overwrite()) { Toasts.push("Файл обрезан: " + e.name); edit = null; }
                else Toasts.push("Не удалось перезаписать");
            });
        }
        Compat.pop(ctx);
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(PageContext c, double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        int prevFocus = focus;
        focus = 0;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mouseX, mouseY)) {
                if (prevFocus != 0 && focus == 0 && false) focus = prevFocus;
                h.run().run();
                return true;
            }
        }
        for (Slider s : sliders) {
            if (mouseX >= s.x() - 3 && mouseX < s.x() + s.w() + 3 && mouseY >= s.y() && mouseY < s.y() + 14) {
                dragSlider = s.id();
                applySlider(s, mouseX);
                return true;
            }
        }
        return false;
    }

    @Override
    public void mouseReleased() {
        dragSlider = null;
        dragHandle = 0;
        if (dragRef != null) {
            for (Drop d : drops) {
                if (d.in(mx, my)) { d.accept().accept(dragRef); break; }
            }
        } else if (pressRef != null) {
            SoundStudio.playRef(pressRef, 0.9f, 1f); // обычный клик — прослушать
        }
        pressRef = null;
        dragRef = null;
    }

    @Override
    public boolean scrolled(double amount) {
        if (edit != null) return true;
        double d = amount * 34;
        if (libX2 > libX1 && mx >= libX1 && mx < libX2) libScroll.scrollBy(-d);
        else if (tab == 0) { if (mx < listX2) listScroll.scrollBy(-d); }
        else slotScroll.scrollBy(-d);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (edit != null) {
            if (key == 256) edit = null;
            return true;
        }
        if (focus == 0) return false;
        if (key == 259) { // backspace
            if (focus == 1 && !listQuery.isEmpty()) { listQuery = listQuery.substring(0, listQuery.length() - 1); listScroll.reset(); }
            else if (focus == 2 && !libQuery.isEmpty()) { libQuery = libQuery.substring(0, libQuery.length() - 1); libScroll.reset(); }
            return true;
        }
        if (key == 256 || key == 257) { focus = 0; return true; } // esc / enter
        return true;
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (focus == 0 || chr < 32) return false;
        if (focus == 1 && listQuery.length() < 30) { listQuery += chr; listScroll.reset(); }
        else if (focus == 2 && libQuery.length() < 30) { libQuery += chr; libScroll.reset(); }
        return true;
    }

    @Override
    public void filesDropped(java.util.List<java.nio.file.Path> paths) {
        // .wav копирует сам экран меню; здесь только подсказка про другие форматы
        for (java.nio.file.Path p : paths) {
            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
            if (n.endsWith(".mp3") || n.endsWith(".ogg")) {
                Toasts.push("Поддерживается только .wav — сконвертируй файл");
                return;
            }
        }
        libTab = 0;
        libScroll.reset();
    }

    @Override
    public void blur() { focus = 0; dragSlider = null; pressRef = null; dragRef = null; edit = null; dragHandle = 0; }
}
