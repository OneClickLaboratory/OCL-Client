package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.util.Compat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.module.render.GlowItemsModule;
import dev.ocl.client.util.LightConfig;
import dev.ocl.client.util.LightConfig.Global;
import dev.ocl.client.util.LightConfig.Src;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

/**
 * Game engine → Light. Вкладки: «Источники» (библиотека предметов-источников слева, настройки выбранного справа)
 * и «Общие» (главный переключатель, яркость, потолок света, частота обновления, пресеты, профили).
 * Всё, что тут выставлено, применяет GlowItemsModule через LightConfig.
 */
public final class LightPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, int cy1, int cy2, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h && my >= cy1 && my < cy2; }
    }

    private record Slider(String id, int x, int y, int w, double min, double max, double step, DoubleConsumer set, int cy1, int cy2) {}

    private static final int[] SWATCHES = {0xFFFFE5A0, 0xFFFFFFFF, 0xFFFF7A3D, 0xFF6FD0FF, 0xFFB388FF, 0xFF6FF0A8};
    private static final String[] FILTERS = {"Все", "Включены", "Огонь", "Блоки", "Другое"};

    private final List<Hit> hits = new ArrayList<>();
    private final List<Slider> sliders = new ArrayList<>();

    private int tab;                 // 0 источники, 1 общие, 2 эффекты
    private final SmoothScroll rscroll = new SmoothScroll();
    private double rmax;             // предел прокрутки правой панели / вкладок «Общие» и «Эффекты»
    private int clipY1 = 0, clipY2 = 100000, panelX1, panelX2;
    private boolean autoPicked, reveal;
    private int filter;
    private String query = "";
    private boolean focus;
    private final SmoothScroll scroll = new SmoothScroll();
    private double scrollMax;
    private Item selected;
    private Item copyFrom;           // режим «копировать настройки»: следующий клик по строке применит их
    private String dragSlider;
    private int mx, my;
    private int listX1, listX2, listY1, listY2;

    // ------------------------------------------------------------------ рисовалки

    private void btn(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String label, boolean on, Runnable run) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(on ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD));
        String t = tr.trimToWidth(label, w - 6);
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2, on || hov ? Theme.TEXT : 0xFFB4B4BE, false);
        hits.add(new Hit(x, y, w, h, clipY1, clipY2, run));
    }

    private void toggle(DrawContext ctx, TextRenderer tr, int x, int y, int w, String label, boolean on, Runnable run) {
        ctx.drawText(tr, label, x, y + 1, Theme.TEXT, false);
        int tx = x + w - 20;
        Render2D.round(ctx, tx, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? tx + 10 : tx + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
        hits.add(new Hit(x, y - 2, w, 13, clipY1, clipY2, run));
    }

    private void slider(DrawContext ctx, TextRenderer tr, String id, int x, int y, int w, String label, double min, double max,
                        double step, double cur, String shown, DoubleConsumer set) {
        ctx.drawText(tr, label, x, y, Theme.TEXT_DIM, false);
        ctx.drawText(tr, shown, x + w - tr.getWidth(shown), y, Theme.TEXT, false);
        int by = y + 11;
        Render2D.round(ctx, x, by, w, 6, Theme.OFF);
        double f = Math.max(0, Math.min(1, (cur - min) / (max - min)));
        int fw = (int) (w * f);
        if (fw > 0) Render2D.round(ctx, x, by, fw, 6, Theme.ACCENT);
        ctx.fill(x + Math.max(0, fw - 2), by - 2, x + Math.max(0, fw - 2) + 4, by + 8, Theme.TEXT);
        sliders.add(new Slider(id, x, by - 4, w, min, max, step, set, clipY1, clipY2));
    }

    private void applySlider(Slider s, double mouseX) {
        double f = Math.max(0, Math.min(1, (mouseX - s.x()) / s.w()));
        double v = s.min() + f * (s.max() - s.min());
        v = Math.round(v / s.step()) * s.step();
        s.set().accept(Math.max(s.min(), Math.min(s.max(), v)));
    }

    private void section(DrawContext ctx, TextRenderer tr, int x, int y, String title) {
        ctx.drawText(tr, title.toUpperCase(Locale.ROOT), x, y, Theme.TEXT_DIM, false);
    }

    // ------------------------------------------------------------------ отрисовка

    private void beginScroll(DrawContext ctx, int x1, int y1, int x2, int y2) {
        clipY1 = y1; clipY2 = y2;
        ctx.enableScissor(x1, y1, x2, y2);
    }

    private void endScroll(DrawContext ctx) {
        ctx.disableScissor();
        clipY1 = 0; clipY2 = 100000;
    }

    private void finishScroll(int contentEnd, int viewTop, int viewH) {
        double total = contentEnd + rscroll.value() - viewTop;
        rmax = Math.max(0, total - viewH + 12);
        rscroll.update(rmax);
    }

    private void note(DrawContext ctx, TextRenderer tr, int x, int y, int w, String text) {
        for (net.minecraft.text.OrderedText line : tr.wrapLines(net.minecraft.text.Text.literal(text), w)) {
            ctx.drawText(tr, line, x, y, Theme.TEXT_DIM, false);
            y += 10;
        }
    }

    private int noteHeight(TextRenderer tr, int w, String text) {
        return tr.wrapLines(net.minecraft.text.Text.literal(text), w).size() * 10;
    }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(PageContext c, int mouseX, int mouseY) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        mx = mouseX; my = mouseY;
        hits.clear(); sliders.clear();
        clipY1 = 0; clipY2 = 100000;

        int x = c.x(), y = c.y(), w = c.w(), h = c.h();
        Global g = LightConfig.global();

        // Auto Detection: при открытии выбираем предмет, который сейчас в руке
        if (!autoPicked) {
            autoPicked = true;
            if (g.autoDetect) {
                net.minecraft.client.network.ClientPlayerEntity p = net.minecraft.client.MinecraftClient.getInstance().player;
                if (p != null) {
                    Item held = p.getMainHandStack().getItem();
                    if (GlowItemsModule.luminance(held) > 0) { selected = held; reveal = true; }
                }
            }
        }

        String[] tabs = {"Источники", "Общие настройки", "Эффекты"};
        int tx = x;
        for (int i = 0; i < tabs.length; i++) {
            int tw = tr.getWidth(tabs[i]) + 16;
            final int idx = i;
            btn(ctx, tr, tx, y, tw, 15, tabs[i], tab == i, () -> { tab = idx; focus = false; rscroll.reset(); });
            tx += tw + 4;
        }
        toggle(ctx, tr, x + w - 130, y + 3, 130, "Dynamic Lighting", g.master, () -> { g.master = !g.master; LightConfig.save(); });

        int cy = y + 21, ch = h - 21;
        if (tab == 0) renderSources(ctx, tr, x, cy, w, ch);
        else if (tab == 1) renderGlobal(ctx, tr, x, cy, w, ch);
        else renderEffects(ctx, tr, x, cy, w, ch);

        if (dragSlider != null) for (Slider s : sliders) if (s.id().equals(dragSlider)) applySlider(s, mx);
    }

    private boolean matches(Item it) {
        String q = query.toLowerCase(Locale.ROOT);
        if (!q.isEmpty() && !it.getName().getString().toLowerCase(Locale.ROOT).contains(q) && !LightConfig.id(it).contains(q)) return false;
        return switch (filter) {
            case 1 -> LightConfig.enabled(it);
            case 2 -> LightConfig.category(it) == 1;
            case 3 -> LightConfig.category(it) == 2;
            case 4 -> LightConfig.category(it) == 3;
            default -> true;
        };
    }

    private void renderSources(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h) {
        int lw = Math.max(150, Math.min(220, w * 45 / 100));
        int rx = x + lw + 6, rw = w - lw - 6;

        // ---------- левая панель: библиотека ----------
        Render2D.round(ctx, x, y, lw, h, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, "Библиотека источников", x + 8, y + 7, Theme.TEXT_DIM, false);

        int sy = y + 20;
        Render2D.round(ctx, x + 6, sy, lw - 12, 14, focus ? Theme.CARD_HI : Theme.OFF);
        String shownQ = query.isEmpty() && !focus ? "Поиск предмета…" : query + (focus && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
        ctx.drawText(tr, tr.trimToWidth(shownQ, lw - 20), x + 10, sy + 3, query.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);
        hits.add(new Hit(x + 6, sy, lw - 12, 14, 0, 100000, () -> focus = true));

        int fx = x + 6, fy = sy + 18;
        for (int i = 0; i < FILTERS.length; i++) {
            int fw = tr.getWidth(FILTERS[i]) + 10;
            if (fx + fw > x + lw - 4) break;
            final int idx = i;
            btn(ctx, tr, fx, fy, fw, 13, FILTERS[i], filter == i, () -> { filter = idx; scroll.reset(); });
            fx += fw + 3;
        }

        listX1 = x + 4; listX2 = x + lw - 4; listY1 = fy + 18; listY2 = y + h - 4;
        List<Item> shown = new ArrayList<>();
        for (Item it : LightConfig.sources()) if (matches(it)) shown.add(it);
        int rowH = 20;
        scrollMax = Math.max(0, shown.size() * rowH - (listY2 - listY1));
        if (reveal) {
            int idx = shown.indexOf(selected);
            if (idx >= 0) scroll.set(Math.max(0, idx * rowH - (listY2 - listY1) / 2.0));
            reveal = false;
        }
        int offset = (int) scroll.update(scrollMax);
        if (selected == null && !shown.isEmpty()) selected = shown.get(0);

        ctx.enableScissor(listX1, listY1, listX2, listY2);
        int ry = listY1 - offset;
        for (Item it : shown) {
            if (ry + rowH >= listY1 && ry <= listY2) {
                boolean sel = it == selected;
                boolean hov = mx >= listX1 && mx < listX2 && my >= ry && my < ry + rowH && my >= listY1 && my < listY2;
                boolean on = LightConfig.enabled(it);
                Render2D.round(ctx, listX1, ry, listX2 - listX1, rowH - 2, sel ? 0xFF2A3550 : hov ? Theme.CARD_HI : Theme.CARD);
                if (sel) ctx.fill(listX1, ry + 2, listX1 + 2, ry + rowH - 4, Theme.ACCENT);
                ctx.drawItem(new ItemStack(it), listX1 + 4, ry + 1);
                String name = tr.trimToWidth(it.getName().getString(), listX2 - listX1 - 66);
                ctx.drawText(tr, name, listX1 + 24, ry + 5, on ? Theme.TEXT : Theme.TEXT_DIM, false);
                String lvl = GlowItemsModule.luminance(it) + " lvl";
                ctx.drawText(tr, lvl, listX2 - 36 - tr.getWidth(lvl), ry + 5, Theme.TEXT_DIM, false);
                int px = listX2 - 28;
                Render2D.round(ctx, px, ry + 4, 18, 9, on ? Theme.ACCENT : Theme.OFF);
                int kx = on ? px + 10 : px + 1;
                ctx.fill(kx, ry + 5, kx + 7, ry + 12, Theme.TEXT);
                final Item fit = it;
                hits.add(new Hit(px - 2, ry + 2, 24, 14, listY1, listY2, () -> {
                    LightConfig.get(fit).enabled = !LightConfig.enabled(fit);
                    LightConfig.save();
                }));
                hits.add(new Hit(listX1, ry, listX2 - listX1 - 32, rowH - 2, listY1, listY2, () -> {
                    if (copyFrom != null && copyFrom != fit) {
                        LightConfig.copy(copyFrom, fit);
                        Toasts.push("Настройки скопированы: " + fit.getName().getString());
                        copyFrom = null;
                    }
                    if (selected != fit) rscroll.reset();
                    selected = fit;
                }));
            }
            ry += rowH;
        }
        ctx.disableScissor();
        if (shown.isEmpty()) ctx.drawText(tr, "Ничего не найдено", listX1 + 6, listY1 + 6, Theme.TEXT_DIM, false);

        // ---------- правая панель ----------
        Render2D.round(ctx, rx, y, rw, h, MenuBackground.panel(Theme.CARD));
        panelX1 = rx; panelX2 = rx + rw;
        if (selected == null) {
            ctx.drawText(tr, "Выбери предмет слева", rx + 8, y + 8, Theme.TEXT_DIM, false);
            return;
        }
        renderSourcePanel(ctx, tr, rx, y, rw, h, selected);
    }

    private void renderSourcePanel(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, Item it) {
        Src s = LightConfig.get(it);
        int pad = 10, iw = w - pad * 2;
        int ix = x + pad;

        // шапка (не прокручивается)
        Compat.push(ctx);
        Compat.translate(ctx, ix, y + 8, 0);
        Compat.scale(ctx, 2f, 2f, 1f);
        ctx.drawItem(new ItemStack(it), 0, 0);
        Compat.pop(ctx);
        ctx.drawText(tr, tr.trimToWidth(it.getName().getString(), iw - 50), ix + 40, y + 12, Theme.TEXT, false);
        ctx.drawText(tr, "Сила света: " + GlowItemsModule.luminance(it), ix + 40, y + 24, Theme.TEXT_DIM, false);
        toggle(ctx, tr, ix + iw - 60, y + 8, 60, "", s.enabled, () -> { s.enabled = !s.enabled; LightConfig.save(); });

        // прокручиваемое тело
        int top = y + 42, bottom = y + h - 26;
        ctx.fill(x + 6, top - 2, x + w - 6, top - 1, 0x22FFFFFF);
        beginScroll(ctx, x, top, x + w, bottom);
        int cy = top + 4 - (int) rscroll.update(rmax);

        section(ctx, tr, ix, cy, "Поведение света");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "Плавное изменение (Smooth)", s.smooth, () -> { s.smooth = !s.smooth; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "Плавное исчезновение (Fade)", s.fade, () -> { s.fade = !s.fade; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "Мерцание (Flickering)", s.flicker, () -> { s.flicker = !s.flicker; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "Пульсация (Pulse)", s.pulse, () -> { s.pulse = !s.pulse; LightConfig.save(); });
        cy += 20;

        section(ctx, tr, ix, cy, "Где светит");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "В основной руке", s.inHand, () -> { s.inHand = !s.inHand; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "Во второй руке", s.offHand, () -> { s.offHand = !s.offHand; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "На земле (выброшен, лежит, падает)", s.onGround, () -> { s.onGround = !s.onGround; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "В рамке", s.inFrame, () -> { s.inFrame = !s.inFrame; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "В инвентаре", s.inInventory, () -> { s.inInventory = !s.inInventory; LightConfig.save(); });
        cy += 20;

        section(ctx, tr, ix, cy, "Эффекты источника");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "Частицы у руки", s.particles, () -> { s.particles = !s.particles; LightConfig.save(); });
        cy += 20;

        section(ctx, tr, ix, cy, "Цвет свечения");
        cy += 12;
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = ix + i * 18;
            final int col = SWATCHES[i];
            Render2D.round(ctx, sx, cy, 14, 14, col);
            if (s.color == col) {
                ctx.fill(sx - 1, cy - 1, sx + 15, cy, Theme.TEXT);
                ctx.fill(sx - 1, cy + 14, sx + 15, cy + 15, Theme.TEXT);
                ctx.fill(sx - 1, cy, sx, cy + 14, Theme.TEXT);
                ctx.fill(sx + 14, cy, sx + 15, cy + 14, Theme.TEXT);
            }
            hits.add(new Hit(sx, cy, 14, 14, clipY1, clipY2, () -> { s.color = col; LightConfig.save(); }));
        }
        String hex = String.format("#%06X", s.color & 0xFFFFFF);
        ctx.drawText(tr, hex, ix + iw - tr.getWidth(hex), cy + 3, Theme.TEXT_DIM, false);
        cy += 24;

        section(ctx, tr, ix, cy, "Интенсивность и радиус");
        cy += 13;
        slider(ctx, tr, "src_bright", ix, cy, iw, "Яркость", 10, 150, 5, s.brightness, s.brightness + "%", v -> { s.brightness = (int) v; LightConfig.save(); });
        cy += 24;
        slider(ctx, tr, "src_radius", ix, cy, iw, "Радиус (потолок света)", 1, 15, 1, s.radius, s.radius + " бл.", v -> { s.radius = (int) v; LightConfig.save(); });
        cy += 28;

        // превью: предмет и круг света выбранного цвета
        int eff = Math.max(0, Math.min(Math.min((int) Math.round(GlowItemsModule.luminance(it) * s.brightness / 100.0), s.radius), 15));
        int pv = 36;
        int pcx = ix + pv / 2 + 2, pcy = cy + pv / 2;
        int r = Math.max(2, pv / 2 * eff / 15);
        for (int k = r; k > 0; k -= 2) {
            int a = (int) (110.0 * (1.0 - (double) k / (r + 1))) + 14;
            ctx.fill(pcx - k, pcy - k, pcx + k, pcy + k, (a << 24) | (s.color & 0xFFFFFF));
        }
        ctx.drawItem(new ItemStack(it), pcx - 8, pcy - 8);
        ctx.drawText(tr, "Итог: свет " + eff + " из 15", ix + pv + 12, cy + pv / 2 - 4, Theme.TEXT_DIM, false);
        cy += pv + 6;

        endScroll(ctx);
        finishScroll(cy, top, bottom - top);

        // кнопки (не прокручиваются)
        int by = y + h - 22;
        int bw = (iw - 8) / 3;
        btn(ctx, tr, ix, by, bw, 16, "Сбросить", false, () -> { LightConfig.reset(it); Toasts.push("Настройки сброшены"); });
        btn(ctx, tr, ix + bw + 4, by, bw, 16, copyFrom == it ? "Выбери цель…" : "Копировать", copyFrom == it, () -> copyFrom = copyFrom == it ? null : it);
        btn(ctx, tr, ix + (bw + 4) * 2, by, bw, 16, "Для всех", false, () -> {
            for (Item o : LightConfig.sources()) if (o != it) LightConfig.copy(it, o);
            Toasts.push("Настройки применены ко всем источникам");
        });
    }

    private void renderGlobal(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h) {
        Global g = LightConfig.global();
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(Theme.CARD));
        panelX1 = x; panelX2 = x + w;
        int pad = 12, iw = w - pad * 2, ix = x + pad;
        beginScroll(ctx, x, y, x + w, y + h);
        int cy = y + 10 - (int) rscroll.update(rmax);

        section(ctx, tr, ix, cy, "Пресеты");
        cy += 13;
        int pw = (iw - 3 * 4) / 4;
        for (int i = 0; i < LightConfig.PRESETS.length; i++) {
            final String name = LightConfig.PRESETS[i];
            btn(ctx, tr, ix + i * (pw + 4), cy, pw, 16, name, name.equals(g.preset), () -> LightConfig.applyPreset(name));
        }
        cy += 28;

        section(ctx, tr, ix, cy, "Система");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "Auto Detection (светят все предметы-источники)", g.autoDetect, () -> { g.autoDetect = !g.autoDetect; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "Dynamic Updates (свет следует за игроком)", g.dynamicUpdates, () -> { g.dynamicUpdates = !g.dynamicUpdates; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "Performance Mode (без частиц и bloom)", g.performance, () -> { g.performance = !g.performance; LightConfig.save(); });
        cy += 14;
        toggle(ctx, tr, ix, cy, iw, "Ignore Occlusion (ставить свет в траву, снег, воду)", g.ignoreOcclusion, () -> { g.ignoreOcclusion = !g.ignoreOcclusion; LightConfig.save(); });
        cy += 22;

        section(ctx, tr, ix, cy, "Освещение");
        cy += 13;
        slider(ctx, tr, "g_bright", ix, cy, iw, "Global Brightness", 50, 150, 5, g.brightness, g.brightness + "%", v -> { g.brightness = (int) v; LightConfig.save(); });
        cy += 24;
        slider(ctx, tr, "g_max", ix, cy, iw, "Global Radius (максимальная сила света)", 1, 15, 1, g.maxLevel, String.valueOf(g.maxLevel), v -> { g.maxLevel = (int) v; LightConfig.save(); });
        cy += 24;
        slider(ctx, tr, "g_ambient", ix, cy, iw, "Ambient Glow (добавка к силе света)", 0, 3, 1, g.ambient, "+" + g.ambient, v -> { g.ambient = (int) v; LightConfig.save(); });
        cy += 24;
        slider(ctx, tr, "g_sources", ix, cy, iw, "Max Light Sources (в мире, без руки)", 1, 32, 1, g.maxSources, String.valueOf(g.maxSources), v -> { g.maxSources = (int) v; LightConfig.save(); });
        cy += 24;
        String[] q = {"", "Низкое", "Среднее", "Высокое"};
        slider(ctx, tr, "g_quality", ix, cy, iw, "Light Quality (дальность поиска источников)", 1, 3, 1, g.quality, q[g.quality], v -> { g.quality = (int) v; LightConfig.save(); });
        cy += 24;
        slider(ctx, tr, "g_rate", ix, cy, iw, "Update Rate (пересчёт раз в N тиков)", 1, 10, 1, g.updateEvery, String.valueOf(g.updateEvery), v -> { g.updateEvery = (int) v; LightConfig.save(); });
        cy += 30;

        section(ctx, tr, ix, cy, "Профили");
        cy += 13;
        List<String> profiles = LightConfig.profiles();
        int px = ix;
        for (String p : profiles) {
            int tw = tr.getWidth(p) + 22;
            if (px + tw > ix + iw) { px = ix; cy += 18; }
            final String name = p;
            btn(ctx, tr, px, cy, tw - 14, 15, p, p.equals(LightConfig.currentProfile()), () -> LightConfig.loadProfile(name));
            btn(ctx, tr, px + tw - 13, cy, 12, 15, "×", false, () -> LightConfig.deleteProfile(name));
            px += tw + 4;
        }
        if (!profiles.isEmpty()) cy += 20;
        btn(ctx, tr, ix, cy, 190, 16, "Сохранить настройки источников как профиль", false, () -> {
            String n = "Профиль " + (LightConfig.profiles().size() + 1);
            LightConfig.saveProfile(n);
            Toasts.push("Сохранено: " + n);
        });
        cy += 24;

        endScroll(ctx);
        finishScroll(cy, y, h);
    }

    private void renderEffects(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h) {
        Global g = LightConfig.global();
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(Theme.CARD));
        panelX1 = x; panelX2 = x + w;
        int pad = 12, iw = w - pad * 2, ix = x + pad;
        beginScroll(ctx, x, y, x + w, y + h);
        int cy = y + 10 - (int) rscroll.update(rmax);

        section(ctx, tr, ix, cy, "Тонирование экрана");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "Тонирование экрана цветом источника", g.tint, () -> { g.tint = !g.tint; LightConfig.save(); });
        cy += 14;
        slider(ctx, tr, "e_tint", ix, cy, iw, "Сила тонирования", 5, 100, 5, g.tintStrength, g.tintStrength + "%", v -> { g.tintStrength = (int) v; LightConfig.save(); });
        cy += 30;

        section(ctx, tr, ix, cy, "Цветной свет в мире (собственный движок)");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "Цветная подсветка поверхностей", g.worldColor, () -> { g.worldColor = !g.worldColor; LightConfig.save(); });
        cy += 14;
        slider(ctx, tr, "e_wstr", ix, cy, iw, "Сила цветного света", 10, 100, 5, g.worldStrength, g.worldStrength + "%", v -> { g.worldStrength = (int) v; LightConfig.save(); });
        cy += 30;

        section(ctx, tr, ix, cy, "Тени");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "Тени от блоков (лучи от источника)", g.shadows, () -> { g.shadows = !g.shadows; LightConfig.save(); });
        cy += 14;
        slider(ctx, tr, "e_shsoft", ix, cy, iw, "Shadow Softness (мягкость полутени)", 0, 10, 1, g.shadowSoft, String.valueOf(g.shadowSoft), v -> { g.shadowSoft = (int) v; LightConfig.save(); });
        cy += 30;

        section(ctx, tr, ix, cy, "Light Bloom");
        cy += 13;
        toggle(ctx, tr, ix, cy, iw, "Свечение: у руки и ореолы источников в мире", g.bloom, () -> { g.bloom = !g.bloom; LightConfig.save(); });
        cy += 14;
        slider(ctx, tr, "e_bloom", ix, cy, iw, "Сила свечения", 10, 100, 5, g.bloomStrength, g.bloomStrength + "%", v -> { g.bloomStrength = (int) v; LightConfig.save(); });
        cy += 24;
        slider(ctx, tr, "e_soft", ix, cy, iw, "Мягкость краёв (Softness)", 1, 10, 1, g.bloomSoft, String.valueOf(g.bloomSoft), v -> { g.bloomSoft = (int) v; LightConfig.save(); });
        cy += 30;

        section(ctx, tr, ix, cy, "Glow Particles");
        cy += 13;
        slider(ctx, tr, "e_part", ix, cy, iw, "Частота частиц (в секунду)", 1, 5, 1, g.particleRate, String.valueOf(g.particleRate), v -> { g.particleRate = (int) v; LightConfig.save(); });
        cy += 24;
        String n1 = "Частицы включаются у каждого источника отдельно (вкладка «Источники»). В Performance Mode частицы, bloom и тонирование отключены.";
        note(ctx, tr, ix, cy, iw, n1);
        cy += noteHeight(tr, iw, n1) + 8;
        String n2 = "Цветной свет и тени — собственный движок: цветные наложения на видимые грани блоков в радиусе света, с лучами теней. Нагрузка зависит от Light Quality; в Performance Mode всё отключено.";
        note(ctx, tr, ix, cy, iw, n2);
        cy += noteHeight(tr, iw, n2) + 8;

        endScroll(ctx);
        finishScroll(cy, y, h);
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(PageContext c, double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        focus = false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mouseX, mouseY)) { h.run().run(); return true; }
        }
        for (Slider s : sliders) {
            if (mouseX >= s.x() - 3 && mouseX < s.x() + s.w() + 3 && mouseY >= s.y() && mouseY < s.y() + 14 && mouseY >= s.cy1() && mouseY < s.cy2()) {
                dragSlider = s.id();
                applySlider(s, mouseX);
                return true;
            }
        }
        return false;
    }

    @Override
    public void mouseReleased() { dragSlider = null; }

    @Override
    public boolean scrolled(double amount) {
        if (tab == 0 && mx >= listX1 && mx < listX2) {
            scroll.scrollBy(-amount * 30);
            return true;
        }
        if (mx >= panelX1 && mx < panelX2) {
            rscroll.scrollBy(-amount * 30);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!focus) return false;
        if (key == 259 && !query.isEmpty()) { query = query.substring(0, query.length() - 1); scroll.reset(); return true; }
        if (key == 256 || key == 257) { focus = false; return true; }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (!focus || chr < 32 || query.length() >= 30) return false;
        query += chr;
        scroll.reset();
        return true;
    }

    @Override
    public void blur() { focus = false; dragSlider = null; copyFrom = null; autoPicked = false; }
}
