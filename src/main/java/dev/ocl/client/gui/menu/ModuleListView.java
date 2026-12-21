package dev.ocl.client.gui.menu;

import dev.ocl.client.util.Compat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.misc.MenuSoundsModule;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.util.KeyConflicts;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Список функций в две колонки: карточка = название + переключатель.
 * ЛКМ по карточке включает/выключает функцию, ПКМ открывает окно настроек этой функции.
 */
public final class ModuleListView {
    private static final int HEADER = 20, ROW = 22, GAP = 6, PICK_H = 80, BAR_W = 12;
    private static final int HELP_SIZE = 12, HELP_GAP = 4, MODE_ITEM = 16;
    private static final int RESET_SIZE = 16, RESET_SPACE = 20;

    private record Hit(int x, int y, int w, int h, Module module, Setting setting) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record ResetHit(int x, int y, int w, int h, Setting setting) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final List<ResetHit> resetHits = new ArrayList<>();
    private Module detail;
    private NumberSetting dragging;
    private ColorSetting openColor;
    private ModeSetting openMode;
    private int modeAnchorX, modeAnchorY, modeAnchorW;
    private int modeX, modeY, modeW, modeH, modeVisible;
    private final SmoothScroll modeScroll = new SmoothScroll();
    private final float[] hsv = {0f, 1f, 1f};
    private int pickMode; // 0 нет, 1 квадрат, 2 полоса оттенков
    private int pickX, pickY, pickW, pickH;
    private KeybindSetting listeningBind;
    private TextSetting editingText;
    private String bindNote;
    private long bindNoteUntil;
    private final SmoothScroll scroll = new SmoothScroll();
    private int dragX, dragW;
    private int rx, ry, rw, rh;
    private boolean embedded;

    public void reset() {
        detail = null;
        openColor = null;
        openMode = null;
        pickMode = 0;
        scroll.reset();
        embedded = false;
        stopListening();
        stopEditing();
    }

    public boolean inDetail() { return detail != null; }

    /** Открыть окно настроек конкретной функции. */
    public void openDetail(Module m) {
        detail = m;
        openColor = null;
        openMode = null;
        pickMode = 0;
        bindNote = null;
        scroll.reset();
        embedded = false;
        stopListening();
        stopEditing();
    }

    /** Закрыть всплывающий список режимов (если открыт). */
    public void closeDropdown() { openMode = null; }

    public void closeDetail() {
        bindNote = null;
        detail = null;
        openColor = null;
        openMode = null;
        pickMode = 0;
        scroll.reset();
        stopListening();
        stopEditing();
    }

    /** После назначения клавиши показывает, чем она уже занята (клавиша всё равно назначается). */
    private void noteConflict(KeybindSetting kb) {
        bindNote = KeyConflicts.warning(kb.get(), kb);
        bindNoteUntil = System.currentTimeMillis() + 6000;
    }

    private void drawBindNote(DrawContext ctx, TextRenderer tr, int cx, int cy, int cw, int ch) {
        if (bindNote == null) return;
        if (System.currentTimeMillis() > bindNoteUntil) { bindNote = null; return; }
        int h = 14;
        int y = cy + ch - h;
        ctx.fill(cx, y, cx + cw, y + h, 0xE0201A10);
        ctx.fill(cx, y, cx + 2, y + h, 0xFFFFB347);
        ctx.drawText(tr, tr.trimToWidth(bindNote, cw - 12), cx + 7, y + 3, 0xFFFFB347, false);
    }

    public boolean isEditing() { return editingText != null; }

    public void stopEditing() {
        if (editingText != null) editingText.editing = false;
        editingText = null;
    }

    public void stopListening() {
        if (listeningBind != null) listeningBind.listening = false;
        listeningBind = null;
    }

    private int cardHeight(Module m) {
        return HEADER;
    }

