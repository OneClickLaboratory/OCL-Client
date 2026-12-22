package dev.ocl.client.gui;

import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuLayout;
import dev.ocl.client.gui.menu.MenuModel.Cat;
import dev.ocl.client.gui.menu.MenuModel.Group;
import dev.ocl.client.gui.menu.MenuModel.Kind;
import dev.ocl.client.gui.menu.MenuModel.Menu;
import dev.ocl.client.gui.menu.MenuModel.Tab;
import dev.ocl.client.gui.menu.MenuOptions;
import dev.ocl.client.gui.menu.MenuSounds;
import dev.ocl.client.gui.menu.MenuVisibility;
import dev.ocl.client.gui.menu.ModuleListView;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.module.misc.MenuSoundsModule;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * OCL-Dropdown v1: горизонтальный ряд полупрозрачных колонок-панелей.
 * Каждая панель — группа/вкладка нашего меню со списком функций и переключателями.
 * Наши вкладки и подвкладки показываются секциями внутри колонок, стиль — общий OCL.
 */
public final class DropdownClickGuiScreen extends ClickGuiScreen {
    private static final int MENU_Y = 8, MENU_H = 20, SEARCH_W = 132;
    private static final int CAT_Y = 33, CAT_H = 20, CAT_GAP = 4;
    private static final int PANEL_HEAD = 26, PANEL_GAP = 8, MIN_PANEL_W = 146, MAX_PANEL_W = 204;
    private static final int ROW_H = 18, TAB_H = 15, SUB_H = 14;
    private static final int CONTENT_PAD = 4;

    private static final int E_TAB = 0, E_SUB = 1, E_MOD = 2;

    private static String lastMenuId, lastCatId;

    private record Hit(int x, int y, int w, int h, int button, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Entry(int type, String label, Module module) {}

    private record Column(String key, String title, String icon, String catId, List<Entry> entries) {}

    private record PanelArea(String key, int x, int y, int w, int h) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final ModuleListView detailView = new ModuleListView();
    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> menuHits = new ArrayList<>();
    private final List<PanelArea> panelAreas = new ArrayList<>();
    private final Map<String, SmoothScroll> scrolls = new HashMap<>();
    private final SmoothScroll horizontalScroll = new SmoothScroll();
    private final Set<String> collapsed = new HashSet<>();

    private Menu menu;
    private Cat cat;
    private String search = "";
    private boolean searching;
    private boolean menuOpen;
    private boolean detailOpen;

    // геометрия страницы для ввода
    private int pageX, pageY, pageW, pageH;
    private int pageContentX, pageContentY, pageContentW, pageContentH;
    private int pageNavW;
    private boolean pageHasNav;

    private int detailX, detailY, detailW, detailH;

    public DropdownClickGuiScreen() {
        this(null);
    }

    public DropdownClickGuiScreen(Screen parent) {
        super(parent);
        List<Menu> menus = MenuLayout.available();
        menu = menus.get(0);
        if (lastMenuId != null) {
            for (Menu m : menus) if (m.id.equals(lastMenuId)) { menu = m; break; }
        }
        cat = null;
        if (lastCatId != null) {
            for (Cat c : menu.cats) {
                if (c.id.equals(lastCatId) && MenuVisibility.catVisible(c) && c.kind != Kind.ACTION) {
                    cat = c;
                    break;
                }
            }
        }
        if (cat == null) cat = firstSelectable(menu);
    }

    @Override
    public void openCategory(String id) {
        if (id == null) return;
        for (Menu m : MenuLayout.available()) {
            for (Cat c : m.cats) {
                if (!c.id.equals(id) || !MenuVisibility.catVisible(c) || c.kind == Kind.ACTION) continue;
                menu = m;
                lastMenuId = m.id;
                cat = c;
                lastCatId = c.id;
                search = "";
                searching = false;
                menuOpen = false;
                scrolls.clear();
                horizontalScroll.reset();
                MenuListViewReset();
                return;
            }
        }
    }

    @Override
    public void openModuleDetail(Module m) {
        if (m == null) return;
        detailView.openDetail(m);
        detailOpen = true;
    }

    private void MenuListViewReset() {
        detailView.reset();
        detailOpen = false;
    }

    private static Cat firstSelectable(Menu m) {
        for (Cat c : m.cats) if (c.kind != Kind.ACTION && MenuVisibility.catVisible(c)) return c;
        return null;
    }

    private void selectMenu(Menu m) {
        if (m == null || m == menu) return;
        MenuSoundsModule.fire(MenuSounds.Action.SWITCH_MENU);
        menu = m;
        lastMenuId = m.id;
        cat = firstSelectable(m);
        lastCatId = cat == null ? null : cat.id;
        search = "";
        searching = false;
        menuOpen = false;
        scrolls.clear();
        horizontalScroll.reset();
        MenuListViewReset();
    }

    private void selectCat(Cat c) {
        if (c == null) return;
        if (c.kind == Kind.ACTION) {
            menuOpen = false;
            if (client != null) client.setScreen(c.opener.apply(this));
            return;
        }
        if (c == cat) {
            menuOpen = false;
            return;
        }
        if (cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null) cat.pageInstance().blur();
        MenuSoundsModule.fire(MenuSounds.Action.SELECT);
        cat = c;
        lastCatId = c.id;
        search = "";
        searching = false;
        menuOpen = false;
        scrolls.clear();
        horizontalScroll.reset();
        MenuListViewReset();
    }

    private boolean pageActive() {
        return search.isEmpty() && cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null;
    }

    // ================================================================ отрисовка

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        hits.clear();
        menuHits.clear();
        panelAreas.clear();

        MenuBackground.prepare();
        ctx.fill(0, 0, width, height, 0x80000000);

        int mx = menuOpen ? -9999 : mouseX;
        int my = menuOpen ? -9999 : mouseY;

        // содержимое
        if (!search.isEmpty()) {
            renderSearch(ctx, mx, my);
        } else if (pageActive()) {
            renderPage(ctx, mx, my);
        } else if (cat != null && cat.kind == Kind.TREE) {
            renderColumns(ctx, mx, my);
        } else if (cat != null && cat.direct.isEmpty()) {
            int ty = Math.max(CAT_Y + CAT_H + 20, height / 2 - 8);
            ctx.drawText(textRenderer, "Здесь пока нет функций", (width - textRenderer.getWidth("Здесь пока нет функций")) / 2,
                    ty, Theme.TEXT_DIM, false);
        }

        drawToolbar(ctx, mouseX, mouseY);
        drawCategoryTabs(ctx, mx, my);
        if (menuOpen) drawMenuDropdown(ctx, mouseX, mouseY);
        if (detailView.inDetail()) drawDetail(ctx, mouseX, mouseY);
    }

