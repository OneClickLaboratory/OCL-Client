package dev.ocl.client.gui;

import com.google.gson.JsonElement;
import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.gui.menu.ModuleListView;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Редактор HUD: тяни любой блок мышью. ПКМ — контекстное меню элемента
 * (настройки HUD, скрыть, сбросить позицию).
 * Кнопка «Добавить HUD» открывает окно со списком всех HUD-элементов.
 */
public class HudEditorScreen extends OclScreen {
    private static final int PW = 440, PH = 50;
    private static final int MPW = 440, MPH = 300;
    private static final int SPW = 300, SPH = 460;
    private static final int TAB_H = 15, CARD_H = 42, CARD_GAP = 6, GRID_COLS = 2;
    private static final int SET_TAB_H = 18;
    private static final int SUB_TAB_H = 16;
    private static final int PREVIEW_H = 26;
    private static final int FMT_BTN_W = 30, FMT_BTN_H = 22;
    private static final int CTX_HEAD = 20, CTX_ITEM_H = 17, CTX_SEP_H = 9;
    private static final int SNAP_DIST = 4;

    private record CardHit(int x, int y, int w, int h, Module module) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record TabHit(int x, int y, int w, int h, Tab tab) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record ContextHit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record ContextEntry(String label, Runnable action, boolean enabled) {
        ContextEntry(String label, Runnable action) { this(label, action, true); }
    }

    private static Map<String, JsonElement> styleClipboard;

    private record Tab(String title, Category category, boolean all, boolean onScreen) {}

    private final List<CardHit> cardHits = new ArrayList<>();
    private final List<TabHit> tabHits = new ArrayList<>();
    private final List<ContextHit> contextHits = new ArrayList<>();

    private Module dragging;
    private double fx, fy;
    // Неснапленная позиция левого верхнего угла под курсором: копится отдельно от
    // притянутой, чтобы магнит не «залипал» и не мешал увести элемент с линии.
    private double dragRawX, dragRawY;
    private int snapGuideX = -1, snapGuideY = -1;
    private Module highlight;
    private long highlightUntil;
    private Module contextModule;
    private int contextX, contextY;
    private String notice = "";
    private long noticeUntil;

    private Module settingsModule;
    private boolean scaleDragging;
    private int settingsTab; // 0 — настройки, 1 — стиль
    private int styleSubTab; // 0 — текст, 1 — фон
    private float previewZoom = 1f; // масштаб только предпросмотра (колесо мыши справа)
    private final ModuleListView settingsView = new ModuleListView();

    private boolean addOpen;
    private boolean searching;
    private String search = "";
    private Tab tab = new Tab("Все", null, true, false);
    private double gridScroll;
    private int gridContentHeight;

    // Сворачивание панели редактора за левый край экрана и кнопка возврата внизу.
    private boolean toolbarCollapsed;
    private float toolbarCollapse; // 0 — открыта, 1 — свёрнута
    private long toolbarAnimNanos;
    private static final int RESTORE_W = 48, RESTORE_H = 18;

    public HudEditorScreen() { super(Text.literal("Редактор HUD")); }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void init() {
        HudStyleRuntime.setEditorPreview(true);
    }

    @Override public void removed() {
        HudStyleRuntime.setEditorPreview(false);
        ModuleManager.clearHudPreview(settingsModule);
        previewZoom = 1f;
        ConfigManager.save();
    }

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

    private int[] bounds(Module m) {
        HudStyleRuntime.push(m);
        try {
            return m.hudBounds();
        } finally {
            HudStyleRuntime.pop();
        }
    }

    private int[] rect(Module m) {
        int[] b = bounds(m);
        float s = m.hudScaleFactor();
        int w = Math.max(1, Math.round(b[2] * s));
        int h = Math.max(1, Math.round(b[3] * s));
        int[] preview = ModuleManager.hudPreviewOrigin(m);
        if (preview != null) {
            w = Math.max(1, Math.round(w * previewZoom));
            h = Math.max(1, Math.round(h * previewZoom));
            return new int[]{preview[0], preview[1], w, h};
        }
        return new int[]{b[0] + m.hudOffX(), b[1] + m.hudOffY(), w, h};
    }