    public void render(DrawContext ctx, TextRenderer tr, List<Module> list, int cx, int cy, int cw, int ch,
                       int mx, int my, String emptyText) {
        rx = cx; ry = cy; rw = cw; rh = ch;
        hits.clear();
        resetHits.clear();
        if (detail != null) {
            renderDetail(ctx, tr, cx, cy, cw, ch, mx, my);
            return;
        }
        int colW = (cw - 8) / 2;
        int[] heights = {0, 0};
        // сначала считаем высоту колонок и ограничиваем прокрутку, потом рисуем — без рывка на краях
        for (Module m : list) {
            int col = heights[0] <= heights[1] ? 0 : 1;
            heights[col] += cardHeight(m) + GAP;
        }
        double maxScroll = Math.max(0, Math.max(heights[0], heights[1]) - GAP - ch);
        int offset = (int) scroll.update(maxScroll);
        heights[0] = 0;
        heights[1] = 0;

        ctx.enableScissor(cx, cy, cx + cw, cy + ch);
        for (Module m : list) {
            int col = heights[0] <= heights[1] ? 0 : 1;
            int x = cx + col * (colW + 8);
            int y = cy + heights[col] - offset;
            int h = cardHeight(m);
            drawCard(ctx, tr, m, x, y, colW, h, mx, my);
            heights[col] += h + GAP;
        }
        if (list.isEmpty()) ctx.drawText(tr, emptyText, cx + 4, cy + 8, Theme.TEXT_DIM, false);
        ctx.disableScissor();
    }

    private void drawCard(DrawContext ctx, TextRenderer tr, Module m, int x, int y, int w, int h, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + HEADER && my >= ry && my < ry + rh;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(hov ? Theme.CARD_HI : Theme.CARD));
        int textRight = x + w - 29;
        Module.Status st = m.status();
        if (st != Module.Status.NONE && st.label != null && !st.label.isEmpty()) {
            int bw = tr.getWidth(st.label) + 8;
            int bx = x + w - 29 - bw;
            int by = y + (HEADER - 10) / 2;
            Render2D.round(ctx, bx, by, bw, 10, MenuBackground.panel(st.bg));
            ctx.drawText(tr, st.label, bx + 4, by + 2, st.fg, false);
            textRight = bx - 4;
        }
        String name = tr.trimToWidth(m.name, Math.max(16, textRight - (x + 7)));
        ctx.drawText(tr, name, x + 7, y + 6, m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
        drawToggle(ctx, x + w - 25, y + 6, m.isEnabled());
        hits.add(new Hit(x, y, w, HEADER, m, null));

    }

    private static final int DETAIL_HEAD = 40;

    private int helpX() { return rx + rw - 22 - HELP_GAP - HELP_SIZE; }
    private int helpY() { return ry + 2; }

    private boolean inHelp(int mx, int my) {
        int hx = helpX(), hy = helpY();
        return mx >= hx && mx < hx + HELP_SIZE && my >= hy && my < hy + HELP_SIZE;
    }

    /** Пары подряд идущих булевых настроек рисуются в две колонки. */
    private static boolean canPair(Setting s) {
        return s instanceof BoolSetting;
    }

