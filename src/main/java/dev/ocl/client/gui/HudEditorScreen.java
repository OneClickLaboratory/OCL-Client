package dev.ocl.client.gui;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.gui.menu.ModuleListView;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Редактор HUD: тяни любой блок мышью. ПКМ — контекстное меню элемента
 * (настройки HUD, скрыть, сбросить позицию).
 * Кнопка «Добавить HUD» открывает окно со списком всех HUD-элементов.
 */
public class HudEditorScreen extends OclScreen {
    private static final int PW = 440, PH = 50;
    private static final int MPW = 440, MPH = 300;
    private static final int SPW = 400, SPH = 320;
    private static final int TAB_H = 15, CARD_H = 42, CARD_GAP = 6, GRID_COLS = 2;
    private static final int CTX_HEAD = 20, CTX_ITEM_H = 17;

    private record CardHit(int x, int y, int w, int h, Module module) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record TabHit(int x, int y, int w, int h, Tab tab) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record ContextHit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record ContextEntry(String label, Runnable action) {}

    private record Tab(String title, Category category, boolean all, boolean onScreen) {}

    private final List<CardHit> cardHits = new ArrayList<>();
    private final List<TabHit> tabHits = new ArrayList<>();
    private final List<ContextHit> contextHits = new ArrayList<>();

    private Module dragging;
    private double fx, fy;
    private Module highlight;
    private long highlightUntil;
    private Module contextModule;
    private int contextX, contextY;

    private Module settingsModule;
    private boolean scaleDragging;
    private final ModuleListView settingsView = new ModuleListView();

    private boolean addOpen;
    private boolean searching;
    private String search = "";
    private Tab tab = new Tab("Все", null, true, false);
    private double gridScroll;
    private int gridContentHeight;

    public HudEditorScreen() { super(Text.literal("Редактор HUD")); }

    @Override public boolean shouldPause() { return false; }
    @Override public void removed() { ConfigManager.save(); }

    private List<Module> movable() {
        List<Module> r = new ArrayList<>();
        for (Module m : ModuleManager.all()) {
            if (m.isEnabled() && m.isMovable() && m.hudBounds() != null) r.add(m);
        }
        return r;
    }

    private List<Module> allHud() {
        List<Module> r = new ArrayList<>();
        for (Module m : ModuleManager.all()) {
            if (m.isMovable() && m.hudBounds() != null) r.add(m);
        }
        return r;
    }

    private List<Tab> tabs(List<Module> all) {
        List<Tab> r = new ArrayList<>();
        r.add(new Tab("Все", null, true, false));
        r.add(new Tab("На экране", null, false, true));
        for (Category c : Category.values()) {
            for (Module m : all) {
                if (m.category == c) {
                    r.add(new Tab(c.title, c, false, false));
                    break;
                }
            }
        }
        return r;
    }

    private int countFor(Tab t, List<Module> all) {
        int n = 0;
        for (Module m : all) {
            if (t.all || (t.onScreen && m.isEnabled()) || (t.category != null && m.category == t.category)) n++;
        }
        return n;
    }