    private void updatePreviewPosition(Module m) {
        if (m == null) return;
        int[] b = bounds(m);
        if (b == null) {
            ModuleManager.clearHudPreview(m);
            return;
        }
        float s = m.hudScaleFactor() * previewZoom;
        int w = Math.max(1, Math.round(b[2] * s));
        int h = Math.max(1, Math.round(b[3] * s));
        int left = setX() + setW() + 16;
        int right = width - 16;
        int areaW = Math.max(1, right - left);
        int px = left + Math.max(0, (areaW - w) / 2);
        int py = Math.max(6, (height - h) / 2);
        ModuleManager.setHudPreview(m, px, py);
    }

    private static boolean in(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // ---------- геометрия окна редактора и окна добавления ----------

    private int panelW() { return Math.min(PW, width - 16); }
    private int panelX() { return (width - panelW()) / 2; }
    private int panelY() { return (height - PH) / 2; }
    private int toolbarOffsetX() { return -Math.round((panelX() + panelW() + 16) * toolbarCollapse); }
    private int toolbarPx() { return panelX() + toolbarOffsetX(); }
    private int restoreX() { return width / 2 - RESTORE_W / 2; }
    private int restoreY() { return height - RESTORE_H - 28; }

    private int modalW() { return Math.min(MPW, width - 16); }
    private int modalH() { return Math.min(MPH, height - 16); }
    private int modalX() { return (width - modalW()) / 2; }
    private int modalY() { return (height - modalH()) / 2; }
    private int sideW() { return Math.min(110, modalW() / 3); }
    private int bodyTop() { return modalY() + 48; }
    private int bodyBottom() { return modalY() + modalH() - 18; }
    private int gridX() { return modalX() + 10 + sideW() + 8; }
    private int gridW() { return modalX() + modalW() - 10 - gridX(); }

    // Панель настроек HUD закреплена слева (как боковая панель редактора).
    private int setW() { return Math.min(SPW, width - 12); }
    private int setH() { return Math.min(SPH, Math.max(160, height - 12)); }
    private int setX() { return 6; }
    private int setY() { return 6; }
    private int contentTop() { return setY() + 64; }
    private int contentBottom() { return setY() + setH() - 10; }
    private int scaleRowX() { return setX() + 12; }
    private int scaleRowY() { return contentTop(); }
    private int scaleRowW() { return setW() - 24; }
    private int scaleTrackX() { return scaleRowX() + 72; }
    private int scaleTrackY() { return scaleRowY() + 10; }
    private int scaleTrackW() { return Math.max(30, scaleRowW() - 72 - 50); }
    private int previewY() { return contentTop(); }
    private int styleSubTabY() { return previewY() + PREVIEW_H + 6; }
    private int styleSubTabW() { return Math.max(20, (setW() - 24 - 4) / 2); }
    private int styleSubTabX(int i) { return setX() + 12 + i * (styleSubTabW() + 4); }
    private int formatLabelY() { return styleSubTabY() + SUB_TAB_H + 8; }
    private int formatRowY() { return formatLabelY() + 12; }
    private int formatRowX() { return setX() + 12; }
    private int textListY() { return formatRowY() + FMT_BTN_H + 8; }
    private int textListH() { return Math.max(20, contentBottom() - textListY()); }
    private int bgListY() { return styleSubTabY() + SUB_TAB_H + 8; }
    private int bgListH() { return Math.max(20, contentBottom() - bgListY()); }
    private int settingsX() { return setX() + 12; }
    private int settingsY() { return contentTop() + 43; }
    private int settingsW() { return setW() - 24; }
    private int settingsH() { return Math.max(20, contentBottom() - settingsY()); }
    private int activeListY() {
        if (settingsTab == 0) return settingsY();
        return styleSubTab == 0 ? textListY() : bgListY();
    }
    private int activeListH() {
        if (settingsTab == 0) return settingsH();
        return styleSubTab == 0 ? textListH() : bgListH();
    }
    private int settingsTabY() { return setY() + 38; }
    private int settingsTabW() { return Math.max(20, (setW() - 24 - 4) / 2); }
    private int settingsTabX(int i) { return setX() + 12 + i * (settingsTabW() + 4); }

    private static int contentHeight(int count) {
        int rows = (count + GRID_COLS - 1) / GRID_COLS;
        return rows <= 0 ? 0 : rows * (CARD_H + CARD_GAP) - CARD_GAP;
    }

    // ================================================================ отрисовка

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        updateToolbarAnimation();
        if (settingsModule != null) updatePreviewPosition(settingsModule);
        // Затемняем только фон игры; сами HUD-элементы рисуем после заливки, в полную яркость.
        ctx.fill(0, 0, width, height, 0x50000000);

        long now = System.currentTimeMillis();
        List<Module> movable = movable();
        for (Module m : movable) {
            int[] r = rect(m);
            boolean hov = in(r, mx, my) || m == dragging;
            boolean hl = (m == highlight && now < highlightUntil) || m == contextModule;
            if (hov || hl) ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], hl ? 0x284C8DFF : 0x184C8DFF);
        }

        ModuleManager.renderEditorHud(ctx);

        for (Module m : movable) {
            int[] r = rect(m);
            boolean hov = in(r, mx, my) || m == dragging;
            boolean hl = (m == highlight && now < highlightUntil) || m == contextModule;
            int col = m == dragging || hl ? Theme.ACCENT : (hov ? 0xFFFFFFFF : 0x904C8DFF);
            ctx.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1], col);
            ctx.fill(r[0] - 1, r[1] + r[3], r[0] + r[2] + 1, r[1] + r[3] + 1, col);
            ctx.fill(r[0] - 1, r[1], r[0], r[1] + r[3], col);
            ctx.fill(r[0] + r[2], r[1], r[0] + r[2] + 1, r[1] + r[3], col);
        }

        // Линии-магнит: показывают, к чему привязался перетаскиваемый HUD
        if (dragging != null) {
            if (snapGuideX >= 0) ctx.fill(snapGuideX, 0, snapGuideX + 1, height, 0xB04C8DFF);
            if (snapGuideY >= 0) ctx.fill(0, snapGuideY, width, snapGuideY + 1, 0xB04C8DFF);
        }

        // Предпросмотр рисуем после затемнения, чтобы он был ярким и не темнел под оверлеем.
        if (!addOpen && settingsModule != null) {
            int[] p = ModuleManager.hudPreviewOrigin(settingsModule);
            if (p != null) {
                ModuleManager.renderHudPreview(ctx, settingsModule, p[0], p[1], previewZoom);
                int[] r = rect(settingsModule);
                String zoomLabel = "Превью " + Math.round(previewZoom * 100) + "%  •  колесо мыши";
                int hy = Math.min(height - 10, r[1] + r[3] + 5);
                ctx.drawCenteredTextWithShadow(textRenderer, zoomLabel, r[0] + r[2] / 2, Math.max(1, hy), Theme.TEXT_DIM);
            }
        }

        if (addOpen) {
            drawToolbar(ctx, mx, my);
            drawAddDialog(ctx, mx, my);
        } else if (settingsModule != null) {
            drawHudSettings(ctx, mx, my);
        } else {
            if (toolbarCollapse < 0.999f) drawToolbar(ctx, mx, my);
            if (toolbarCollapsed && toolbarCollapse > 0.35f) drawRestoreButton(ctx, mx, my);
            drawContextMenu(ctx, mx, my);
            if (!notice.isEmpty() && now < noticeUntil) {
                int nw = textRenderer.getWidth(notice) + 18;
                int nx = (width - nw) / 2;
                int ny = Math.min(height - 22, panelY() + PH + 8);
                Render2D.round(ctx, nx, ny, nw, 16, 0xEE1A1A22);
                Render2D.outline(ctx, nx, ny, nw, 16, Theme.ACCENT);
                ctx.drawCenteredTextWithShadow(textRenderer, notice, nx + nw / 2, ny + 4, Theme.TEXT);
            }
        }
    }

    private void updateToolbarAnimation() {
        long now = System.nanoTime();
        if (toolbarAnimNanos == 0) {
            toolbarAnimNanos = now;
            return;
        }
        float dt = Math.min(0.1f, (now - toolbarAnimNanos) / 1_000_000_000f);
        toolbarAnimNanos = now;
        float target = toolbarCollapsed ? 1f : 0f;
        float step = dt * 7f;
        if (toolbarCollapse < target) toolbarCollapse = Math.min(target, toolbarCollapse + step);
        else if (toolbarCollapse > target) toolbarCollapse = Math.max(target, toolbarCollapse - step);
    }

    private void drawToolbar(DrawContext ctx, int mx, int my) {
        int pw = panelW(), px = toolbarPx(), py = panelY();
        int cx = px + pw / 2;
        // непрозрачный фон: под панелью не должно просвечивать названия HUD-блоков
        Render2D.round(ctx, px, py, pw, PH, 0xFF141418);
        Render2D.outline(ctx, px, py, pw, PH, 0xFF34343E);
        ctx.drawCenteredTextWithShadow(textRenderer, "Редактор HUD", cx, py + 5, Theme.TEXT);
        ctx.drawCenteredTextWithShadow(textRenderer, "ЛКМ — тянуть  |  ПКМ — меню  |  Shift — без магнита  |  Esc — готово",
                cx, py + 17, Theme.TEXT_DIM);

        // Кнопка-стрелочка сворачивания панели за экран.
        int colX = px + 7, colY = py + 5;
        boolean colHov = inRect(mx, my, colX, colY, 14, 14);
        Render2D.round(ctx, colX, colY, 14, 14, colHov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.drawCenteredTextWithShadow(textRenderer, "<", colX + 7, colY + 3, Theme.TEXT);

        button(ctx, px + 10, py + 30, 104, "Сбросить всё", mx, my, false);
        int addW = 124, addX = px + (pw - addW) / 2;
        button(ctx, addX, py + 30, addW, "+ Добавить HUD", mx, my, true);
        button(ctx, px + pw - 114, py + 30, 104, "Готово", mx, my, false);
    }

    private void drawRestoreButton(DrawContext ctx, int mx, int my) {
        int x = restoreX(), y = restoreY();
        boolean hov = inRect(mx, my, x, y, RESTORE_W, RESTORE_H);
        Render2D.round(ctx, x, y, RESTORE_W, RESTORE_H, hov ? Theme.ACCENT : 0xEE1A1A22);
        Render2D.outline(ctx, x, y, RESTORE_W, RESTORE_H, Theme.ACCENT);
        ctx.drawCenteredTextWithShadow(textRenderer, "HUD", x + RESTORE_W / 2, y + 5, Theme.TEXT);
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
        toolbarCollapsed = false;
        toolbarCollapse = 0f;
        settingsModule = m;
        settingsTab = 0;
        styleSubTab = 0;
        previewZoom = 1f;
        scaleDragging = false;
        settingsView.reset();
        updatePreviewPosition(m);
    }

    private void closeHudSettings() {
        ModuleManager.clearHudPreview(settingsModule);
        settingsModule = null;
        settingsTab = 0;
        styleSubTab = 0;
        previewZoom = 1f;
        scaleDragging = false;
        settingsView.reset();
        ConfigManager.save();
    }

    private void applyScale(double mx) {
        if (settingsModule == null) return;
        double t = Math.max(0, Math.min(1, (mx - scaleTrackX()) / Math.max(1, scaleTrackW())));
        int percent = (int) Math.round((50 + t * 150) / 5.0) * 5;
        settingsModule.setHudScale(percent);
        updatePreviewPosition(settingsModule);
    }

    private void drawHudSettings(DrawContext ctx, int mx, int my) {
        Module m = settingsModule;
        if (m == null) return;
        int px = setX(), py = setY(), pw = setW(), ph = setH();
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 320f);
        Render2D.round(ctx, px, py, pw, ph, 0xFF141419);
        Render2D.outline(ctx, px, py, pw, ph, 0xFF34343E);

        ctx.drawText(textRenderer, Text.literal("Настройки HUD").formatted(Formatting.BOLD), px + 12, py + 9, Theme.TEXT, false);
        String sub = m.name + " \u2022 " + m.category.title;
        ctx.drawText(textRenderer, textRenderer.trimToWidth(sub, pw - 50), px + 12, py + 21, Theme.TEXT_DIM, false);
        boolean closeHov = inRect(mx, my, px + pw - 24, py + 6, 14, 14);
        Render2D.round(ctx, px + pw - 24, py + 6, 14, 14, closeHov ? Theme.ACCENT : Theme.CARD_HI);
        String xGlyph = "×";
        ctx.drawText(textRenderer, xGlyph, px + pw - 24 + (14 - textRenderer.getWidth(xGlyph)) / 2, py + 9, Theme.TEXT, false);

        // Вкладки: Настройки / Стиль
        int tabY = settingsTabY(), tabW = settingsTabW();
        String[] tabTitles = {"Настройки", "Стиль"};
        for (int i = 0; i < 2; i++) {
            int tx = settingsTabX(i);
            boolean sel = settingsTab == i;
            boolean hov = inRect(mx, my, tx, tabY, tabW, SET_TAB_H);
            Render2D.round(ctx, tx, tabY, tabW, SET_TAB_H, sel ? Theme.CARD_HI : (hov ? 0xFF202027 : Theme.CARD));
            if (sel) ctx.fill(tx + 4, tabY + SET_TAB_H - 2, tx + tabW - 4, tabY + SET_TAB_H, Theme.ACCENT);
            ctx.drawCenteredTextWithShadow(textRenderer, tabTitles[i], tx + tabW / 2, tabY + 5,
                    sel ? Theme.TEXT : 0xFFB4B4BE);
        }

        int top = contentTop();
        if (settingsTab == 0) {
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
            ctx.drawText(textRenderer, "Параметры элемента", px + 12, top + 30, Theme.TEXT_DIM, false);
            settingsView.renderEmbedded(ctx, textRenderer, m, settingsX(), settingsY(), settingsW(), settingsH(), mx, my);
        } else {
            // Превью выбранного стиля (фон + текст)
            int rx = setX() + 12, ry = previewY(), rw = setW() - 24;
            HudStyleRuntime.push(m);
            try {
                Hud.bg(ctx, rx, ry, rw, PREVIEW_H);
                if (((Theme.hudBg() >>> 24) == 0) && !m.hudBgBorderEnabled()) {
                    Render2D.outline(ctx, rx, ry, rw, PREVIEW_H, Theme.OFF);
                }
                String sample = textRenderer.trimToWidth("Пример текста Aa Бб 123", rw - 16);
                ctx.drawText(textRenderer, sample, rx + 8, ry + 9, Theme.TEXT, true);
            } finally {
                HudStyleRuntime.pop();
            }
            drawStyleSubTabs(ctx, mx, my);
            if (styleSubTab == 0) {
                ctx.drawText(textRenderer, "Форматирование", px + 12, formatLabelY(), Theme.TEXT_DIM, false);
                drawFormatButtons(ctx, mx, my);
                settingsView.renderEmbedded(ctx, textRenderer, m, m.getHudTextStyleSettings(),
                        settingsX(), textListY(), settingsW(), textListH(), mx, my);
            } else {
                settingsView.renderEmbedded(ctx, textRenderer, m, m.getHudBgStyleSettings(),
                        settingsX(), bgListY(), settingsW(), bgListH(), mx, my);
            }
        }
        Compat.pop(ctx);
    }

    private void drawStyleSubTabs(DrawContext ctx, int mx, int my) {
        int y = styleSubTabY(), w = styleSubTabW();
        String[] titles = {"Текст", "Фон"};
        for (int i = 0; i < 2; i++) {
            int x = styleSubTabX(i);
            boolean sel = styleSubTab == i;
            boolean hov = inRect(mx, my, x, y, w, SUB_TAB_H);
            Render2D.round(ctx, x, y, w, SUB_TAB_H, sel ? Theme.CARD_HI : (hov ? 0xFF202027 : Theme.CARD));
            if (sel) ctx.fill(x + 4, y + SUB_TAB_H - 2, x + w - 4, y + SUB_TAB_H, Theme.ACCENT);
            ctx.drawCenteredTextWithShadow(textRenderer, titles[i], x + w / 2, y + 4,
                    sel ? Theme.TEXT : 0xFFB4B4BE);
        }
    }

    private int formatButtonAt(double mx, double my) {
        if (settingsTab != 1 || styleSubTab != 0) return -1;
        int x0 = formatRowX(), y = formatRowY();
        for (int i = 0; i < 3; i++) {
            if (inRect(mx, my, x0 + i * FMT_BTN_W, y, FMT_BTN_W, FMT_BTN_H)) return i;
        }
        return -1;
    }

    private void drawFormatButtons(DrawContext ctx, int mx, int my) {
        Module m = settingsModule;
        if (m == null) return;
        int x0 = formatRowX(), y = formatRowY();
        Render2D.round(ctx, x0, y, FMT_BTN_W * 3, FMT_BTN_H, Theme.CARD);
        for (int i = 0; i < 3; i++) {
            int x = x0 + i * FMT_BTN_W;
            boolean on = i == 0 ? m.hudBold() : i == 1 ? m.hudItalic() : m.hudUnderline();
            boolean hov = inRect(mx, my, x, y, FMT_BTN_W, FMT_BTN_H);
            if (on) Render2D.round(ctx, x, y, FMT_BTN_W, FMT_BTN_H, Theme.ACCENT);
            else if (hov) Render2D.round(ctx, x, y, FMT_BTN_W, FMT_BTN_H, Theme.CARD_HI);
            Text glyph = switch (i) {
                case 0 -> Text.literal("B").formatted(Formatting.BOLD);
                case 1 -> Text.literal("I").formatted(Formatting.ITALIC);
                default -> Text.literal("U").formatted(Formatting.UNDERLINE);
            };
            int tw = textRenderer.getWidth(glyph);
            ctx.drawText(textRenderer, glyph, x + (FMT_BTN_W - tw) / 2, y + 7, on ? Theme.TEXT : 0xFFB4B4BE, false);
        }
        Render2D.outline(ctx, x0, y, FMT_BTN_W * 3, FMT_BTN_H, 0xFF34343E);
    }

    private void notify(String message) {
        notice = message;
        noticeUntil = System.currentTimeMillis() + 1800;
    }

    private void copyStyle(Module m) {
        styleClipboard = m.saveHudStyle();
        notify("Стиль скопирован");
    }

    private void pasteStyle(Module m) {
        if (styleClipboard == null) return;
        m.applyHudStyle(styleClipboard);
        ConfigManager.save();
        notify("Стиль вставлен");
    }

    private void applyStyleToAll(Module m) {
        Map<String, JsonElement> style = m.saveHudStyle();
        for (Module other : allHud()) other.applyHudStyle(style);
        ConfigManager.save();
        notify("Стиль применён ко всем HUD");
    }

    private List<ContextEntry> contextEntries(Module m) {
        List<ContextEntry> entries = new ArrayList<>();
        entries.add(new ContextEntry("Настройки", () -> openHudSettings(m)));
        entries.add(new ContextEntry("Скрыть", () -> {
            m.setEnabled(false);
            ConfigManager.save();
        }));
        entries.add(null);
        entries.add(new ContextEntry("Скопировать стиль", () -> copyStyle(m)));
        entries.add(new ContextEntry("Вставить стиль", () -> pasteStyle(m), styleClipboard != null));
        entries.add(new ContextEntry("Применить стиль ко всем", () -> applyStyleToAll(m)));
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
            if (e == null) bodyH += CTX_SEP_H;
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
                int sepY = iy + CTX_SEP_H / 2;
                ctx.fill(x + 8, sepY, x + w - 8, sepY + 1, 0xFF34343E);
                iy += CTX_SEP_H;
                continue;
            }
            boolean hov = e.enabled && mx >= x + 4 && mx < x + w - 4 && my >= iy && my < iy + CTX_ITEM_H;
            if (hov) {
                Render2D.round(ctx, x + 4, iy, w - 8, CTX_ITEM_H, Theme.CARD_HI);
                ctx.fill(x + 4, iy + 4, x + 6, iy + CTX_ITEM_H - 4, Theme.ACCENT);
            }
            int color = !e.enabled ? 0xFF666670 : hov ? Theme.TEXT : 0xFFD0D0D8;
            ctx.drawText(textRenderer, e.label, x + 12, iy + 5, color, false);
            if (e.enabled) contextHits.add(new ContextHit(x + 4, iy, w - 8, CTX_ITEM_H, e.action));
            iy += CTX_ITEM_H;
        }
        Compat.pop(ctx);
    }

    // ================================================================ ввод

    private void openAdd() {
        addOpen = true;
        toolbarCollapsed = false;
        toolbarCollapse = 0f;
        searching = true;
        search = "";
        tab = new Tab("Все", null, true, false);
        gridScroll = 0;
        dragging = null;
        contextModule = null;
        contextHits.clear();
        ModuleManager.clearHudPreview(settingsModule);
        settingsModule = null;
        styleSubTab = 0;
        previewZoom = 1f;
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
        int ty = settingsTabY(), tw = settingsTabW();
        if (button == 0 && my >= ty && my < ty + SET_TAB_H) {
            for (int i = 0; i < 2; i++) {
                if (mx >= settingsTabX(i) && mx < settingsTabX(i) + tw) {
                    if (settingsTab != i) {
                        settingsTab = i;
                        scaleDragging = false;
                        settingsView.reset();
                    }
                    return;
                }
            }
        }
        int sy = styleSubTabY(), sw = styleSubTabW();
        if (button == 0 && settingsTab == 1 && my >= sy && my < sy + SUB_TAB_H) {
            for (int i = 0; i < 2; i++) {
                if (mx >= styleSubTabX(i) && mx < styleSubTabX(i) + sw) {
                    if (styleSubTab != i) {
                        styleSubTab = i;
                        scaleDragging = false;
                        settingsView.reset();
                    }
                    return;
                }
            }
        }
        if (button != 0) return;
        if (settingsTab == 0) {
            int tx = scaleTrackX(), tyy = scaleTrackY(), tww = scaleTrackW();
            if (mx >= tx - 3 && mx <= tx + tww + 3 && my >= tyy - 5 && my <= tyy + 9) {
                settingsView.closeDropdown();
                settingsView.stopEditing();
                applyScale(mx);
                scaleDragging = true;
                return;
            }
        } else {
            int fi = formatButtonAt(mx, my);
            if (fi >= 0) {
                settingsView.closeDropdown();
                settingsView.stopEditing();
                if (fi == 0) settingsModule.toggleHudBold();
                else if (fi == 1) settingsModule.toggleHudItalic();
                else settingsModule.toggleHudUnderline();
                return;
            }
        }
        if (inRect(mx, my, settingsX(), activeListY(), settingsW(), activeListH())) {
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
        int pw = panelW(), px = toolbarPx(), py = panelY();
        int addW = 124, addX = px + (pw - addW) / 2;
        if (toolbarCollapsed) {
            if (button == 0 && inRect(mx, my, restoreX(), restoreY(), RESTORE_W, RESTORE_H)) {
                toolbarCollapsed = false;
                return true;
            }
        } else {
            if (button == 0 && inRect(mx, my, px + 7, py + 5, 14, 14)) {
                toolbarCollapsed = true;
                dragging = null;
                contextModule = null;
                contextHits.clear();
                return true;
            }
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
        }

        List<Module> list = movable();
        for (int i = list.size() - 1; i >= 0; i--) {
            Module m = list.get(i);
            int[] r = rect(m);
            if (!in(r, mx, my)) continue;
            if (button == 0) {
                dragging = m;
                fx = m.hudOffX();
                fy = m.hudOffY();
                dragRawX = r[0];
                dragRawY = r[1];
                snapGuideX = -1;
                snapGuideY = -1;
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
            if (scaleDragging) {
                if (settingsTab == 0) applyScale(mx);
            } else {
                settingsView.mouseDragged(mx, my);
            }
            return true;
        }
        if (contextModule != null) return true;
        if (dragging != null) {
            int[] b = bounds(dragging);
            float sc = dragging.hudScaleFactor();
            int bw = Math.max(1, Math.round(b[2] * sc));
            int bh = Math.max(1, Math.round(b[3] * sc));
            // Свободная позиция под курсором; магнит лишь подменяет её при отрисовке,
            // не сдвигая саму точку захвата.
            dragRawX = Math.max(0, Math.min(width - bw, dragRawX + dx));
            dragRawY = Math.max(0, Math.min(height - bh, dragRawY + dy));
            int[] snapped;
            if (Compat.shiftDown()) {
                snapped = new int[]{(int) Math.round(dragRawX), (int) Math.round(dragRawY), -1, -1};
            } else {
                snapped = snapDrag(dragging, dragRawX, dragRawY, bw, bh);
            }
            fx = snapped[0] - b[0];
            fy = snapped[1] - b[1];
            snapGuideX = snapped[2];
            snapGuideY = snapped[3];
            dragging.setHudOffset((int) Math.round(fx), (int) Math.round(fy));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    /** Возвращает {x, y, линия_X, линия_Y}; линия = -1, если привязки по этой оси нет. */
    private int[] snapDrag(Module current, double x, double y, int bw, int bh) {
        double bestDx = 999, bestDy = 999;
        int guideX = -1, guideY = -1;
        int[] screenX = {0, width / 2, width};
        int[] screenY = {0, height / 2, height};
        int[] edgesX = {0, bw / 2, bw};
        int[] edgesY = {0, bh / 2, bh};
        for (int target : screenX) {
            for (int edge : edgesX) {
                double d = target - (x + edge);
                if (Math.abs(d) < Math.abs(bestDx)) { bestDx = d; guideX = target; }
            }
        }
        for (int target : screenY) {
            for (int edge : edgesY) {
                double d = target - (y + edge);
                if (Math.abs(d) < Math.abs(bestDy)) { bestDy = d; guideY = target; }
            }
        }
        for (Module o : movable()) {
            if (o == current) continue;
            int[] r = rect(o);
            int[] targetsX = {r[0], r[0] + r[2] / 2, r[0] + r[2]};
            int[] targetsY = {r[1], r[1] + r[3] / 2, r[1] + r[3]};
            for (int target : targetsX) {
                for (int edge : edgesX) {
                    double d = target - (x + edge);
                    if (Math.abs(d) < Math.abs(bestDx)) { bestDx = d; guideX = target; }
                }
            }
            for (int target : targetsY) {
                for (int edge : edgesY) {
                    double d = target - (y + edge);
                    if (Math.abs(d) < Math.abs(bestDy)) { bestDy = d; guideY = target; }
                }
            }
        }
        double nx = x, ny = y;
        if (Math.abs(bestDx) <= SNAP_DIST) nx += bestDx; else guideX = -1;
        if (Math.abs(bestDy) <= SNAP_DIST) ny += bestDy; else guideY = -1;
        nx = Math.max(0, Math.min(width - bw, nx));
        ny = Math.max(0, Math.min(height - bh, ny));
        return new int[]{(int) Math.round(nx), (int) Math.round(ny), guideX, guideY};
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
        snapGuideX = -1;
        snapGuideY = -1;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (settingsModule != null) {
            if (mx >= setX() + setW()) {
                // Колесо над правой областью меняет размер только предпросмотра, не настройку масштаба HUD.
                previewZoom = Math.max(0.5f, Math.min(3f, previewZoom + (float) vertical * 0.1f));
                previewZoom = Math.round(previewZoom * 100f) / 100f;
                updatePreviewPosition(settingsModule);
            } else {
                settingsView.scroll(vertical);
            }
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