    private int panelsTop() {
        return CAT_Y + CAT_H + 9;
    }

    private void drawToolbar(DrawContext ctx, int mouseX, int mouseY) {
        // редактор HUD в левом верхнем углу
        String hudLabel = "Редактор HUD";
        int hw = 24 + textRenderer.getWidth(hudLabel) + 6;
        int hx = 6, hy = MENU_Y;
        boolean hudHov = mouseX >= hx && mouseX < hx + hw && mouseY >= hy && mouseY < hy + MENU_H;
        Render2D.round(ctx, hx, hy, hw, MENU_H, hudHov ? Theme.ACCENT : 0xE618181E);
        Render2D.outline(ctx, hx, hy, hw, MENU_H, 0x333A3A55);
        Icons.draw(ctx, "pencil", hx + 4, hy + (MENU_H - 16) / 2, 16, Theme.TEXT);
        ctx.drawText(textRenderer, hudLabel, hx + 24, hy + 6, Theme.TEXT, false);
        hits.add(new Hit(hx, hy, hw, MENU_H, 0, () -> {
            MenuSoundsModule.fire(MenuSounds.Action.CLICK);
            if (client != null) client.setScreen(new HudEditorScreen());
        }));

        // меню
        int mw = 176, mx0 = (width - mw) / 2, my0 = MENU_Y;
        boolean hov = mouseX >= mx0 && mouseX < mx0 + mw && mouseY >= my0 && mouseY < my0 + MENU_H;
        Render2D.round(ctx, mx0, my0, mw, MENU_H, menuOpen ? 0xF0262630 : hov ? 0xE6262630 : 0xE618181E);
        Render2D.outline(ctx, mx0, my0, mw, MENU_H, 0x333A3A55);
        ctx.drawText(textRenderer, "Меню", mx0 + 8, my0 + 6, Theme.TEXT_DIM, false);
        String cur = textRenderer.trimToWidth(menu.title, mw - 58);
        ctx.drawText(textRenderer, cur, mx0 + mw - 18 - textRenderer.getWidth(cur), my0 + 6, Theme.TEXT, false);
        ctx.drawText(textRenderer, menuOpen ? "▴" : "▾", mx0 + mw - 12, my0 + 6, Theme.TEXT_DIM, false);
        final int fx = mx0, fy = my0, fw = mw;
        hits.add(new Hit(fx, fy, fw, MENU_H, 0, () -> { menuOpen = !menuOpen; searching = false; }));

        // поиск
        int sw = Math.min(SEARCH_W, Math.max(72, width / 3));
        int sx = width - sw - 8, sy = MENU_Y;
        boolean shov = mouseX >= sx && mouseX < sx + sw && mouseY >= sy && mouseY < sy + MENU_H;
        Render2D.round(ctx, sx, sy, sw, MENU_H, searching ? 0xF0262630 : shov ? 0xE6202027 : 0xE618181E);
        Render2D.outline(ctx, sx, sy, sw, MENU_H, searching ? Theme.ACCENT : 0x333A3A55);
        Icons.draw(ctx, "search", sx + 4, sy + 2, 16, search.isEmpty() && !searching ? Theme.TEXT_DIM : Theme.TEXT);
        String shown = search.isEmpty() && !searching ? "Поиск..." : search + (searching && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
        ctx.enableScissor(sx + 22, sy + 1, sx + sw - 3, sy + MENU_H - 1);
        ctx.drawText(textRenderer, textRenderer.trimToWidth(shown, sw - 26), sx + 23, sy + 6,
                search.isEmpty() && !searching ? Theme.TEXT_DIM : Theme.TEXT, false);
        ctx.disableScissor();
        hits.add(new Hit(sx, sy, sw, MENU_H, 0, () -> { searching = true; menuOpen = false; }));
    }

    private void drawMenuDropdown(DrawContext ctx, int mouseX, int mouseY) {
        List<Menu> menus = MenuLayout.available();
        int pw = 184, px = (width - pw) / 2, py = MENU_Y + MENU_H + 2;
        int ph = menus.size() * 18 + 4;
        if (py + ph > height - 4) py = Math.max(4, height - 4 - ph);
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 300f);
        Render2D.round(ctx, px, py, pw, ph, 0xFF17171C);
        Render2D.outline(ctx, px, py, pw, ph, 0xFF3A3A55);
        for (int i = 0; i < menus.size(); i++) {
            Menu m = menus.get(i);
            int ry = py + 2 + i * 18;
            boolean hov = mouseX >= px + 2 && mouseX < px + pw - 2 && mouseY >= ry && mouseY < ry + 18;
            boolean sel = m == menu;
            if (hov) Render2D.round(ctx, px + 2, ry, pw - 4, 18, Theme.CARD_HI);
            if (sel) ctx.fill(px + 2, ry + 3, px + 4, ry + 15, Theme.ACCENT);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(m.title, pw - 20), px + 10, ry + 5,
                    sel || hov ? Theme.TEXT : 0xFFB4B4BE, false);
            final Menu fm = m;
            menuHits.add(new Hit(px + 2, ry, pw - 4, 18, 0, () -> selectMenu(fm)));
        }
        Compat.pop(ctx);
    }

    private void drawCategoryTabs(DrawContext ctx, int mx, int my) {
        if (menu.cats.isEmpty()) return;
        int maxW = width - 12;
        int x = 6, y = CAT_Y;
        for (Cat c : menu.cats) {
            if (!MenuVisibility.catVisible(c)) continue;
            String title = c.title;
            int tw = textRenderer.getWidth(title);
            int w = Math.min(158, 4 + 14 + 3 + tw + 6);
            if (x + w > maxW && x > 6) {
                x = 6;
                y += CAT_H + 3;
            }
            boolean sel = c == cat && search.isEmpty();
            boolean hov = mx >= x && mx < x + w && my >= y && my < y + CAT_H;
            int base = sel ? Theme.CARD_HI : hov ? Theme.CARD_HI : Theme.CARD;
            Render2D.round(ctx, x, y, w, CAT_H, MenuBackground.panel(base));
            Icons.drawCategory(ctx, c.id, c.icon, x + 4, y + (CAT_H - 14) / 2, 14,
                    sel ? 0xFFFFFFFF : hov ? 0xFFDDDDE4 : 0xFF9A9AA6);
            String shown = textRenderer.trimToWidth(title, w - 27);
            ctx.drawText(textRenderer, shown, x + 21, y + (CAT_H - 8) / 2 + 1,
                    sel ? Theme.TEXT : hov ? 0xFFDDDDE4 : 0xFFD0D0D8, false);
            if (sel) ctx.fill(x + 4, y + CAT_H - 2, x + w - 4, y + CAT_H - 1, Theme.ACCENT);
            final Cat fc = c;
            hits.add(new Hit(x, y, w, CAT_H, 0, () -> selectCat(fc)));
            x += w + CAT_GAP;
        }
    }

    private void drawDetail(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(0, 0, width, height, 0x77000000);
        detailW = Math.min(370, width - 24);
        detailH = Math.min(310, height - 28);
        detailX = (width - detailW) / 2;
        detailY = (height - detailH) / 2;
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 350f);
        Render2D.round(ctx, detailX, detailY, detailW, detailH, 0xFF14141A);
        if (MenuBackground.active()) {
            MenuBackground.drawMasked(ctx, 0, 0, width, height, detailX + 1, detailY + 1, detailW - 2, detailH - 2);
        }
        Render2D.outline(ctx, detailX, detailY, detailW, detailH, 0xFF3A3A55);
        // содержимое рисуем на том же слое, что и панель, иначе оно уходит под неё
        detailView.render(ctx, textRenderer, List.of(), detailX + 3, detailY + 3, detailW - 6, detailH - 6,
                mouseX, mouseY, "");
        Compat.pop(ctx);
    }

    private void renderColumns(DrawContext ctx, int mx, int my) {
        List<Column> cols = buildColumns(cat);
        if (cols.isEmpty()) {
            String msg = "В этой категории пока нет функций";
            ctx.drawText(textRenderer, msg, (width - textRenderer.getWidth(msg)) / 2, height / 2 - 4, Theme.TEXT_DIM, false);
            return;
        }
        int top = panelsTop();
        int bottom = height - 10;
        int panelH = Math.max(60, bottom - top);
        int margin = 10;
        int avail = width - margin * 2;
        int n = cols.size();
        int panelW = (avail - PANEL_GAP * Math.max(0, n - 1)) / Math.max(1, n);
        panelW = Math.max(MIN_PANEL_W, Math.min(MAX_PANEL_W, panelW));
        int total = n * panelW + (n - 1) * PANEL_GAP;
        double hMax = Math.max(0, total - avail);
        double hOff = horizontalScroll.update(hMax);
        int startX = total <= avail ? (width - total) / 2 : margin - (int) Math.round(hOff);

        for (int i = 0; i < n; i++) {
            Column col = cols.get(i);
            int px = startX + i * (panelW + PANEL_GAP);
            if (px + panelW < 0 || px > width) continue;
            boolean isCollapsed = collapsed.contains(col.key);
            int ph = isCollapsed ? PANEL_HEAD : panelH;
            int panelBg = MenuBackground.panel(0xE61D1D23);
            int headBg = MenuBackground.panel(0xE626262E);
            Render2D.round(ctx, px, top, panelW, ph, panelBg);
            // фон накладывается маской только на колонку, а не на весь экран
            if (MenuBackground.active()) {
                MenuBackground.drawMasked(ctx, 0, 0, width, height, px + 1, top + 1, panelW - 2, ph - 2);
            }
            Render2D.round(ctx, px, top, panelW, PANEL_HEAD, headBg);
            Render2D.outline(ctx, px, top, panelW, ph, 0x263A3A55);

            boolean headHov = mx >= px && mx < px + panelW && my >= top && my < top + PANEL_HEAD;
            if (headHov) Render2D.round(ctx, px + 1, top + 1, panelW - 2, PANEL_HEAD - 2, MenuBackground.panel(Theme.CARD_HI));
            if (col.catId != null) {
                Icons.drawCategory(ctx, col.catId, col.icon, px + 6, top + (PANEL_HEAD - 16) / 2, 16,
                        headHov ? 0xFFFFFFFF : Theme.ACCENT);
            } else {
                Icons.draw(ctx, col.icon, px + 6, top + (PANEL_HEAD - 16) / 2, 16,
                        headHov ? 0xFFFFFFFF : Theme.ACCENT);
            }
            String title = textRenderer.trimToWidth(col.title, panelW - 42);
            ctx.drawText(textRenderer, Text.literal(title).formatted(Formatting.BOLD), px + 25, top + 9, Theme.TEXT, false);
            ctx.drawText(textRenderer, isCollapsed ? "▸" : "▾", px + panelW - 14, top + 9, Theme.TEXT_DIM, false);
            final String fk = col.key;
            hits.add(new Hit(px, top, panelW, PANEL_HEAD, 0, () -> {
                if (!collapsed.remove(fk)) collapsed.add(fk);
            }));

            PanelArea area = new PanelArea(col.key, px, top, panelW, ph);
            panelAreas.add(area);
            if (isCollapsed) continue;

            int clipTop = top + PANEL_HEAD;
            int clipBottom = top + panelH;
            SmoothScroll sc = scrolls.computeIfAbsent(col.key, k -> new SmoothScroll());
            int[] heights = new int[col.entries.size()];
            int contentTotal = CONTENT_PAD;
            for (int e = 0; e < heights.length; e++) {
                int eh = entryHeight(col.entries.get(e));
                heights[e] = eh;
                contentTotal += eh;
            }
            contentTotal += CONTENT_PAD;
            int viewH = Math.max(1, clipBottom - clipTop);
            double off = sc.update(Math.max(0, contentTotal - viewH));
            int y = clipTop + CONTENT_PAD - (int) Math.round(off);

            ctx.enableScissor(px + 1, clipTop, px + panelW - 1, clipBottom);
            boolean scrollbar = contentTotal > viewH;
            int textWidth = panelW - (scrollbar ? 22 : 12);
            for (int e = 0; e < col.entries.size(); e++) {
                Entry en = col.entries.get(e);
                int eh = heights[e];
                if (y + eh > clipTop && y < clipBottom) {
                    if (en.type == E_TAB) {
                        ctx.fill(px + 6, y + 4, px + 8, y + eh - 3, Theme.ACCENT);
                        String label = textRenderer.trimToWidth(en.label, panelW - 22);
                        ctx.drawText(textRenderer, label, px + 12, y + 3, 0xFFB4B4BE, false);
                    } else if (en.type == E_SUB) {
                        String label = textRenderer.trimToWidth(en.label, panelW - 28);
                        ctx.drawText(textRenderer, label, px + 14, y + 3, 0xFF777782, false);
                    } else {
                        Module m = en.module;
                        boolean rowHov = mx >= px + 3 && mx < px + panelW - 3 && my >= y && my < y + ROW_H
                                && my >= clipTop && my < clipBottom;
                        if (rowHov) Render2D.round(ctx, px + 3, y, panelW - 6, ROW_H, rowHoverBg());
                        String name = textRenderer.trimToWidth(m.name, Math.max(20, textWidth - 6));
                        ctx.drawText(textRenderer, name, px + 8, y + 5, m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
                        int tx = px + panelW - 7 - 18;
                        drawToggle(ctx, tx, y + 5, m.isEnabled());
                        int hy0 = Math.max(y, clipTop);
                        int hy1 = Math.min(y + ROW_H, clipBottom);
                        if (hy1 > hy0) {
                            final Module fm = m;
                            hits.add(new Hit(px + 3, hy0, panelW - 6, hy1 - hy0, 0, () -> {
                                MenuSoundsModule.fire(fm.isEnabled() ? MenuSounds.Action.DISABLE : MenuSounds.Action.ENABLE);
                                fm.toggle();
                            }));
                            hits.add(new Hit(px + 3, hy0, panelW - 6, hy1 - hy0, 1, () -> {
                                MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                                detailView.openDetail(fm);
                                detailOpen = true;
                            }));
                        }
                    }
                }
                y += eh;
            }
            ctx.disableScissor();

            if (scrollbar) {
                int trackY = clipTop + 3, trackH = Math.max(6, clipBottom - clipTop - 6);
                int thumbH = Math.max(10, (int) (trackH * viewH / (double) contentTotal));
                int thumbY = trackY + (int) ((trackH - thumbH) * sc.fraction());
                ctx.fill(px + panelW - 5, trackY, px + panelW - 3, trackY + trackH, 0x33FFFFFF);
                ctx.fill(px + panelW - 5, thumbY, px + panelW - 3, thumbY + thumbH, 0xAAFFFFFF);
            }
        }

        if (hMax > 0) {
            int barW = Math.min(availableWidth(), width - 40);
            int bx = (width - barW) / 2, by = height - 5;
            ctx.fill(bx, by, bx + barW, by + 2, 0x33FFFFFF);
            int thumbW = Math.max(20, (int) (barW * availableWidth() / (double) total));
            int tx = bx + (int) ((barW - thumbW) * (hMax <= 0 ? 0 : hOff / hMax));
            ctx.fill(tx, by, tx + thumbW, by + 2, 0xAAFFFFFF);
        }
    }

    /** Подсветка строки под курсором: при фоне — полупрозрачная, чтобы картинка просвечивала. */
    private static int rowHoverBg() {
        return MenuBackground.active() ? 0x6626262E : Theme.CARD_HI;
    }

    private int availableWidth() {
        return Math.max(1, width - 20);
    }

    private static int entryHeight(Entry e) {
        return e.type == E_MOD ? ROW_H : e.type == E_TAB ? TAB_H : SUB_H;
    }

    private List<Column> buildColumns(Cat c) {
        List<Column> out = new ArrayList<>();
        if (c.groups.isEmpty()) {
            List<Entry> es = new ArrayList<>();
            for (Module m : MenuVisibility.modules(c.direct)) es.add(new Entry(E_MOD, null, m));
            out.add(new Column("cat:" + c.id, c.title, c.icon, c.id, es));
            return out;
        }
        for (Group g : c.groups) {
            if (!MenuVisibility.groupVisible(c, g)) continue;
            if (g.title.isEmpty()) {
                for (Tab t : g.tabs) {
                    if (!MenuVisibility.tabVisible(c, g, t)) continue;
                    List<Entry> es = new ArrayList<>();
                    for (Module m : MenuVisibility.modules(t.modules)) es.add(new Entry(E_MOD, null, m));
                    addSubEntries(c, g, t, es);
                    if (es.isEmpty()) continue;
                    out.add(new Column(MenuVisibility.tabKey(c, g, t), t.title, groupIcon(t.title), null, es));
                }
            } else {
                List<Entry> es = new ArrayList<>();
                for (Tab t : g.tabs) {
                    if (!MenuVisibility.tabVisible(c, g, t)) continue;
                    es.add(new Entry(E_TAB, t.title, null));
                    for (Module m : MenuVisibility.modules(t.modules)) es.add(new Entry(E_MOD, null, m));
                    addSubEntries(c, g, t, es);
                }
                if (es.isEmpty()) continue;
                out.add(new Column(MenuVisibility.groupKey(c, g), g.title, groupIcon(g.title), null, es));
            }
        }
        return out;
    }

    private void addSubEntries(Cat c, Group g, Tab t, List<Entry> out) {
        for (Tab s : t.subs) {
            if (!MenuVisibility.subVisible(c, g, t, s)) continue;
            out.add(new Entry(E_SUB, "› " + s.title, null));
            for (Module m : MenuVisibility.modules(s.modules)) out.add(new Entry(E_MOD, null, m));
            addSubEntries(c, g, s, out);
        }
    }

    private static String groupIcon(String title) {
        return switch (title) {
            case "Бой", "PvP" -> "g_combat";
            case "Движение" -> "g_movement";
            case "Визуал" -> "g_visual";
            case "Игрок" -> "g_player";
            case "Мир" -> "g_world";
            case "Чат и записи" -> "g_chat";
            case "HUD" -> "g_hud";
            default -> "g_other";
        };
    }

    private void drawToggle(DrawContext ctx, int x, int y, boolean on) {
        Render2D.round(ctx, x, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? x + 10 : x + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
    }

    private void renderSearch(DrawContext ctx, int mx, int my) {
        String q = search.toLowerCase(Locale.ROOT);
        List<Module> found = new ArrayList<>();
        for (Module m : MenuVisibility.modules(ModuleManager.all())) {
            if (m == dev.ocl.client.script.SandboxModule.INSTANCE) continue;
            if (m.name.toLowerCase(Locale.ROOT).contains(q)) found.add(m);
        }
        List<Entry> es = new ArrayList<>();
        for (Module m : found) es.add(new Entry(E_MOD, null, m));
        Column col = new Column("search", "Поиск: " + search, "search", null, es);
        int panelW = Math.min(440, width - 28);
        int px = (width - panelW) / 2;
        int top = panelsTop();
        int panelH = Math.max(60, height - 10 - top);
        Render2D.round(ctx, px, top, panelW, panelH, MenuBackground.panel(0xE61D1D23));
        if (MenuBackground.active()) {
            MenuBackground.drawMasked(ctx, 0, 0, width, height, px + 1, top + 1, panelW - 2, panelH - 2);
        }
        Render2D.round(ctx, px, top, panelW, PANEL_HEAD, MenuBackground.panel(0xE626262E));
        Render2D.outline(ctx, px, top, panelW, panelH, 0x263A3A55);
        Icons.draw(ctx, "search", px + 7, top + 5, 16, Theme.ACCENT);
        ctx.drawText(textRenderer, Text.literal(textRenderer.trimToWidth(col.title, panelW - 40)).formatted(Formatting.BOLD),
                px + 27, top + 9, Theme.TEXT, false);
        panelAreas.add(new PanelArea("search", px, top, panelW, panelH));
        if (found.isEmpty()) {
            ctx.drawText(textRenderer, "Ничего не найдено", px + 10, top + PANEL_HEAD + 10, Theme.TEXT_DIM, false);
            return;
        }
        SmoothScroll sc = scrolls.computeIfAbsent("search", k -> new SmoothScroll());
        int clipTop = top + PANEL_HEAD, clipBottom = top + panelH;
        int total = CONTENT_PAD * 2 + found.size() * ROW_H;
        int viewH = Math.max(1, clipBottom - clipTop);
        double off = sc.update(Math.max(0, total - viewH));
        int y = clipTop + CONTENT_PAD - (int) Math.round(off);
        ctx.enableScissor(px + 1, clipTop, px + panelW - 1, clipBottom);
        boolean scrollbar = total > viewH;
        for (Module m : found) {
            if (y + ROW_H > clipTop && y < clipBottom) {
                boolean rowHov = mx >= px + 3 && mx < px + panelW - 3 && my >= y && my < y + ROW_H
                        && my >= clipTop && my < clipBottom;
                if (rowHov) Render2D.round(ctx, px + 3, y, panelW - 6, ROW_H, rowHoverBg());
                String name = textRenderer.trimToWidth(m.name, panelW - (scrollbar ? 42 : 32));
                ctx.drawText(textRenderer, name, px + 8, y + 5, m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
                drawToggle(ctx, px + panelW - 7 - 18, y + 5, m.isEnabled());
                int hy0 = Math.max(y, clipTop), hy1 = Math.min(y + ROW_H, clipBottom);
                if (hy1 > hy0) {
                    final Module fm = m;
                    hits.add(new Hit(px + 3, hy0, panelW - 6, hy1 - hy0, 0, () -> {
                        MenuSoundsModule.fire(fm.isEnabled() ? MenuSounds.Action.DISABLE : MenuSounds.Action.ENABLE);
                        fm.toggle();
                    }));
                    hits.add(new Hit(px + 3, hy0, panelW - 6, hy1 - hy0, 1, () -> {
                        MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                        detailView.openDetail(fm);
                        detailOpen = true;
                    }));
                }
            }
            y += ROW_H;
        }
        ctx.disableScissor();
        if (scrollbar) {
            int trackY = clipTop + 3, trackH = Math.max(6, clipBottom - clipTop - 6);
            int thumbH = Math.max(10, (int) (trackH * viewH / (double) total));
            int thumbY = trackY + (int) ((trackH - thumbH) * sc.fraction());
            ctx.fill(px + panelW - 5, trackY, px + panelW - 3, trackY + trackH, 0x33FFFFFF);
            ctx.fill(px + panelW - 5, thumbY, px + panelW - 3, thumbY + thumbH, 0xAAFFFFFF);
        }
    }

    private void renderPage(DrawContext ctx, int mx, int my) {
        int top = panelsTop();
        int pw = Math.min(width - 24, 760);
        int ph = Math.max(80, height - top - 12);
        pageX = (width - pw) / 2;
        pageY = top;
        pageW = pw;
        pageH = ph;
        Render2D.round(ctx, pageX, pageY, pageW, pageH, MenuBackground.panel(0xE61D1D23));
        if (MenuBackground.active()) {
            MenuBackground.drawMasked(ctx, 0, 0, width, height, pageX + 1, pageY + 1, pageW - 2, pageH - 2);
        }
        Render2D.outline(ctx, pageX, pageY, pageW, pageH, 0x263A3A55);
        panelAreas.add(new PanelArea("page", pageX, pageY, pageW, pageH));

        var page = cat.pageInstance();
        if (page == null) return;
        int pad = 8;
        pageHasNav = page.usesNav();
        if (pageHasNav) {
            pageNavW = Math.min(124, Math.max(86, pageW / 5));
            pageContentX = pageX + pad + pageNavW + 8;
            pageContentY = pageY + pad;
            pageContentW = Math.max(10, pageX + pageW - pad - pageContentX);
            pageContentH = pageH - pad * 2;
            page.renderNav(new PageContext(ctx, textRenderer, pageX + pad, pageY + pad, pageNavW, pageH - pad * 2), mx, my);
        } else {
            pageNavW = 0;
            pageContentX = pageX + pad;
            pageContentY = pageY + pad;
            pageContentW = pageW - pad * 2;
            pageContentH = pageH - pad * 2;
        }
        page.render(new PageContext(ctx, textRenderer, pageContentX, pageContentY, pageContentW, pageContentH), mx, my);
    }

    // ================================================================ ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (detailView.inDetail()) {
            if (detailView.mouseClicked(mx, my, button)) {
                if (!detailView.inDetail()) detailOpen = false;
                return true;
            }
            if (mx < detailX || mx >= detailX + detailW || my < detailY || my >= detailY + detailH || button == 1) {
                detailView.closeDetail();
                detailOpen = false;
            }
            return true;
        }
        if (menuOpen) {
            menuOpen = false;
            if (button == 0) {
                for (Hit h : menuHits) {
                    if (h.in(mx, my)) {
                        h.action.run();
                        return true;
                    }
                }
            }
            return true;
        }
        searching = false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.button == button && h.in(mx, my)) {
                h.action.run();
                return true;
            }
        }
        if (pageActive()) {
            boolean inPage = mx >= pageX && mx < pageX + pageW && my >= pageY && my < pageY + pageH;
            if (!inPage) {
                cat.pageInstance().blur();
                return true;
            }
            if (pageHasNav && mx >= pageX + 8 && mx < pageX + 8 + pageNavW) {
                if (cat.pageInstance().navClicked(new PageContext(null, textRenderer, pageX + 8, pageY + 8,
                        pageNavW, pageH - 16), mx, my, button)) return true;
            }
            if (cat.pageInstance().mouseClicked(new PageContext(null, textRenderer, pageContentX, pageContentY,
                    pageContentW, pageContentH), mx, my, button)) return true;
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (detailView.inDetail()) return detailView.mouseDragged(mx, my);
        if (pageActive() && cat.pageInstance().mouseDragged(mx, my)) return true;
        return false;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (detailView.inDetail()) detailView.mouseReleased();
        if (pageActive()) cat.pageInstance().mouseReleased();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (detailView.inDetail()) {
            detailView.scroll(vertical);
            return true;
        }
        if (pageActive()) {
            if (mx >= pageX && mx < pageX + pageW && my >= pageY && my < pageY + pageH) {
                cat.pageInstance().scrolled(vertical);
            }
            return true;
        }
        if (Compat.shiftDown() || horizontal != 0) {
            horizontalScroll.scrollBy(-(horizontal != 0 ? horizontal : vertical) * 42);
            return true;
        }
        for (PanelArea a : panelAreas) {
            if (!a.in(mx, my)) continue;
            if (collapsed.contains(a.key)) return true;
            SmoothScroll sc = scrolls.get(a.key);
            if (sc != null) sc.scrollBy(-vertical * 24);
            return true;
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (detailView.inDetail()) {
            if (detailView.keyPressed(keyCode)) return true;
            if (detailView.inDetail() && !detailView.isEditing()) {
                detailView.closeDetail();
                detailOpen = false;
                return true;
            }
            return true;
        }
        if (menuOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            menuOpen = false;
            return true;
        }
        if (searching) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !search.isEmpty()) {
                search = search.substring(0, search.length() - 1);
                scrolls.remove("search");
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                searching = false;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                searching = false;
                return true;
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (pageActive() && cat.pageInstance().keyPressed(keyCode, scanCode, modifiers)) return true;
        return false;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (detailView.inDetail()) return detailView.charTyped(chr);
        if (searching && chr >= 32 && chr != 127 && search.length() < 32) {
            search += chr;
            scrolls.remove("search");
            return true;
        }
        if (pageActive() && cat.pageInstance().charTyped(chr, modifiers)) return true;
        return false;
    }

    @Override
    public void onFilesDropped(List<Path> paths) {
        if (pageActive()) cat.pageInstance().filesDropped(paths);
    }
}
