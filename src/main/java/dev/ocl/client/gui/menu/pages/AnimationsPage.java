package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.anim.AnimChannels;
import dev.ocl.client.anim.AnimDef;
import dev.ocl.client.anim.AnimEngine;
import dev.ocl.client.anim.AnimEvents;
import dev.ocl.client.anim.AnimPresets;
import dev.ocl.client.anim.Easing;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.module.misc.AnimationsModule;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * Game engine → Анимации. Три вкладки:
 *  • «Анимации» — список и редактор: запуск (событие), условие, время, повторы и дорожки с кривыми ключевых кадров
 *    (рука, камера, окно, вспышка). Кадры двигаются мышью, клик по пустому месту добавляет кадр, ПКМ по кадру удаляет.
 *  • «События» — встроенные события игры и свои: можно создать имя и вызывать его из Graphs.
 *  • «Graphs» — как управлять анимациями из блоков и скриптов.
 * Всё считается только на клиенте.
 */
public final class AnimationsPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, int cy1, int cy2, Runnable left, Runnable right) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h && my >= cy1 && my < cy2; }
    }

    private record Slider(int x, int y, int w, int cy1, int cy2, double min, double max, DoubleConsumer set) {}

    private static final int[] SWATCHES = {0xFFFFFF, 0xFF2020, 0xFF8A00, 0xFFE030, 0x40E060, 0x30D0FF, 0x4C6DFF, 0xB050FF};

    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> popupHits = new ArrayList<>();
    private final List<Slider> sliders = new ArrayList<>();

    private int tab;                       // 0 анимации, 1 события, 2 graphs
    private AnimDef.Anim sel;
    private String selTrack;               // канал выбранной дорожки
    private double listScroll, editScroll, editMax, eventScroll, eventMax;
    private int top, bottom;               // видимая область контента
    private int focus;                     // 0 нет, 1 имя, 2 условие, 3 новое событие
    private String newEvent = "";
    private Slider drag;
    private int dragKey = -1;
    private double rangeLo, rangeHi;       // шкала кривой, замороженная на время перетаскивания
    private boolean freezeRange;
    private int boxX, boxY, boxW, boxH;
    private double lastMy;
    private String confirmDelete;

    // выпадающий список
    private List<String> popupLabels;
    private List<Runnable> popupActs;
    private int popupX, popupY, popupW;
    private double popupScroll;

    // ------------------------------------------------------------------ вспомогательное

    private void btn(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w, int h, String label, boolean on, Runnable left) {
        btn(ctx, tr, mx, my, x, y, w, h, label, on, left, null);
    }

    private void btn(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w, int h, String label, boolean on, Runnable left, Runnable right) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h && my >= top && my < bottom && popupLabels == null;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(on ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD));
        String t = tr.trimToWidth(label, w - 6);
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2, on || hov ? Theme.TEXT : 0xFFB4B4BE, false);
        hits.add(new Hit(x, y, w, h, top, bottom, left, right));
    }

    private void field(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String text, int id, String hint) {
        boolean f = focus == id;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(f ? Theme.CARD_HI : Theme.CARD));
        if (f) Render2D.outline(ctx, x, y, w, h, Theme.ACCENT);
        String shown = text;
        if (shown.isEmpty() && !f) ctx.drawText(tr, tr.trimToWidth(hint, w - 8), x + 4, y + (h - 8) / 2, 0xFF5E5E68, false);
        else {
            String s = tr.trimToWidth(shown, w - 12, true);
            ctx.drawText(tr, s, x + 4, y + (h - 8) / 2, Theme.TEXT, false);
            if (f && (System.currentTimeMillis() / 500) % 2 == 0) ctx.fill(x + 5 + tr.getWidth(s), y + 3, x + 6 + tr.getWidth(s), y + h - 3, Theme.TEXT);
        }
        hits.add(new Hit(x, y, w, h, top, bottom, () -> focus = id, null));
    }

    private void slider(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w, String label, String valueText, double v, double min, double max, DoubleConsumer set) {
        int lw = 118;
        ctx.drawText(tr, label, x, y + 4, Theme.TEXT_DIM, false);
        int sx = x + lw, sw = w - lw - 52;
        Render2D.round(ctx, sx, y + 5, sw, 6, MenuBackground.panel(Theme.CARD));
        double f = max <= min ? 0 : Math.max(0, Math.min(1, (v - min) / (max - min)));
        int fx = (int) (sw * f);
        if (fx > 0) Render2D.round(ctx, sx, y + 5, fx, 6, Theme.ACCENT);
        ctx.fill(sx + fx - 1, y + 2, sx + fx + 2, y + 14, Theme.TEXT);
        ctx.drawText(tr, valueText, sx + sw + 6, y + 4, Theme.TEXT, false);
        sliders.add(new Slider(sx, y, sw, top, bottom, min, max, set));
    }

    private void sliderInt(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w, String label, int v, int min, int max, String unit, java.util.function.IntConsumer set) {
        String vt = (v == 0 && unit.equals("×")) ? "∞" : v + (unit.isEmpty() ? "" : " " + unit);
        slider(ctx, tr, mx, my, x, y, w, label, vt, v, min, max, d -> { set.accept((int) Math.round(d)); AnimEngine.markDirty(); });
    }

    private AnimDef.Anim ensureSel() {
        List<AnimDef.Anim> l = AnimEngine.store().anims;
        if (sel != null && !l.contains(sel)) sel = null;
        if (sel == null && !l.isEmpty()) sel = l.get(0);
        return sel;
    }

    private AnimDef.Track track() {
        if (sel == null || selTrack == null) return null;
        AnimDef.Track t = sel.track(selTrack);
        if (t == null) selTrack = null;
        return t;
    }

    private String uniqueName(String base) {
        String n = base;
        int k = 2;
        while (AnimEngine.store().find(n) != null) n = base + " " + (k++);
        return n;
    }

    private AnimDef.Anim addAnim(AnimDef.Anim a) {
        a.id = AnimEngine.store().newId();
        a.name = uniqueName(a.name);
        AnimEngine.store().anims.add(a);
        AnimEngine.markDirty();
        sel = a;
        selTrack = a.tracks.isEmpty() ? null : a.tracks.get(0).ch;
        confirmDelete = null;
        return a;
    }

    // ------------------------------------------------------------------ выпадающий список

    private void openPopup(int x, int y, int w, List<String> labels, List<Runnable> acts) {
        popupLabels = labels;
        popupActs = acts;
        popupX = x;
        popupY = y;
        popupW = w;
        popupScroll = 0;
    }

    private void closePopup() { popupLabels = null; popupActs = null; }

    private void drawPopup(DrawContext ctx, TextRenderer tr, int mx, int my, PageContext c) {
        popupHits.clear();
        if (popupLabels == null) return;
        int rowH = 14, maxRows = Math.max(4, Math.min(14, (c.y() + c.h() - popupY) / rowH - 1));
        int rows = Math.min(maxRows, popupLabels.size());
        int h = rows * rowH + 4;
        int x = Math.min(popupX, c.x() + c.w() - popupW - 2), y = popupY;
        if (y + h > c.y() + c.h()) y = Math.max(c.y(), c.y() + c.h() - h);
        popupScroll = Math.max(0, Math.min(Math.max(0, popupLabels.size() - rows), popupScroll));
        Render2D.round(ctx, x, y, popupW, h, MenuBackground.panel(0xFF101014));
        Render2D.outline(ctx, x, y, popupW, h, Theme.ACCENT);
        int start = (int) popupScroll;
        for (int i = 0; i < rows; i++) {
            int idx = start + i;
            if (idx >= popupLabels.size()) break;
            int ry = y + 2 + i * rowH;
            String label = popupLabels.get(idx);
            Runnable act = popupActs.get(idx);
            boolean hov = act != null && mx >= x && mx < x + popupW && my >= ry && my < ry + rowH;
            if (hov) ctx.fill(x + 2, ry, x + popupW - 2, ry + rowH, 0x553A6BD0);
            if (act == null) ctx.drawText(tr, tr.trimToWidth(label, popupW - 8), x + 5, ry + 3, 0xFF6FA8FF, false);
            else ctx.drawText(tr, tr.trimToWidth(label, popupW - 8), x + 9, ry + 3, hov ? Theme.TEXT : 0xFFC8C8D0, false);
            if (act != null) popupHits.add(new Hit(x, ry, popupW, rowH, 0, 100000, act, null));
        }
    }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        sliders.clear();
        lastMy = my;
        int x = c.x(), w = c.w();
        int y = c.y();

        // шапка: вкладки и переключатель движка
        ctx.drawText(tr, "Анимации", x + 2, y + 2, Theme.TEXT, true);
        top = y;
        bottom = y + c.h();
        AnimationsModule mod = AnimationsModule.INSTANCE;
        boolean running = mod != null && mod.isEnabled();
        btn(ctx, tr, mx, my, x + w - 96, y, 96, 16, running ? "Движок: вкл" : "Движок: выкл", running, () -> { if (mod != null) mod.toggle(); });
        String[] tabs = {"Анимации", "События", "Graphs"};
        int tx = x + 2;
        for (int i = 0; i < tabs.length; i++) {
            final int ti = i;
            int tw = tr.getWidth(tabs[i]) + 20;
            btn(ctx, tr, mx, my, tx, y + 16, tw, 16, tabs[i], tab == i, () -> { tab = ti; focus = 0; closePopup(); });
            tx += tw + 4;
        }
        ctx.drawText(tr, tr.trimToWidth("Только на клиенте: двигаются рука, камера, окна и вспышка — сервер ничего не знает.", w - 4), x + 2, y + 36, Theme.TEXT_DIM, false);
        top = y + 48;
        int cx = x, cw = w;

        if (tab == 0) renderAnims(ctx, tr, mx, my, cx, top, cw, bottom - top);
        else if (tab == 1) renderEvents(ctx, tr, mx, my, cx, top, cw);
        else renderHelp(ctx, tr, cx, top, cw);

        drawPopup(ctx, tr, mx, my, c);
    }

    // --- вкладка «Анимации»

    private void renderAnims(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y0, int w, int h) {
        AnimDef.Store st = AnimEngine.store();
        ensureSel();
        int lw = Math.min(170, w / 3);
        lastMx = mx;
        lastMxList = mx < x + lw;

        // список
        int bw = (lw - 4) / 2;
        btn(ctx, tr, mx, my, x, y0, bw, 16, "+ Новая", false, () -> {
            AnimDef.Anim a = new AnimDef.Anim();
            a.name = "Новая анимация";
            a.tracks.add(new AnimDef.Track("hand.rx", "out", 0, 0, 0.3, AnimChannels.sample("hand.rx"), 1, 0));
            addAnim(a);
        });
        btn(ctx, tr, mx, my, x + bw + 4, y0, bw, 16, "Шаблоны ▾", false, () -> {
            List<String> labels = new ArrayList<>();
            List<Runnable> acts = new ArrayList<>();
            for (AnimPresets.Preset p : AnimPresets.all()) {
                labels.add(p.title());
                acts.add(() -> {
                    for (String e : p.events()) if (!st.events.contains(e)) st.events.add(e);
                    addAnim(p.anim().copy());
                    Toasts.push("Добавлено: " + p.title());
                });
            }
            openPopup(x, y0 + 18, 250, labels, acts);
        });
        int ly = y0 + 20, lh = h - 20, rowH = 24;
        double lmax = Math.max(0, st.anims.size() * rowH - lh);
        listScroll = Math.max(0, Math.min(lmax, listScroll));
        ctx.enableScissor(x, ly, x + lw, ly + lh);
        int ry = ly - (int) listScroll;
        for (AnimDef.Anim a : st.anims) {
            if (ry + rowH > ly && ry < ly + lh) {
                boolean s = a == sel;
                Render2D.round(ctx, x, ry, lw, rowH - 2, MenuBackground.panel(s ? Theme.CARD_HI : Theme.CARD));
                if (s) ctx.fill(x, ry + 3, x + 2, ry + rowH - 5, Theme.ACCENT);
                ctx.drawText(tr, tr.trimToWidth(a.name, lw - 28), x + 7, ry + 3, a.on ? Theme.TEXT : Theme.TEXT_DIM, false);
                ctx.drawText(tr, tr.trimToWidth(AnimEvents.title(a.trigger), lw - 28), x + 7, ry + 13, Theme.TEXT_DIM, false);
                ctx.fill(x + lw - 16, ry + 7, x + lw - 6, ry + 15, a.on ? 0xFF3FD07A : 0xFF55555E);
                final int yy = ry;
                hits.add(new Hit(x + lw - 18, yy, 18, rowH - 2, ly, ly + lh, () -> { a.on = !a.on; AnimEngine.markDirty(); }, null));
                hits.add(new Hit(x, yy, lw - 18, rowH - 2, ly, ly + lh, () -> {
                    sel = a; selTrack = a.tracks.isEmpty() ? null : a.tracks.get(0).ch; focus = 0; confirmDelete = null; editScroll = 0;
                }, null));
            }
            ry += rowH;
        }
        ctx.disableScissor();
        if (st.anims.isEmpty()) {
            ctx.drawText(tr, "Пусто.", x + 4, ly + 6, Theme.TEXT_DIM, false);
            ctx.drawText(tr, "Нажми «Шаблоны»", x + 4, ly + 18, Theme.TEXT_DIM, false);
        }

        // редактор
        int ex = x + lw + 8, ew = w - lw - 8;
        if (sel == null) {
            ctx.drawText(tr, "Выбери анимацию слева или создай новую.", ex, y0 + 6, Theme.TEXT_DIM, false);
            return;
        }
        int ey0 = y0, eh = h;
        editMax = Math.max(0, editContentHeight() - eh);
        editScroll = Math.max(0, Math.min(editMax, editScroll));
        ctx.enableScissor(ex, ey0, ex + ew, ey0 + eh);
        int ey = ey0 - (int) editScroll;
        int cy1 = ey0, cy2 = ey0 + eh;
        int saveTop = top, saveBottom = bottom;
        top = cy1;
        bottom = cy2;
        renderEditor(ctx, tr, mx, my, ex, ey, ew);
        top = saveTop;
        bottom = saveBottom;
        ctx.disableScissor();
        if (editMax > 0) {
            int bh = Math.max(16, (int) (eh * (double) eh / (eh + editMax)));
            int by = ey0 + (int) ((eh - bh) * (editScroll / editMax));
            ctx.fill(ex + ew - 2, by, ex + ew, by + bh, 0x66FFFFFF);
        }
    }

    private int lastEditorHeight = 500;

    private int editContentHeight() { return lastEditorHeight; }

    private void renderEditor(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w) {
        AnimDef.Anim a = sel;
        int y0 = y;
        w -= 6;
        // имя и вкл
        field(ctx, tr, x, y, w - 56, 16, a.name, 1, "Название (по нему вызывают из Graphs)");
        btn(ctx, tr, mx, my, x + w - 52, y, 52, 16, a.on ? "Вкл" : "Выкл", a.on, () -> { a.on = !a.on; AnimEngine.markDirty(); });
        y += 22;

        // запуск
        ctx.drawText(tr, "Запуск:", x, y + 4, Theme.TEXT_DIM, false);
        final int py = y, pw = w;
        btn(ctx, tr, mx, my, x + 118, y, w - 118, 16, AnimEvents.title(a.trigger) + "  ▾", false, () -> openTriggerPopup(a, x + 118, py + 18, pw - 118));
        y += 22;
        ctx.drawText(tr, "Условие:", x, y + 4, Theme.TEXT_DIM, false);
        field(ctx, tr, x + 118, y, w - 118, 16, a.filter, 2, AnimEvents.hint(a.trigger).isEmpty() ? "без условия" : AnimEvents.hint(a.trigger));
        y += 24;

        // время
        sliderInt(ctx, tr, mx, my, x, y, w, "Длительность", a.duration, 50, 3000, "мс", v -> a.duration = v);
        y += 16;
        sliderInt(ctx, tr, mx, my, x, y, w, "Задержка", a.delay, 0, 2000, "мс", v -> a.delay = v);
        y += 16;
        sliderInt(ctx, tr, mx, my, x, y, w, "Пауза между запусками", a.cooldown, 0, 5000, "мс", v -> a.cooldown = v);
        y += 16;
        sliderInt(ctx, tr, mx, my, x, y, w, "Сила", a.power, 0, 300, "%", v -> a.power = v);
        y += 16;
        sliderInt(ctx, tr, mx, my, x, y, w, "Повторы", a.loops, 0, 10, "×", v -> a.loops = v);
        y += 20;

        int half = (w - 4) / 2;
        btn(ctx, tr, mx, my, x, y, half, 16, a.ping ? "Туда-обратно: да" : "Туда-обратно: нет", a.ping, () -> { a.ping = !a.ping; AnimEngine.markDirty(); });
        String rep = "restart".equals(a.repeat) ? "Повторный запуск: заново" : "ignore".equals(a.repeat) ? "Повторный запуск: игнор" : "Повторный запуск: стопкой";
        btn(ctx, tr, mx, my, x + half + 4, y, half, 16, rep, false, () -> {
            a.repeat = "restart".equals(a.repeat) ? "ignore" : "ignore".equals(a.repeat) ? "stack" : "restart";
            AnimEngine.markDirty();
        });
        y += 22;

        // цвет вспышки
        ctx.drawText(tr, "Цвет вспышки:", x, y + 3, Theme.TEXT_DIM, false);
        int sx = x + 118;
        for (int col : SWATCHES) {
            ctx.fill(sx, y, sx + 14, y + 14, 0xFF000000 | col);
            if ((a.color & 0xFFFFFF) == col) Render2D.outline(ctx, sx - 1, y - 1, 16, 16, Theme.TEXT);
            hits.add(new Hit(sx, y, 14, 14, top, bottom, () -> { a.color = col; AnimEngine.markDirty(); }, null));
            sx += 18;
        }
        y += 22;

        // дорожки
        ctx.drawText(tr, "Дорожки (что двигается):", x, y + 2, Theme.TEXT, false);
        final int cpy = y, cpw = w;
        btn(ctx, tr, mx, my, x + w - 76, y - 2, 76, 16, "+ Канал", false, () -> openChannelPopup(a, x + cpw - 260, cpy + 16, 260));
        y += 18;
        int cxp = x, rowY = y;
        for (AnimDef.Track t : a.tracks) {
            String label = AnimChannels.title(t.ch);
            int cwid = Math.min(w, tr.getWidth(label) + 26);
            if (cxp + cwid > x + w) { cxp = x; rowY += 18; }
            boolean s = t.ch.equals(selTrack);
            Render2D.round(ctx, cxp, rowY, cwid, 15, MenuBackground.panel(s ? Theme.ACCENT : Theme.CARD));
            ctx.drawText(tr, tr.trimToWidth(label, cwid - 22), cxp + 4, rowY + 4, s ? Theme.TEXT : 0xFFB4B4BE, false);
            ctx.drawText(tr, "×", cxp + cwid - 10, rowY + 4, 0xFFFF7070, false);
            final int fx = cxp, fy = rowY;
            hits.add(new Hit(fx + cwid - 14, fy, 14, 15, top, bottom, () -> { a.tracks.remove(t); if (t.ch.equals(selTrack)) selTrack = a.tracks.isEmpty() ? null : a.tracks.get(0).ch; AnimEngine.markDirty(); }, null));
            hits.add(new Hit(fx, fy, cwid - 14, 15, top, bottom, () -> selTrack = t.ch, null));
            cxp += cwid + 4;
        }
        y = rowY + 22;
        if (a.tracks.isEmpty()) {
            ctx.drawText(tr, "Добавь канал: рука, камера, окно или вспышка.", x, y, Theme.TEXT_DIM, false);
            y += 16;
        }

        // кривая
        AnimDef.Track t = track();
        if (t != null) y = renderCurve(ctx, tr, mx, my, a, t, x, y, w);

        // нижние кнопки
        int bw = (w - 8) / 3;
        btn(ctx, tr, mx, my, x, y, bw, 18, "▶ Тест", true, () -> {
            if (!AnimEngine.isRunning()) { Toasts.push("Включи «Движок» справа вверху"); return; }
            AnimEngine.test(a);
        });
        btn(ctx, tr, mx, my, x + bw + 4, y, bw, 18, "Дублировать", false, () -> { AnimDef.Anim cp = a.copy(); cp.name = a.name + " копия"; addAnim(cp); });
        btn(ctx, tr, mx, my, x + 2 * (bw + 4), y, bw, 18, a.id.equals(confirmDelete) ? "Точно удалить?" : "Удалить", false, () -> {
            if (a.id.equals(confirmDelete)) {
                AnimEngine.store().anims.remove(a);
                sel = null;
                selTrack = null;
                confirmDelete = null;
                AnimEngine.markDirty();
                AnimEngine.stop(a.name);
            } else confirmDelete = a.id;
        });
        y += 26;
        lastEditorHeight = y - y0;
    }

    private int renderCurve(DrawContext ctx, TextRenderer tr, int mx, int my, AnimDef.Anim a, AnimDef.Track t, int x, int y, int w) {
        AnimChannels.Ch ch = AnimChannels.get(t.ch);
        String unit = ch == null ? "" : ch.unit();
        ctx.drawText(tr, "Кривая: " + AnimChannels.title(t.ch), x, y + 2, Theme.TEXT, false);
        y += 14;
        // плавность между кадрами и формы
        int bw = (w - 12) / 4;
        btn(ctx, tr, mx, my, x, y, bw * 2 + 4, 16, "Плавность: " + Easing.title(t.ease), false, () -> { t.ease = Easing.next(t.ease); AnimEngine.markDirty(); });
        double amp = Math.max(1, maxAbs(t));
        if (maxAbs(t) < 0.01) amp = AnimChannels.sample(t.ch);
        final double A = amp;
        btn(ctx, tr, mx, my, x + bw * 2 + 8, y, bw - 2, 16, "Импульс", false, () -> reshape(t, 0, 0, 0.35, A, 1, 0));
        btn(ctx, tr, mx, my, x + bw * 3 + 6, y, bw - 2, 16, "Спад", false, () -> reshape(t, 0, A, 1, 0));
        y += 20;

        int bh = 120;
        boxX = x; boxY = y; boxW = w; boxH = bh;
        double lo = 0, hi = 0;
        for (AnimDef.Key k : t.keys) { lo = Math.min(lo, k.v); hi = Math.max(hi, k.v); }
        double minSpan = AnimChannels.sample(t.ch) * 2;
        if (hi - lo < minSpan) { double mid = (hi + lo) / 2; lo = Math.min(lo, mid - minSpan / 2); hi = Math.max(hi, mid + minSpan / 2); }
        double pad = (hi - lo) * 0.18;
        lo -= pad; hi += pad;
        if (freezeRange) { lo = rangeLo; hi = rangeHi; } else { rangeLo = lo; rangeHi = hi; }
        final double fLo = lo, fHi = hi;

        Render2D.round(ctx, x, y, w, bh, MenuBackground.panel(0xFF101014));
        for (int g = 1; g < 4; g++) ctx.fill(x + w * g / 4, y + 2, x + w * g / 4 + 1, y + bh - 2, 0x22FFFFFF);
        if (lo < 0 && hi > 0) {
            int zy = y + bh - (int) ((0 - lo) / (hi - lo) * bh);
            ctx.fill(x + 2, zy, x + w - 2, zy + 1, 0x55FFFFFF);
            ctx.drawText(tr, "0", x + 3, zy - 9, 0xFF6E6E78, false);
        }
        // кривая по пикселям
        int prev = Integer.MIN_VALUE;
        for (int i = 0; i < w - 2; i++) {
            double v = t.at(i / (double) (w - 3));
            int py = y + bh - 1 - (int) Math.round((v - lo) / (hi - lo) * (bh - 2));
            py = Math.max(y + 1, Math.min(y + bh - 2, py));
            int y1 = prev == Integer.MIN_VALUE ? py : Math.min(prev, py), y2 = prev == Integer.MIN_VALUE ? py : Math.max(prev, py);
            ctx.fill(x + 1 + i, y1, x + 2 + i, y2 + 1, 0xFF6FA8FF);
            prev = py;
        }
        // бегунок
        double prog = AnimEngine.progress(a);
        if (prog >= 0) ctx.fill(x + 1 + (int) (prog * (w - 3)), y + 1, x + 2 + (int) (prog * (w - 3)), y + bh - 1, 0xFFFFD060);
        // кадры
        String hover = null;
        for (int i = 0; i < t.keys.size(); i++) {
            AnimDef.Key k = t.keys.get(i);
            int kx = x + 1 + (int) Math.round(k.t * (w - 3));
            int ky = y + bh - 1 - (int) Math.round((k.v - lo) / (hi - lo) * (bh - 2));
            ky = Math.max(y + 3, Math.min(y + bh - 4, ky));
            boolean near = Math.abs(mx - kx) <= 5 && Math.abs(my - ky) <= 5;
            boolean act = i == dragKey;
            ctx.fill(kx - 3, ky - 3, kx + 4, ky + 4, act || near ? 0xFFFFFFFF : 0xFFFFD060);
            if (near || act) hover = "t " + fmt(k.t) + " · " + fmt(k.v) + " " + unit;
        }
        if (hover == null && mx >= x && mx < x + w && my >= y && my < y + bh && popupLabels == null) {
            double tt = (mx - x - 1) / (double) (w - 3);
            double vv = lo + (bh - 1 - (my - y)) / (double) (bh - 2) * (hi - lo);
            hover = "клик — добавить кадр: t " + fmt(tt) + " · " + fmt(vv) + " " + unit;
        }
        Render2D.outline(ctx, x, y, w, bh, 0x44FFFFFF);
        y += bh + 4;
        ctx.drawText(tr, tr.trimToWidth(hover == null ? "Тяни кадры мышью · клик по пустому — новый кадр · ПКМ по кадру — удалить" : hover, w), x, y, Theme.TEXT_DIM, false);
        y += 16;
        return y;
    }

    private static String fmt(double v) {
        return Math.abs(v - Math.rint(v)) < 0.005 ? String.valueOf((long) Math.rint(v)) : String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    private static double maxAbs(AnimDef.Track t) {
        double m = 0;
        for (AnimDef.Key k : t.keys) m = Math.max(m, Math.abs(k.v));
        return m;
    }

    private void reshape(AnimDef.Track t, double... tv) {
        t.keys.clear();
        for (int i = 0; i + 1 < tv.length; i += 2) t.keys.add(new AnimDef.Key(tv[i], tv[i + 1]));
        AnimEngine.markDirty();
    }

    private void openTriggerPopup(AnimDef.Anim a, int x, int y, int w) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (String g : AnimEvents.GROUPS) {
            labels.add("— " + g);
            acts.add(null);
            for (AnimEvents.Ev e : AnimEvents.ALL) {
                if (!e.group().equals(g)) continue;
                labels.add(e.title());
                acts.add(() -> { a.trigger = e.id(); AnimEngine.markDirty(); });
            }
        }
        List<String> custom = AnimEngine.store().events;
        labels.add("— Свои события" + (custom.isEmpty() ? " (создай на вкладке «События»)" : ""));
        acts.add(null);
        for (String ev : custom) {
            labels.add(ev);
            acts.add(() -> { a.trigger = ev; AnimEngine.markDirty(); });
        }
        openPopup(x, y, w, labels, acts);
    }

    private void openChannelPopup(AnimDef.Anim a, int x, int y, int w) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (String g : AnimChannels.GROUPS) {
            labels.add("— " + g);
            acts.add(null);
            for (AnimChannels.Ch ch : AnimChannels.ALL) {
                if (!ch.group().equals(g)) continue;
                boolean used = a.track(ch.id()) != null;
                labels.add(ch.title() + (used ? "  ✓" : ""));
                acts.add(() -> {
                    if (a.track(ch.id()) == null) {
                        double s = AnimChannels.sample(ch.id());
                        a.tracks.add(new AnimDef.Track(ch.id(), "out", 0, 0, 0.3, s, 1, 0));
                        AnimEngine.markDirty();
                    }
                    selTrack = ch.id();
                });
            }
        }
        openPopup(x, y, w, labels, acts);
    }

    // --- вкладка «События»

    private void renderEvents(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y0, int w) {
        AnimDef.Store st = AnimEngine.store();
        int h = bottom - y0;
        eventScroll = Math.max(0, Math.min(eventMax, eventScroll));
        ctx.enableScissor(x, y0, x + w, y0 + h);
        int cy1 = top, cy2 = bottom;
        top = y0;
        int y = y0 - (int) eventScroll;
        int yStart = y;

        ctx.drawText(tr, "Свои события", x + 2, y + 2, Theme.TEXT, false);
        y += 14;
        ctx.drawText(tr, tr.trimToWidth("Придумай имя — и выбирай его как «Запуск» у анимации. Вызывается из Graphs или скрипта: anim.fire(\"имя\").", w - 4), x + 2, y, Theme.TEXT_DIM, false);
        y += 14;
        field(ctx, tr, x, y, w - 90, 16, newEvent, 3, "Имя события, например: my_event");
        btn(ctx, tr, mx, my, x + w - 86, y, 86, 16, "+ Добавить", true, this::commitEvent);
        y += 22;
        for (String ev : new ArrayList<>(st.events)) {
            Render2D.round(ctx, x, y, w, 20, MenuBackground.panel(Theme.CARD));
            int used = 0;
            for (AnimDef.Anim a : st.anims) if (ev.equals(a.trigger)) used++;
            ctx.drawText(tr, ev, x + 8, y + 6, Theme.TEXT, false);
            ctx.drawText(tr, "анимаций: " + used, x + 8 + tr.getWidth(ev) + 10, y + 6, Theme.TEXT_DIM, false);
            btn(ctx, tr, mx, my, x + w - 112, y + 2, 70, 16, "Вызвать", false, () -> fireTest(ev));
            btn(ctx, tr, mx, my, x + w - 38, y + 2, 34, 16, "×", false, () -> {
                st.events.remove(ev);
                for (AnimDef.Anim a : st.anims) if (ev.equals(a.trigger)) a.on = false;
                AnimEngine.markDirty();
            });
            y += 24;
        }
        if (st.events.isEmpty()) { ctx.drawText(tr, "Своих событий пока нет.", x + 4, y, Theme.TEXT_DIM, false); y += 14; }
        y += 8;

        ctx.drawText(tr, "Встроенные события игры", x + 2, y + 2, Theme.TEXT, false);
        y += 16;
        for (String g : AnimEvents.GROUPS) {
            ctx.drawText(tr, g, x + 2, y + 2, 0xFF6FA8FF, false);
            y += 13;
            for (AnimEvents.Ev e : AnimEvents.ALL) {
                if (!e.group().equals(g)) continue;
                Render2D.round(ctx, x, y, w, 18, MenuBackground.panel(Theme.CARD));
                int used = 0;
                for (AnimDef.Anim a : st.anims) if (e.id().equals(a.trigger)) used++;
                ctx.drawText(tr, tr.trimToWidth(e.title(), w - 190), x + 8, y + 5, Theme.TEXT, false);
                ctx.drawText(tr, used == 0 ? "—" : "анимаций: " + used, x + w - 176, y + 5, used == 0 ? 0xFF5E5E68 : 0xFF6FF0A8, false);
                btn(ctx, tr, mx, my, x + w - 70, y + 1, 66, 16, "Вызвать", false, () -> fireTest(e.id()));
                y += 20;
            }
            y += 4;
        }
        eventMax = Math.max(0, y - yStart - h + 6);
        top = cy1;
        bottom = cy2;
        ctx.disableScissor();
    }

    private void fireTest(String ev) {
        if (!AnimEngine.isRunning()) { Toasts.push("Включи «Движок» справа вверху"); return; }
        int n = AnimEngine.fire(ev, 1, "");
        Toasts.push(n == 0 ? "Нет включённых анимаций на «" + AnimEvents.title(ev) + "»" : "Запущено анимаций: " + n);
    }

    private void commitEvent() {
        String n = AnimEvents.cleanName(newEvent);
        if (n.isEmpty()) return;
        if (AnimEvents.isBuiltin(n)) { Toasts.push("Это имя занято встроенным событием"); return; }
        if (!AnimEngine.store().events.contains(n)) { AnimEngine.store().events.add(n); AnimEngine.markDirty(); }
        newEvent = "";
    }

    // --- вкладка «Graphs»

    private static final String[] HELP = {
            "Graphs управляют анимациями прямо из блоков (категория «Анимации») и из скриптов (объект anim).",
            "",
            "Блоки:",
            "  • Событие анимаций — срабатывает на встроенное или своё событие (имя, сила, подробности).",
            "  • Анимация закончилась — когда доиграла анимация с этим названием.",
            "  • Проиграть / Остановить анимацию — по названию со страницы «Анимации».",
            "  • Вызвать событие анимаций — запускает все анимации на это событие (так оживают свои события).",
            "  • Импульс канала — канал идёт к значению и возвращается: тряска, толчок, вспышка.",
            "  • Плавно изменить канал и держать — например, приблизить поле зрения, пока держишь клавишу.",
            "  • Вернуть канал в ноль. Значение канала, Анимация идёт?, Плавность по времени — для расчётов.",
            "",
            "Скрипты:",
            "  anim.play(\"имя\", сила)   anim.stop(\"имя\")   anim.fire(\"событие\", сила, текст)",
            "  anim.pulse(\"hand.rx\", 20, 300, \"out\")   anim.tween(\"cam.fov\", -10, 400)   anim.release(\"cam.fov\", 300)",
            "  anim.value(\"hand.rx\")   anim.playing(\"имя\")   anim.ease(\"out\", t)   anim.channels()   anim.events()",
            "  on(\"anim\", (событие, сила, текст) => { … })     on(\"animend\", (имя) => { … })",
            "",
            "Сложные анимации: собери цепочку «Событие → Подождать → Импульс → Подождать → Импульс…» или считай",
            "кривую сам в событии hud и подставляй её через «Плавно изменить канал». Модуль с графом должен быть включён.",
            "Каналы: hand.* / off.* (x y z rx ry rz s), cam.yaw / cam.pitch / cam.fov, screen.x / screen.y / screen.s, flash.",
            "Для вспышки цвет берётся из анимации (или белый при tween/pulse)."
    };

    private void renderHelp(DrawContext ctx, TextRenderer tr, int x, int y0, int w) {
        int y = y0 - (int) eventScroll;
        int h = bottom - y0;
        eventMax = Math.max(0, HELP.length * 11 - h + 6);
        eventScroll = Math.max(0, Math.min(eventMax, eventScroll));
        ctx.enableScissor(x, y0, x + w, y0 + h);
        for (String line : HELP) {
            boolean head = line.endsWith(":") && !line.startsWith(" ");
            ctx.drawText(tr, tr.trimToWidth(line, w - 4), x + 2, y, head ? 0xFF6FA8FF : line.startsWith("  ") ? 0xFFC8C8D0 : Theme.TEXT_DIM, false);
            y += 11;
        }
        ctx.disableScissor();
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        // выпадающий список
        if (popupLabels != null) {
            for (int i = popupHits.size() - 1; i >= 0; i--) {
                Hit h = popupHits.get(i);
                if (h.in(mx, my)) { Runnable r = h.left; closePopup(); r.run(); return true; }
            }
            closePopup();
            return true;
        }
        // кривая
        AnimDef.Track t = tab == 0 ? track() : null;
        if (t != null && mx >= boxX && mx < boxX + boxW && my >= boxY && my < boxY + boxH && my >= top && my < bottom) {
            freezeRange = false;
            int hit = pickKey(t, mx, my);
            if (button == 1) {
                if (hit > 0 && hit < t.keys.size() - 1 && t.keys.size() > 2) { t.keys.remove(hit); AnimEngine.markDirty(); }
                return true;
            }
            if (button == 0) {
                if (hit < 0) {
                    double tt = Math.max(0.02, Math.min(0.98, (mx - boxX - 1) / (double) (boxW - 3)));
                    double vv = valueAt(t, my);
                    t.keys.add(new AnimDef.Key(tt, vv));
                    t.sort();
                    for (int i = 0; i < t.keys.size(); i++) if (t.keys.get(i).t == tt && t.keys.get(i).v == vv) hit = i;
                    AnimEngine.markDirty();
                }
                dragKey = hit;
                freezeRange = true;
                focus = 0;
                return true;
            }
        }
        // обычные кнопки
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (!h.in(mx, my)) continue;
            if (button == 0 && h.left != null) { focus = 0; h.left.run(); return true; }
            if (button == 1 && h.right != null) { h.right.run(); return true; }
        }
        // ползунки
        if (button == 0) {
            for (Slider s : sliders) {
                if (mx >= s.x - 2 && mx < s.x + s.w + 2 && my >= s.y && my < s.y + 14 && my >= s.cy1 && my < s.cy2) {
                    drag = s;
                    applySlider(mx);
                    focus = 0;
                    return true;
                }
            }
        }
        focus = 0;
        return false;
    }

    private int pickKey(AnimDef.Track t, double mx, double my) {
        int best = -1;
        double bd = 64;
        for (int i = 0; i < t.keys.size(); i++) {
            AnimDef.Key k = t.keys.get(i);
            double kx = boxX + 1 + k.t * (boxW - 3);
            double ky = boxY + boxH - 1 - (k.v - rangeLo) / (rangeHi - rangeLo) * (boxH - 2);
            double d = (mx - kx) * (mx - kx) + (my - ky) * (my - ky);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    private double valueAt(AnimDef.Track t, double my) {
        double v = rangeLo + (boxH - 1 - (my - boxY)) / (double) (boxH - 2) * (rangeHi - rangeLo);
        AnimChannels.Ch ch = AnimChannels.get(t.ch);
        if (ch != null) {
            v = Math.max(ch.min(), Math.min(ch.max(), v));
            if (ch.step() > 0) v = Math.round(v / ch.step()) * ch.step();
        }
        return v;
    }

    private void applySlider(double mx) {
        if (drag == null) return;
        double f = Math.max(0, Math.min(1, (mx - drag.x) / (double) drag.w));
        drag.set.accept(drag.min + (drag.max - drag.min) * f);
    }

    @Override
    public boolean mouseDragged(double mx) {
        if (drag != null) { applySlider(mx); return true; }
        AnimDef.Track t = track();
        if (dragKey >= 0 && t != null && dragKey < t.keys.size()) {
            AnimDef.Key k = t.keys.get(dragKey);
            int n = t.keys.size();
            if (dragKey > 0 && dragKey < n - 1) {
                double lo = t.keys.get(dragKey - 1).t + 0.01, hi = t.keys.get(dragKey + 1).t - 0.01;
                k.t = Math.max(lo, Math.min(hi, (mx - boxX - 1) / (double) (boxW - 3)));
            }
            k.v = valueAt(t, lastMy);
            AnimEngine.markDirty();
            return true;
        }
        return false;
    }

    @Override
    public void mouseReleased() {
        drag = null;
        dragKey = -1;
        freezeRange = false;
        AnimEngine.flush(true);
    }

    @Override
    public boolean scrolled(double amount) {
        if (popupLabels != null) { popupScroll -= amount * 2; return true; }
        if (tab == 0) {
            // колёсико над списком слева — листает список, иначе редактор
            listScrollOrEditor(amount);
            return true;
        }
        eventScroll = Math.max(0, Math.min(eventMax, eventScroll - amount * 24));
        return true;
    }

    private void listScrollOrEditor(double amount) {
        if (lastMx >= 0 && lastMxList) listScroll = Math.max(0, listScroll - amount * 24);
        else editScroll = Math.max(0, Math.min(editMax, editScroll - amount * 24));
    }

    private double lastMx = -1;
    private boolean lastMxList;

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (focus == 0) return false;
        if (key == 256) { focus = 0; return true; }
        if (key == 257 || key == 335) {
            if (focus == 3) commitEvent();
            focus = 0;
            return true;
        }
        if (key == 259) {
            if (focus == 1 && sel != null && !sel.name.isEmpty()) { sel.name = sel.name.substring(0, sel.name.length() - 1); AnimEngine.markDirty(); }
            else if (focus == 2 && sel != null && !sel.filter.isEmpty()) { sel.filter = sel.filter.substring(0, sel.filter.length() - 1); AnimEngine.markDirty(); }
            else if (focus == 3 && !newEvent.isEmpty()) newEvent = newEvent.substring(0, newEvent.length() - 1);
            return true;
        }
        if (key == 86 && (mods & 2) != 0) {
            try {
                String cb = MinecraftClient.getInstance().keyboard.getClipboard();
                if (cb != null) for (char ch : cb.toCharArray()) charTyped(ch, 0);
            } catch (Throwable ignored) {}
            return true;
        }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (focus == 0 || chr < 32 || chr == 127) return false;
        if (focus == 1 && sel != null && sel.name.length() < 40) { sel.name += chr; AnimEngine.markDirty(); }
        else if (focus == 2 && sel != null && sel.filter.length() < 60) { sel.filter += chr; AnimEngine.markDirty(); }
        else if (focus == 3 && newEvent.length() < 32) newEvent += chr;
        return true;
    }

    @Override
    public void blur() {
        focus = 0;
        drag = null;
        dragKey = -1;
        closePopup();
        confirmDelete = null;
        AnimEngine.flush(true);
    }
}