    private List<Module> filtered(List<Module> all) {
        String q = search.trim().toLowerCase(Locale.ROOT);
        List<Module> r = new ArrayList<>();
        for (Module m : all) {
            if (tab.onScreen && !m.isEnabled()) continue;
            if (tab.category != null && m.category != tab.category) continue;
            if (!q.isEmpty()) {
                String hay = (m.name + " " + m.description + " " + m.category.title).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            r.add(m);
        }
        return r;
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int[] rect(Module m) {
        int[] b = m.hudBounds();
        float s = m.hudScaleFactor();
        return new int[]{b[0] + m.hudOffX(), b[1] + m.hudOffY(),
                Math.max(1, Math.round(b[2] * s)), Math.max(1, Math.round(b[3] * s))};
    }

    private static boolean in(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // ---------- геометрия окна редактора и окна добавления ----------

    private int panelW() { return Math.min(PW, width - 16); }
    private int panelX() { return (width - panelW()) / 2; }
    private int panelY() { return (height - PH) / 2; }

    private int modalW() { return Math.min(MPW, width - 16); }
    private int modalH() { return Math.min(MPH, height - 16); }
    private int modalX() { return (width - modalW()) / 2; }
    private int modalY() { return (height - modalH()) / 2; }
    private int sideW() { return Math.min(110, modalW() / 3); }
    private int bodyTop() { return modalY() + 48; }
    private int bodyBottom() { return modalY() + modalH() - 18; }
    private int gridX() { return modalX() + 10 + sideW() + 8; }
    private int gridW() { return modalX() + modalW() - 10 - gridX(); }

    private int setW() { return Math.min(SPW, width - 16); }
    private int setH() { return Math.min(SPH, height - 16); }
    private int setX() { return (width - setW()) / 2; }
    private int setY() { return (height - setH()) / 2; }
    private int scaleRowX() { return setX() + 12; }
    private int scaleRowY() { return setY() + 34; }
    private int scaleRowW() { return setW() - 24; }
    private int scaleTrackX() { return scaleRowX() + 72; }
    private int scaleTrackY() { return scaleRowY() + 10; }
    private int scaleTrackW() { return Math.max(30, scaleRowW() - 72 - 50); }
    private int settingsX() { return setX() + 12; }
    private int settingsY() { return setY() + 77; }
    private int settingsW() { return setW() - 24; }
    private int settingsH() { return Math.max(30, setH() - 87); }

    private static int contentHeight(int count) {
        int rows = (count + GRID_COLS - 1) / GRID_COLS;
        return rows <= 0 ? 0 : rows * (CARD_H + CARD_GAP) - CARD_GAP;
    }

    // ================================================================ отрисовка

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0x50000000);

        long now = System.currentTimeMillis();
        for (Module m : movable()) {
            int[] r = rect(m);
            boolean hov = in(r, mx, my) || m == dragging;
            boolean hl = (m == highlight && now < highlightUntil) || m == contextModule;
            int col = m == dragging || hl ? Theme.ACCENT : (hov ? 0xFFFFFFFF : 0x904C8DFF);
            ctx.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1], col);
            ctx.fill(r[0] - 1, r[1] + r[3], r[0] + r[2] + 1, r[1] + r[3] + 1, col);
            ctx.fill(r[0] - 1, r[1], r[0], r[1] + r[3], col);
            ctx.fill(r[0] + r[2], r[1], r[0] + r[2] + 1, r[1] + r[3], col);
            if (hov || hl) ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], hl ? 0x504C8DFF : 0x304C8DFF);
            int ly = r[1] >= 12 ? r[1] - 11 : r[1] + r[3] + 3;
            ctx.drawText(textRenderer, m.name, r[0], ly, hov || hl ? Theme.TEXT : Theme.TEXT_DIM, true);
        }

        drawToolbar(ctx, mx, my);
        if (addOpen) drawAddDialog(ctx, mx, my);
        else if (settingsModule != null) drawHudSettings(ctx, mx, my);
        else drawContextMenu(ctx, mx, my);
    }

    private void drawToolbar(DrawContext ctx, int mx, int my) {
        int pw = panelW(), px = panelX(), py = panelY();
        // непрозрачный фон: под панелью не должно просвечивать названия HUD-блоков
        Render2D.round(ctx, px, py, pw, PH, 0xFF141418);
        Render2D.outline(ctx, px, py, pw, PH, 0xFF34343E);
        ctx.drawCenteredTextWithShadow(textRenderer, "Редактор HUD", width / 2, py + 5, Theme.TEXT);
        ctx.drawCenteredTextWithShadow(textRenderer, "ЛКМ — перетащить  |  ПКМ — меню  |  Esc — готово",
                width / 2, py + 17, Theme.TEXT_DIM);
        button(ctx, px + 10, py + 30, 104, "Сбросить всё", mx, my, false);
        int addW = 124, addX = px + (pw - addW) / 2;
        button(ctx, addX, py + 30, addW, "+ Добавить HUD", mx, my, true);
        button(ctx, px + pw - 114, py + 30, 104, "Готово", mx, my, false);
    }

    private void button(DrawContext ctx, int x, int y, int w, String t, int mx, int my, boolean accent) {
        boolean hov = inRect(mx, my, x, y, w, 14);
        Render2D.round(ctx, x, y, w, 14, accent ? (hov ? 0xFF6AA2FF : Theme.ACCENT) : (hov ? Theme.ACCENT : Theme.CARD_HI));
        ctx.drawCenteredTextWithShadow(textRenderer, t, x + w / 2, y + 3, Theme.TEXT);
    }

    private void drawAddDialog(DrawContext ctx, int mx, int my) {
        int px = modalX(), py = modalY(), pw = modalW(), ph = modalH();
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 320f);
        ctx.fill(0, 0, width, height, 0x66000000);
        Render2D.round(ctx, px, py, pw, ph, 0xFF141419);
        Render2D.outline(ctx, px, py, pw, ph, 0xFF34343E);
        tabHits.clear();
        cardHits.clear();

        ctx.drawText(textRenderer, Text.literal("Добавить HUD").formatted(Formatting.BOLD), px + 12, py + 9, Theme.TEXT, false);
        boolean closeHov = inRect(mx, my, px + pw - 24, py + 6, 14, 14);
        Render2D.round(ctx, px + pw - 24, py + 6, 14, 14, closeHov ? Theme.ACCENT : Theme.CARD_HI);
        String xGlyph = "×";
        ctx.drawText(textRenderer, xGlyph, px + pw - 24 + (14 - textRenderer.getWidth(xGlyph)) / 2, py + 9, Theme.TEXT, false);

        // поле поиска
        int sx = px + 10, sy = py + 25, sw = pw - 20, sh = 18;
        boolean shov = inRect(mx, my, sx, sy, sw, sh);
        Render2D.round(ctx, sx, sy, sw, sh, searching ? Theme.CARD_HI : shov ? 0xFF202027 : Theme.CARD);
        boolean empty = search.isEmpty() && !searching;
        Icons.draw(ctx, "search", sx + 3, sy + 1, 16, empty ? Theme.TEXT_DIM : Theme.TEXT);
        String shown = empty ? "Поиск HUD..." : search + (searching && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
        ctx.enableScissor(sx + 22, sy, sx + sw - 3, sy + sh);
        int textW = textRenderer.getWidth(shown);
        int textX = textW > sw - 26 ? sx + sw - 4 - textW : sx + 23;
        ctx.drawText(textRenderer, shown, textX, sy + 5, empty ? Theme.TEXT_DIM : Theme.TEXT, false);
        ctx.disableScissor();

        List<Module> all = allHud();
        List<Tab> tabs = tabs(all);
        List<Module> items = filtered(all);

        // вкладки-фильтры слева
        int top = bodyTop(), bottom = bodyBottom();
        int sideX = px + 10, sideW = sideW();
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            int ty = top + i * (TAB_H + 1);
            if (ty + TAB_H > bottom) break;
            boolean sel = t.equals(tab);
            boolean hov = inRect(mx, my, sideX, ty, sideW, TAB_H);
            if (sel) Render2D.round(ctx, sideX, ty, sideW, TAB_H, Theme.CARD_HI);
            else if (hov) Render2D.round(ctx, sideX, ty, sideW, TAB_H, 0x14FFFFFF);
            if (sel) ctx.fill(sideX, ty + 3, sideX + 2, ty + TAB_H - 3, Theme.ACCENT);
            String label = textRenderer.trimToWidth(t.title, sideW - 30);
            ctx.drawText(textRenderer, label, sideX + 8, ty + 4, sel ? Theme.TEXT : 0xFFB4B4BE, false);
            String cnt = String.valueOf(countFor(t, all));
            ctx.drawText(textRenderer, cnt, sideX + sideW - 7 - textRenderer.getWidth(cnt), ty + 4,
                    sel ? Theme.TEXT_DIM : 0xFF6E6E78, false);
            tabHits.add(new TabHit(sideX, ty, sideW, TAB_H, t));
        }

        // сетка карточек HUD
        int gx = gridX(), gy = top, gw = gridW(), gh = bottom - top;
        gridContentHeight = contentHeight(items.size());
        double maxScroll = Math.max(0, gridContentHeight - gh);
        gridScroll = Math.max(0, Math.min(maxScroll, gridScroll));

        int cardW = (gw - CARD_GAP * (GRID_COLS - 1)) / GRID_COLS;
        boolean inGrid = mx >= gx && mx < gx + gw && my >= gy && my < gy + gh;
        ctx.enableScissor(gx, gy, gx + gw, gy + gh);
        if (items.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Ничего не найдено", gx + gw / 2, gy + gh / 2 - 4, Theme.TEXT_DIM);
        }
        int offset = (int) gridScroll;
        for (int i = 0; i < items.size(); i++) {
            Module m = items.get(i);
            int col = i % GRID_COLS, row = i / GRID_COLS;
            int cx = gx + col * (cardW + CARD_GAP);
            int cy = gy + row * (CARD_H + CARD_GAP) - offset;
            if (cy + CARD_H <= gy || cy >= gy + gh) continue;
            boolean hov = inGrid && mx >= cx && mx < cx + cardW && my >= cy && my < cy + CARD_H;
            drawHudCard(ctx, m, cx, cy, cardW, hov);
            cardHits.add(new CardHit(cx, cy, cardW, CARD_H, m));
        }
        ctx.disableScissor();

        if (maxScroll > 0) {
            int sbX = gx + gw + 3;
            int trackY = gy, trackH = gh;
            int thumbH = Math.max(14, (int) (trackH * gh / (double) gridContentHeight));
            int thumbY = trackY + (int) ((trackH - thumbH) * (gridScroll / maxScroll));
            ctx.fill(sbX, trackY, sbX + 3, trackY + trackH, 0x22FFFFFF);
            ctx.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xAAFFFFFF);
        }

        ctx.drawText(textRenderer, "Нажми на HUD, чтобы добавить его на экран", px + 12, py + ph - 13, Theme.TEXT_DIM, false);
        String counter = items.size() + " / " + all.size();
        ctx.drawText(textRenderer, counter, px + pw - 12 - textRenderer.getWidth(counter), py + ph - 13, Theme.TEXT_DIM, false);
        Compat.pop(ctx);
    }

    private void drawHudCard(DrawContext ctx, Module m, int x, int y, int w, boolean hov) {
        boolean onScreen = m.isEnabled();
        int bg = onScreen ? 0xFF17171B : hov ? Theme.CARD_HI : Theme.CARD;
        Render2D.round(ctx, x, y, w, CARD_H, bg);
        if (hov) Render2D.outline(ctx, x, y, w, CARD_H, onScreen ? 0x804C8DFF : Theme.ACCENT);
        boolean plus = hov && !onScreen;
        int nameW = w - 14 - (plus ? 12 : 0);
        String name = textRenderer.trimToWidth(m.name, Math.max(10, nameW));
        ctx.drawText(textRenderer, name, x + 7, y + 6, onScreen ? 0xFF686872 : Theme.TEXT, false);
        if (plus) {
            String p = "+";
            ctx.drawText(textRenderer, p, x + w - 7 - textRenderer.getWidth(p), y + 6, Theme.ACCENT, false);
        }
        String desc = textRenderer.trimToWidth(m.description, w - 14);
        ctx.drawText(textRenderer, desc, x + 7, y + 17, onScreen ? 0xFF52525A : 0xFF8A8A94, false);
        int bottomColor = onScreen ? 0xFF565660 : 0xFF6E6E78;
        if (onScreen) {
            String tag = "на экране";
            int tagW = textRenderer.getWidth(tag);
            ctx.drawText(textRenderer, tag, x + w - 7 - tagW, y + 28, 0xFF3DDC5A, false);
            String cat = textRenderer.trimToWidth(m.category.title, Math.max(10, w - 14 - tagW - 6));
            ctx.drawText(textRenderer, cat, x + 7, y + 28, bottomColor, false);
        } else {
            ctx.drawText(textRenderer, m.category.title, x + 7, y + 28, bottomColor, false);
        }
    }

    // ================================================================ контекстное меню

    private void openContext(Module m, double mx, double my) {
        contextModule = m;
        contextX = (int) Math.round(mx);
        contextY = (int) Math.round(my);
        dragging = null;
    }

    private void openHudSettings(Module m) {
        contextModule = null;
        contextHits.clear();
        addOpen = false;
        settingsModule = m;
        scaleDragging = false;
        settingsView.reset();
    }

    private void closeHudSettings() {
        settingsModule = null;
        scaleDragging = false;
        settingsView.reset();
        ConfigManager.save();
    }

    private void applyScale(double mx) {
        if (settingsModule == null) return;
        double t = Math.max(0, Math.min(1, (mx - scaleTrackX()) / Math.max(1, scaleTrackW())));
        int percent = (int) Math.round((50 + t * 150) / 5.0) * 5;
        settingsModule.setHudScale(percent);
    }

    private void drawHudSettings(DrawContext ctx, int mx, int my) {
        Module m = settingsModule;
        if (m == null) return;
        int px = setX(), py = setY(), pw = setW(), ph = setH();
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 320f);
        ctx.fill(0, 0, width, height, 0x66000000);
        Render2D.round(ctx, px, py, pw, ph, 0xFF141419);
        Render2D.outline(ctx, px, py, pw, ph, 0xFF34343E);

        ctx.drawText(textRenderer, Text.literal("Настройки HUD").formatted(Formatting.BOLD), px + 12, py + 8, Theme.TEXT, false);
        String sub = m.name + " \u2022 " + m.category.title;
        ctx.drawText(textRenderer, textRenderer.trimToWidth(sub, pw - 60), px + 12, py + 20, Theme.TEXT_DIM, false);
        boolean closeHov = inRect(mx, my, px + pw - 24, py + 6, 14, 14);
        Render2D.round(ctx, px + pw - 24, py + 6, 14, 14, closeHov ? Theme.ACCENT : Theme.CARD_HI);
        String xGlyph = "×";
        ctx.drawText(textRenderer, xGlyph, px + pw - 24 + (14 - textRenderer.getWidth(xGlyph)) / 2, py + 9, Theme.TEXT, false);

        // Масштаб элемента
        int rx = scaleRowX(), ry = scaleRowY(), rw = scaleRowW();
        Render2D.round(ctx, rx, ry, rw, 24, Theme.CARD);
        ctx.drawText(textRenderer, "Масштаб", rx + 8, ry + 8, Theme.TEXT_DIM, false);
        int tx = scaleTrackX(), ty = scaleTrackY(), tw = scaleTrackW();
        ctx.fill(tx, ty, tx + tw, ty + 4, Theme.OFF);
        int percent = m.hudScalePercent();
        int fill = (int) ((percent - 50) / 150.0 * tw);
        ctx.fill(tx, ty, tx + fill, ty + 4, Theme.ACCENT);
        ctx.fill(tx + fill - 1, ty - 2, tx + fill + 1, ty + 6, Theme.TEXT);
        String val = percent + "%";
        ctx.drawText(textRenderer, val, rx + rw - 8 - textRenderer.getWidth(val), ry + 8, Theme.TEXT, false);

        ctx.drawText(textRenderer, "Параметры элемента", px + 12, py + 65, Theme.TEXT_DIM, false);
        settingsView.renderEmbedded(ctx, textRenderer, m, settingsX(), settingsY(), settingsW(), settingsH(), mx, my);
        Compat.pop(ctx);
    }

    private List<ContextEntry> contextEntries(Module m) {
        List<ContextEntry> entries = new ArrayList<>();
        entries.add(new ContextEntry("Настройки", () -> openHudSettings(m)));
        entries.add(new ContextEntry("Скрыть", () -> {
            m.setEnabled(false);
            ConfigManager.save();
        }));
        entries.add(null);
        entries.add(new ContextEntry("Сбросить позицию", () -> {
            m.setHudOffset(0, 0);
            ConfigManager.save();
        }));
        return entries;
    }

    private void drawContextMenu(DrawContext ctx, int mx, int my) {
        contextHits.clear();
        Module m = contextModule;
        if (m == null) return;
        List<ContextEntry> entries = contextEntries(m);
        int w = 152;
        int bodyH = 0;
        for (ContextEntry e : entries) {
            if (e == null) bodyH += 7;
            else {
                bodyH += CTX_ITEM_H;
                w = Math.max(w, textRenderer.getWidth(e.label) + 30);
            }
        }
        int h = CTX_HEAD + bodyH + 8;
        int x = Math.max(4, Math.min(contextX, width - w - 4));
        int y = Math.max(4, Math.min(contextY, height - h - 4));
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 350f);
        Render2D.round(ctx, x, y, w, h, 0xFF141419);
        Render2D.outline(ctx, x, y, w, h, 0xFF34343E);
        String title = textRenderer.trimToWidth(m.name, w - 20);
        ctx.drawText(textRenderer, title, x + 10, y + 7, Theme.TEXT_DIM, false);
        ctx.fill(x + 6, y + CTX_HEAD - 2, x + w - 6, y + CTX_HEAD - 1, 0x22FFFFFF);
        int iy = y + CTX_HEAD + 2;
        for (ContextEntry e : entries) {
            if (e == null) {
                iy += 7;
                continue;
            }
            boolean hov = mx >= x + 4 && mx < x + w - 4 && my >= iy && my < iy + CTX_ITEM_H;
            if (hov) {
                Render2D.round(ctx, x + 4, iy, w - 8, CTX_ITEM_H, Theme.CARD_HI);
                ctx.fill(x + 4, iy + 4, x + 6, iy + CTX_ITEM_H - 4, Theme.ACCENT);
            }
            ctx.drawText(textRenderer, e.label, x + 12, iy + 5, hov ? Theme.TEXT : 0xFFD0D0D8, false);
            contextHits.add(new ContextHit(x + 4, iy, w - 8, CTX_ITEM_H, e.action));
            iy += CTX_ITEM_H;
        }
        Compat.pop(ctx);
    }

    // ================================================================ ввод

    private void openAdd() {
        addOpen = true;
        searching = true;
        search = "";
        tab = new Tab("Все", null, true, false);
        gridScroll = 0;
        dragging = null;
        contextModule = null;
        contextHits.clear();
        settingsModule = null;
        scaleDragging = false;
        settingsView.reset();
    }

    private void handleSettingsClick(double mx, double my, int button) {
        int px = setX(), py = setY(), pw = setW(), ph = setH();
        if (button == 0 && inRect(mx, my, px + pw - 24, py + 6, 14, 14)) {
            closeHudSettings();
            return;
        }
        if (!inRect(mx, my, px, py, pw, ph)) {
            closeHudSettings();
            return;
        }
        if (button != 0) return;
        int tx = scaleTrackX(), ty = scaleTrackY(), tw = scaleTrackW();
        if (mx >= tx - 3 && mx <= tx + tw + 3 && my >= ty - 5 && my <= ty + 9) {
            settingsView.closeDropdown();
            settingsView.stopEditing();
            applyScale(mx);
            scaleDragging = true;
            return;
        }
        if (inRect(mx, my, settingsX(), settingsY(), settingsW(), settingsH())) {
            settingsView.mouseClicked(mx, my, button);
            return;
        }
        settingsView.closeDropdown();
        settingsView.stopEditing();
    }

    private void handleAddClick(double mx, double my, int button) {
        int px = modalX(), py = modalY(), pw = modalW(), ph = modalH();
        if (button == 0 && inRect(mx, my, px + pw - 24, py + 6, 14, 14)) {
            addOpen = false;
            searching = false;
            return;
        }
        if (button == 0 && inRect(mx, my, px + 10, py + 25, pw - 20, 18)) {
            searching = true;
            return;
        }
        searching = false;
        if (!inRect(mx, my, px, py, pw, ph)) {
            addOpen = false;
            return;
        }
        if (button != 0) return;
        for (TabHit h : tabHits) {
            if (!h.in(mx, my)) continue;
            tab = h.tab;
            gridScroll = 0;
            return;
        }
        int gy = bodyTop(), gh = bodyBottom() - gy;
        if (my < gy || my >= gy + gh) return;
        for (CardHit h : cardHits) {
            if (!h.in(mx, my)) continue;
            Module m = h.module;
            if (!m.isEnabled()) {
                m.setEnabled(true);
                ConfigManager.save();
            }
            highlight = m;
            highlightUntil = System.currentTimeMillis() + 2500;
            addOpen = false;
            searching = false;
            return;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (addOpen) {
            handleAddClick(mx, my, button);
            return true;
        }
        if (settingsModule != null) {
            handleSettingsClick(mx, my, button);
            return true;
        }
        if (contextModule != null) {
            for (ContextHit h : contextHits) {
                if (!h.in(mx, my)) continue;
                if (button == 0) {
                    Runnable action = h.action;
                    contextModule = null;
                    action.run();
                } else {
                    contextModule = null;
                }
                return true;
            }
            contextModule = null;
            if (button != 1) return true;
        }
        int pw = panelW(), px = panelX(), py = panelY();
        int addW = 124, addX = px + (pw - addW) / 2;
        if (button == 0 && inRect(mx, my, px + 10, py + 30, 104, 14)) {
            for (Module m : ModuleManager.all()) if (m.isMovable()) m.setHudOffset(0, 0);
            return true;
        }
        if (button == 0 && inRect(mx, my, addX, py + 30, addW, 14)) {
            openAdd();
            return true;
        }
        if (button == 0 && inRect(mx, my, px + pw - 114, py + 30, 104, 14)) {
            close();
            return true;
        }
        if (inRect(mx, my, px, py, pw, PH)) return true;

        List<Module> list = movable();
        for (int i = list.size() - 1; i >= 0; i--) {
            Module m = list.get(i);
            if (!in(rect(m), mx, my)) continue;
            if (button == 0) {
                dragging = m;
                fx = m.hudOffX();
                fy = m.hudOffY();
            } else if (button == 1) {
                openContext(m, mx, my);
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (addOpen) return true;
        if (settingsModule != null) {
            if (scaleDragging) applyScale(mx);
            else settingsView.mouseDragged(mx, my);
            return true;
        }
        if (contextModule != null) return true;
        if (dragging != null) {
            int[] b = dragging.hudBounds();
            float sc = dragging.hudScaleFactor();
            int bw = Math.max(1, Math.round(b[2] * sc));
            int bh = Math.max(1, Math.round(b[3] * sc));
            fx += dx;
            fy += dy;
            // не даём блоку уйти за экран
            fx = Math.max(-b[0], Math.min(width - bw - b[0], fx));
            fy = Math.max(-b[1], Math.min(height - bh - b[1], fy));
            dragging.setHudOffset((int) Math.round(fx), (int) Math.round(fy));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (addOpen) return true;
        if (settingsModule != null) {
            scaleDragging = false;
            settingsView.mouseReleased();
            return true;
        }
        if (contextModule != null) return true;
        dragging = null;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (settingsModule != null) {
            settingsView.scroll(vertical);
            return true;
        }
        if (addOpen) {
            int gh = bodyBottom() - bodyTop();
            int content = contentHeight(filtered(allHud()).size());
            double max = Math.max(0, content - gh);
            gridScroll = Math.max(0, Math.min(max, gridScroll - vertical * 24));
            return true;
        }
        if (contextModule != null) return true;
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (addOpen) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                addOpen = false;
                searching = false;
                return true;
            }
            if (searching) {
                if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !search.isEmpty()) {
                    search = search.substring(0, search.length() - 1);
                    gridScroll = 0;
                } else if (keyCode == GLFW.GLFW_KEY_V && Compat.ctrlDown()) {
                    String clip = client == null ? null : client.keyboard.getClipboard();
                    if (clip != null) {
                        search += clip.replaceAll("[\\r\\n]", "");
                        if (search.length() > 24) search = search.substring(0, 24);
                        gridScroll = 0;
                    }
                } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    searching = false;
                }
            }
            return true;
        }
        if (settingsModule != null) {
            if (settingsView.keyPressed(keyCode)) return true;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeHudSettings();
                return true;
            }
            return true;
        }
        if (contextModule != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            contextModule = null;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (addOpen) {
            if (searching && chr >= 32 && chr != 127 && search.length() < 24) {
                search += chr;
                gridScroll = 0;
            }
            return true;
        }
        if (settingsModule != null) {
            settingsView.charTyped(chr);
            return true;
        }
        return super.charTyped(chr, modifiers);
    }
}