    private static List<List<Setting>> buildRows(List<Setting> list) {
        List<List<Setting>> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Setting s = list.get(i);
            if (canPair(s) && i + 1 < list.size() && canPair(list.get(i + 1))) {
                rows.add(List.of(s, list.get(i + 1)));
                i++;
            } else {
                rows.add(List.of(s));
            }
        }
        return rows;
    }

    private int rowMaxHeight(List<Setting> row) {
        int h = 0;
        for (Setting s : row) h = Math.max(h, rowHeight(s));
        return h;
    }

    private void setModeAnchor(int x, int y, int w) {
        modeAnchorX = x;
        modeAnchorY = y;
        modeAnchorW = w;
    }

    private void renderDetail(DrawContext ctx, TextRenderer tr, int cx, int cy, int cw, int ch, int mx, int my) {
        Module m = detail;
        boolean backHov = mx >= cx && mx < cx + 58 && my >= cy && my < cy + 16;
        Render2D.round(ctx, cx, cy, 58, 16, MenuBackground.panel(backHov ? Theme.CARD_HI : Theme.CARD));
        ctx.drawText(tr, "‹ Назад", cx + 8, cy + 4, Theme.TEXT, false);
        ctx.drawText(tr, Text.literal(m.name).formatted(net.minecraft.util.Formatting.BOLD), cx + 68, cy + 4,
                m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
        drawToggle(ctx, cx + cw - 22, cy + 4, m.isEnabled());
        boolean helpHov = inHelp(mx, my);
        Render2D.round(ctx, helpX(), helpY(), HELP_SIZE, HELP_SIZE,
                helpHov ? Theme.ACCENT : MenuBackground.panel(Theme.CARD_HI));
        String qm = "?";
        ctx.drawText(tr, qm, helpX() + (HELP_SIZE - tr.getWidth(qm)) / 2, helpY() + 2,
                helpHov ? Theme.TEXT : Theme.TEXT_DIM, false);
        List<OrderedText> lines = tr.wrapLines(Text.literal(m.description), cw - 4);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            ctx.drawText(tr, lines.get(i), cx + 2, cy + 20 + i * 9, 0xFF6E6E78, false);
        }

        List<Setting> list = m.getVisibleSettings();
        int top = cy + DETAIL_HEAD;
        int view = ch - DETAIL_HEAD;
        List<List<Setting>> rows = buildRows(list);
        int total = 0;
        for (List<Setting> row : rows) total += rowMaxHeight(row) + 2;
        int offset = (int) scroll.update(Math.max(0, total - view));
        ctx.enableScissor(cx, top, cx + cw, cy + ch);
        if (list.isEmpty()) ctx.drawText(tr, "У этой функции нет настроек.", cx + 4, top + 6, Theme.TEXT_DIM, false);
        int y = top - offset;
        for (List<Setting> row : rows) {
            int rh = rowMaxHeight(row);
            if (y + rh > top && y < cy + ch) {
                drawRow(ctx, tr, m, row, cx, y, cw, mx, my);
            }
            y += rh + 2;
        }
        ctx.disableScissor();
        drawBindNote(ctx, tr, cx, cy, cw, ch);
        drawModeDropdown(ctx, tr, mx, my);
        drawHelpTooltip(ctx, tr, mx, my);
    }

    /** Рисует только список настроек (без шапки и описания) — для встроенных панелей, например настроек HUD. */
    public void renderEmbedded(DrawContext ctx, TextRenderer tr, Module m, int cx, int cy, int cw, int ch,
                               int mx, int my) {
        renderEmbedded(ctx, tr, m, m.getVisibleSettings(), cx, cy, cw, ch, mx, my);
    }

    /** То же, но с произвольным списком настроек (например, вкладка «Стиль» редактора HUD). */
    public void renderEmbedded(DrawContext ctx, TextRenderer tr, Module m, List<Setting> list,
                               int cx, int cy, int cw, int ch, int mx, int my) {
        rx = cx; ry = cy; rw = cw; rh = ch;
        embedded = true;
        detail = null;
        hits.clear();
        resetHits.clear();
        List<List<Setting>> rows = buildRows(list);
        int total = 0;
        for (List<Setting> row : rows) total += rowMaxHeight(row) + 2;
        int offset = (int) scroll.update(Math.max(0, total - ch));
        ctx.enableScissor(cx, cy, cx + cw, cy + ch);
        if (list.isEmpty()) {
            ctx.drawText(tr, "У этого элемента нет дополнительных настроек.", cx + 4, cy + 6, Theme.TEXT_DIM, false);
        }
        int y = cy - offset;
        for (List<Setting> row : rows) {
            int rh = rowMaxHeight(row);
            if (y + rh > cy && y < cy + ch) drawRow(ctx, tr, m, row, cx, y, cw, mx, my);
            y += rh + 2;
        }
        ctx.disableScissor();
        drawModeDropdown(ctx, tr, mx, my);
    }

    private void drawRow(DrawContext ctx, TextRenderer tr, Module m, List<Setting> row, int cx, int y, int cw,
                         int mx, int my) {
        if (row.size() == 1) {
            Setting s = row.get(0);
            int h = rowHeight(s);
            Render2D.round(ctx, cx, y, cw, h, MenuBackground.panel(s == openMode ? Theme.CARD_HI : Theme.CARD));
            drawSetting(ctx, tr, s, cx, y, cw, mx, my);
            if (s == openColor) drawPalette(ctx, cx, y, cw);
            if (s == openMode) setModeAnchor(cx, y, cw);
            hits.add(new Hit(cx, y, cw, h, m, s));
        } else {
            int gap = 6;
            int cellW = (cw - gap) / 2;
            for (int c = 0; c < row.size(); c++) {
                Setting s = row.get(c);
                int x = cx + c * (cellW + gap);
                int w = c == row.size() - 1 ? cw - (cellW + gap) * c : cellW;
                Render2D.round(ctx, x, y, w, ROW, MenuBackground.panel(Theme.CARD));
                drawSetting(ctx, tr, s, x, y, w, mx, my);
                if (s == openMode) setModeAnchor(x, y, w);
                hits.add(new Hit(x, y, w, ROW, m, s));
            }
        }
    }

    private void drawHelpTooltip(DrawContext ctx, TextRenderer tr, int mx, int my) {
        if (detail == null || !inHelp(mx, my)) return;
        String[][] rows = {
                {"Версия: ", detail.version()},
                {"YG?: ", detail.yg() ? "Да" : "Нет"},
                {"Дата добавления: ", detail.addedDate() + " \u2022 " + detail.version()},
                {"Автор: ", detail.author()}
        };
        int w = 0;
        for (String[] r : rows) w = Math.max(w, tr.getWidth(r[0] + r[1]));
        w += 16;
        int h = rows.length * 10 + 8;
        int tx = helpX() + HELP_SIZE - w;
        tx = Math.max(rx + 2, Math.min(rx + rw - w - 2, tx));
        int ty = helpY() + HELP_SIZE + 4;
        if (ty + h > ry + rh - 2) ty = Math.max(ry + 2, helpY() - h - 4);
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 400f);
        Render2D.round(ctx, tx, ty, w, h, 0xFF101016);
        Render2D.outline(ctx, tx, ty, w, h, 0xFF3A3A55);
        ctx.fill(tx + 1, ty + 3, tx + 3, ty + h - 3, Theme.ACCENT);
        for (int i = 0; i < rows.length; i++) {
            int ly = ty + 5 + i * 10;
            ctx.drawText(tr, rows[i][0], tx + 8, ly, Theme.TEXT_DIM, false);
            ctx.drawText(tr, rows[i][1], tx + 8 + tr.getWidth(rows[i][0]), ly, Theme.TEXT, false);
        }
        Compat.pop(ctx);
    }

    private void computeModeDropdown() {
        if (openMode == null) return;
        int n = openMode.modes.length;
        int w = Math.max(40, Math.min(modeAnchorW, Math.max(40, rw - 4)));
        int x = Math.max(rx + 2, Math.min(rx + rw - w - 2, modeAnchorX));
        int maxRows = Math.max(1, (rh - 12) / MODE_ITEM);
        int vis = Math.max(0, Math.min(n, maxRows));
        int listH = vis * MODE_ITEM + 4;
        int y = modeAnchorY + ROW + 1;
        if (y + listH > ry + rh - 2) {
            int up = modeAnchorY - listH - 2;
            if (up >= ry + 2) y = up;
            else y = Math.max(ry + 2, ry + rh - 2 - listH);
        }
        modeX = x;
        modeY = y;
        modeW = w;
        modeVisible = vis;
        modeH = listH;
        int maxScroll = Math.max(0, n - vis);
        modeScroll.update(maxScroll);
    }

    private boolean inModeDropdown(double mx, double my) {
        return openMode != null && mx >= modeX && mx < modeX + modeW && my >= modeY && my < modeY + modeH;
    }

    private int modeIndexAt(double mx, double my) {
        if (!inModeDropdown(mx, my)) return -1;
        double rel = my - (modeY + 2);
        if (rel < 0) return -1;
        int r = (int) (rel / MODE_ITEM);
        if (r < 0 || r >= modeVisible) return -1;
        int idx = (int) Math.floor(modeScroll.value()) + r;
        if (idx < 0 || idx >= openMode.modes.length) return -1;
        return idx;
    }

    private void drawModeDropdown(DrawContext ctx, TextRenderer tr, int mx, int my) {
        if (openMode == null) return;
        computeModeDropdown();
        ModeSetting md = openMode;
        int n = md.modes.length;
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 300f);
        Render2D.round(ctx, modeX, modeY, modeW, modeH, 0xFF17171C);
        Render2D.outline(ctx, modeX, modeY, modeW, modeH, 0xFF3A3A55);
        int start = (int) Math.floor(modeScroll.value());
        boolean scrollbar = n > modeVisible;
        int textMax = modeW - 16 - (scrollbar ? 5 : 0);
        String cur = md.get();
        for (int r = 0; r < modeVisible; r++) {
            int idx = start + r;
            if (idx >= n) break;
            int iy = modeY + 2 + r * MODE_ITEM;
            boolean hov = mx >= modeX + 2 && mx < modeX + modeW - 2 && my >= iy && my < iy + MODE_ITEM;
            boolean sel = md.modes[idx].equals(cur);
            if (hov) Render2D.round(ctx, modeX + 2, iy, modeW - 4, MODE_ITEM, Theme.CARD_HI);
            if (sel) ctx.fill(modeX + 2, iy + 3, modeX + 4, iy + MODE_ITEM - 3, Theme.ACCENT);
            String label = tr.trimToWidth(md.modes[idx], Math.max(10, textMax));
            ctx.drawText(tr, label, modeX + 8, iy + 4, sel || hov ? Theme.TEXT : 0xFFB4B4BE, false);
        }
        if (scrollbar) {
            int trackY = modeY + 3, trackH = modeH - 6;
            int thumbH = Math.max(8, (int) (trackH * modeVisible / (double) n));
            int thumbY = trackY + (int) ((trackH - thumbH) * modeScroll.fraction());
            ctx.fill(modeX + modeW - 5, trackY, modeX + modeW - 3, trackY + trackH, 0x33FFFFFF);
            ctx.fill(modeX + modeW - 5, thumbY, modeX + modeW - 3, thumbY + thumbH, 0xAAFFFFFF);
        }
        Compat.pop(ctx);
    }

    private void drawToggle(DrawContext ctx, int x, int y, boolean on) {
        Render2D.round(ctx, x, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? x + 10 : x + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
    }

    private void drawSetting(DrawContext ctx, TextRenderer tr, Setting s, int x, int y, int w, int mx, int my) {
        boolean changed = !s.isDefault();
        int right = x + w - 7 - (changed ? RESET_SPACE : 0);
        if (s instanceof BoolSetting b) {
            int maxW = w - 40 - (changed ? RESET_SPACE : 0);
            if (tr.getWidth(s.name) <= maxW) {
                ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            } else {
                List<OrderedText> lines = tr.wrapLines(Text.literal(s.name), maxW);
                for (int i = 0; i < Math.min(2, lines.size()); i++) {
                    ctx.drawText(tr, lines.get(i), x + 7, y + 3 + i * 9, Theme.TEXT_DIM, false);
                }
            }
            drawToggle(ctx, right - 18, y + 6, b.get());
        } else if (s instanceof NumberSetting n) {
            ctx.drawText(tr, s.name, x + 7, y + 3, Theme.TEXT_DIM, false);
            String v = n.step >= 1 ? String.valueOf(n.getInt()) : String.format(Locale.ROOT, n.step >= 0.1 ? "%.1f" : "%.2f", n.get());
            ctx.drawText(tr, v, right - tr.getWidth(v), y + 3, Theme.TEXT, false);
            int bx = x + 7, bw = Math.max(10, w - 14 - (changed ? RESET_SPACE : 0)), by = y + 15;
            ctx.fill(bx, by, bx + bw, by + 3, Theme.OFF);
            int fill = (int) (bw * (n.get() - n.min) / (n.max - n.min));
            ctx.fill(bx, by, bx + fill, by + 3, Theme.ACCENT);
            ctx.fill(bx + fill - 1, by - 1, bx + fill + 1, by + 4, Theme.TEXT);
        } else if (s instanceof ButtonSetting) {
            Render2D.round(ctx, x + 7, y + 3, w - 14, 16, Theme.CARD_HI);
            ctx.drawText(tr, s.name, x + (w - tr.getWidth(s.name)) / 2, y + 7, Theme.TEXT, false);
        } else if (s instanceof KeybindSetting kb) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            // клавиша рисуется на фоне-клавише (keycap)
            String v = "[" + kb.displayName() + "]";
            int maxText = Math.max(16, right - (x + 7) - 14);
            String shown = tr.trimToWidth(v, maxText);
            int boxW = tr.getWidth(shown) + 8, boxH = 14;
            int bx = right - boxW, by = y + 4;
            Render2D.round(ctx, bx, by, boxW, boxH,
                    kb.listening ? Theme.ACCENT : MenuBackground.panel(Theme.CARD_HI));
            if (!kb.listening) Render2D.outline(ctx, bx, by, boxW, boxH, 0xFF3A3A55);
            ctx.drawText(tr, shown, bx + 4, by + 3, kb.listening ? Theme.TEXT : Theme.ACCENT, false);
        } else if (s instanceof TextSetting ts) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            int bw = Math.max(70, w / 2), bx = right - bw;
            ctx.fill(bx, y + 3, bx + bw, y + 19, ts.editing ? Theme.ACCENT : 0xFF000000);
            ctx.fill(bx + 1, y + 4, bx + bw - 1, y + 18, Theme.OFF);
            String shown = ts.get();
            boolean caret = ts.editing && (System.currentTimeMillis() / 500) % 2 == 0;
            if (caret) shown += "_";
            while (shown.length() > 1 && tr.getWidth(shown) > bw - 8) shown = shown.substring(1);
            ctx.drawText(tr, shown, bx + 4, y + 7, ts.editing ? Theme.TEXT : Theme.ACCENT, false);
        } else if (s instanceof ModeSetting md) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            ctx.drawText(tr, md.get(), right - tr.getWidth(md.get()), y + 7, Theme.ACCENT, false);
        } else if (s instanceof ColorSetting cs) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            String hex = String.format(Locale.ROOT, "#%06X", cs.get());
            ctx.drawText(tr, hex, right - 26 - 6 - tr.getWidth(hex), y + 7, 0xFF6E6E78, false);
            ctx.fill(right - 26, y + 4, right, y + 18, s == openColor ? Theme.ACCENT : 0xFF000000);
            ctx.fill(right - 25, y + 5, right - 1, y + 17, 0xFF000000 | cs.get());
        }
        if (changed) {
            int bx = x + w - 7 - RESET_SIZE;
            int by = y + (ROW - RESET_SIZE) / 2;
            boolean hov = mx >= bx && mx < bx + RESET_SIZE && my >= by && my < by + RESET_SIZE;
            if (hov) Render2D.round(ctx, bx, by, RESET_SIZE, RESET_SIZE, MenuBackground.panel(Theme.CARD_HI));
            Icons.draw(ctx, "reset", bx, by, RESET_SIZE, hov ? Theme.TEXT : Theme.ACCENT);
            resetHits.add(new ResetHit(bx, by, RESET_SIZE, RESET_SIZE, s));
        }
    }

    private int rowHeight(Setting s) { return ROW + (s == openColor ? PICK_H + 8 : 0); }

    private void drawPalette(DrawContext ctx, int x, int y, int w) {
        pickX = x + 7;
        pickY = y + ROW + 2;
        pickW = w - 14 - BAR_W - 6;
        pickH = PICK_H;
        // квадрат: насыщенность слева→направо, яркость сверху→вниз
        for (int i = 0; i < pickW; i += 2) {
            float sat = i / (float) Math.max(1, pickW - 1);
            int top = 0xFF000000 | (MathHelper.hsvToRgb(hsv[0], sat, 1f) & 0xFFFFFF);
            ctx.fillGradient(pickX + i, pickY, Math.min(pickX + pickW, pickX + i + 2), pickY + pickH, top, 0xFF000000);
        }
        int mx = pickX + Math.round(hsv[1] * (pickW - 1));
        int my = pickY + Math.round((1f - hsv[2]) * (pickH - 1));
        ctx.fill(mx - 3, my - 3, mx + 4, my + 4, 0xFF000000);
        ctx.fill(mx - 2, my - 2, mx + 3, my + 3, 0xFFFFFFFF);
        ctx.fill(mx - 1, my - 1, mx + 2, my + 2, 0xFF000000 | cur());
        // полоса оттенков
        int bx = pickX + pickW + 6;
        for (int i = 0; i < 6; i++) {
            int y1 = pickY + i * pickH / 6, y2 = pickY + (i + 1) * pickH / 6;
            int c1 = 0xFF000000 | (MathHelper.hsvToRgb(i / 6f, 1f, 1f) & 0xFFFFFF);
            int c2 = 0xFF000000 | (MathHelper.hsvToRgb((i + 1) / 6f, 1f, 1f) & 0xFFFFFF);
            ctx.fillGradient(bx, y1, bx + BAR_W, y2, c1, c2);
        }
        int hy = pickY + Math.round(hsv[0] * (pickH - 1));
        ctx.fill(bx - 2, hy - 1, bx + BAR_W + 2, hy + 2, 0xFF000000);
        ctx.fill(bx - 1, hy, bx + BAR_W + 1, hy + 1, 0xFFFFFFFF);
    }

    private int cur() { return MathHelper.hsvToRgb(hsv[0], hsv[1], hsv[2]) & 0xFFFFFF; }

    private static float[] toHsv(int rgb) {
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        float h = 0;
        if (d > 0) {
            if (max == r) h = ((g - b) / d) % 6f;
            else if (max == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            h /= 6f;
            if (h < 0) h += 1f;
        }
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }

    private void applyPick(double mx, double my) {
        if (openColor == null) return;
        if (pickMode == 1) {
            hsv[1] = (float) Math.max(0, Math.min(1, (mx - pickX) / Math.max(1, pickW - 1)));
            hsv[2] = 1f - (float) Math.max(0, Math.min(1, (my - pickY) / Math.max(1, pickH - 1)));
        } else if (pickMode == 2) {
            hsv[0] = (float) Math.max(0, Math.min(0.999, (my - pickY) / Math.max(1, pickH - 1)));
        } else return;
        openColor.set(cur());
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (listeningBind != null) {
            if (button >= 2) {
                listeningBind.set(KeybindSetting.MOUSE_BASE + button);
                noteConflict(listeningBind);
                stopListening();
                return true;
            }
            stopListening();
        }
        if (editingText != null) stopEditing();
        if (mx < rx || mx >= rx + rw || my < ry || my >= ry + rh) return false;
        ModeSetting justClosed = null;
        if (openMode != null) {
            computeModeDropdown();
            if (inModeDropdown(mx, my)) {
                if (button == 0) {
                    int idx = modeIndexAt(mx, my);
                    if (idx >= 0) {
                        MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                        openMode.set(openMode.modes[idx]);
                    }
                }
                openMode = null;
                return true;
            }
            justClosed = openMode;
            openMode = null;
        }
        if (embedded && button != 0) return true;
        if (detail != null) {
            if (my < ry + DETAIL_HEAD) {
                if (inHelp((int) mx, (int) my)) return true;
                if (button == 0 && mx < rx + 58 && my < ry + 16) closeDetail();
                else if (button == 0 && mx >= rx + rw - 24 && my < ry + 16) toggle(detail);
                else if (button == 1) closeDetail();
                return true;
            }
            if (button != 0) {
                closeDetail();
                return true;
            }
        }
        for (ResetHit rh : resetHits) {
            if (!rh.in(mx, my)) continue;
            if (button == 0) resetSetting(rh.setting);
            return true;
        }
        for (Hit h : hits) {
            if (!h.in(mx, my)) continue;
            if (h.setting == null) {
                if (button == 0) toggle(h.module);
                else if (button == 1) {
                    MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                    detail = h.module;
                    scroll.reset();
                }
            } else if (h.setting instanceof BoolSetting b) {
                MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                b.toggle();
            } else if (h.setting instanceof KeybindSetting kb) {
                kb.listening = true;
                listeningBind = kb;
            } else if (h.setting instanceof TextSetting ts) {
                ts.editing = true;
                editingText = ts;
            } else if (h.setting instanceof ButtonSetting bt) {
                MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                bt.action.run();
            } else if (h.setting instanceof ModeSetting md) {
                if (md == justClosed) return true;
                MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                openColor = null;
                openMode = md;
                setModeAnchor(h.x, h.y, h.w);
                modeScroll.reset();
                computeModeDropdown();
            } else if (h.setting instanceof ColorSetting cs) {
                if (cs == openColor && my >= h.y + ROW) {
                    int bx = pickX + pickW + 6;
                    if (mx >= bx - 2) pickMode = 2;
                    else if (mx >= pickX - 2) pickMode = 1;
                    applyPick(mx, my);
                } else if (button == 0) {
                    if (cs == openColor) openColor = null;
                    else {
                        openColor = cs;
                        float[] v = toHsv(cs.get());
                        hsv[0] = v[0]; hsv[1] = v[1]; hsv[2] = v[2];
                    }
                }
            } else if (h.setting instanceof NumberSetting n) {
                dragging = n;
                dragX = h.x + 7;
                dragW = h.w - 14;
                updateSlider(mx);
            }
            return true;
        }
        return false;
    }

    private void resetSetting(Setting s) {
        if (s == null || s.isDefault()) return;
        s.reset();
        if (s == openMode) openMode = null;
        if (s == openColor && s instanceof ColorSetting cs) {
            float[] v = toHsv(cs.get());
            hsv[0] = v[0]; hsv[1] = v[1]; hsv[2] = v[2];
        }
        if (s == editingText) stopEditing();
        if (s == listeningBind) stopListening();
        MenuSoundsModule.fire(MenuSounds.Action.CLICK);
    }

    private static void toggle(Module m) {
        m.toggle();
        MenuSoundsModule.fire(m.isEnabled() ? MenuSounds.Action.ENABLE : MenuSounds.Action.DISABLE);
    }

    private void updateSlider(double mx) {
        if (dragging == null) return;
        double t = Math.max(0, Math.min(1, (mx - dragX) / dragW));
        dragging.set(dragging.min + t * (dragging.max - dragging.min));
    }

    public boolean mouseDragged(double mx, double my) {
        if (pickMode != 0) { applyPick(mx, my); return true; }
        if (dragging != null) { updateSlider(mx); return true; }
        return false;
    }

    public void mouseReleased() {
        dragging = null;
        pickMode = 0;
    }

    public void scroll(double vertical) {
        if (openMode != null) {
            computeModeDropdown();
            int max = Math.max(0, openMode.modes.length - modeVisible);
            if (max > 0) modeScroll.scrollBy(-vertical);
            return;
        }
        scroll.scrollBy(-vertical * 20);
    }

    /** Назначение клавиши для KeybindSetting. true — клавиша поглощена. */
    public boolean keyPressed(int keyCode) {
        if (openMode != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            openMode = null;
            return true;
        }
        if (editingText != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                stopEditing();
            } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                String v = editingText.get();
                if (!v.isEmpty()) editingText.set(v.substring(0, v.length() - 1));
            } else if (keyCode == GLFW.GLFW_KEY_V && Compat.ctrlDown()) {
                String clip = net.minecraft.client.MinecraftClient.getInstance().keyboard.getClipboard();
                if (clip != null) editingText.set(editingText.get() + clip.replaceAll("[\\r\\n]", ""));
            }
            return true;
        }
        if (listeningBind == null) return false;
        // ESC (как и Backspace/Delete) освобождает клавишу
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) {
            listeningBind.set(KeybindSetting.NONE);
        } else {
            listeningBind.set(keyCode);
        }
        noteConflict(listeningBind);
        stopListening();
        return true;
    }

    /** Ввод символов в текстовую настройку. true — символ поглощён. */
    public boolean charTyped(char chr) {
        if (editingText == null) return false;
        if (chr >= 32 && chr != 127) editingText.set(editingText.get() + chr);
        return true;
    }
}
