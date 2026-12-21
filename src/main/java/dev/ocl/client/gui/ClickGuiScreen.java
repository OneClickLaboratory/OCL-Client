package dev.ocl.client.gui;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuLayout;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.MenuOptions;
import dev.ocl.client.gui.menu.MenuSounds;
import dev.ocl.client.gui.menu.MenuVisibility;
import dev.ocl.client.module.misc.MenuSoundsModule;
import dev.ocl.client.gui.menu.MenuModel.Cat;
import dev.ocl.client.gui.menu.MenuModel.Group;
import dev.ocl.client.gui.menu.MenuModel.Kind;
import dev.ocl.client.gui.menu.MenuModel.Menu;
import dev.ocl.client.gui.menu.MenuModel.Tab;
import dev.ocl.client.gui.menu.ModuleListView;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.ClientInfo;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.ServerStatus;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * Главное меню OCL-Client. Движок: слева полоса иконок-категорий, затем колонка навигации
 * (панель «Меню», группы со стрелкой, вкладки, подвкладки), справа функции или страница категории.
 * Структура меню описана в {@link MenuLayout}.
 */
public class ClickGuiScreen extends OclScreen {
    private static final int W = 540, H = 316, STRIP = 26, COL = 140, NAV_COLLAPSED = 30, HEADER_H = 28;
    private static final int GROUP_H = 22, TAB_H = 18, SUB_H = 16, TILE = 22, ICON = 16, ICON_STEP = 26, GICON = 16;
    private static final int PAGE_BG = 0xFF0A0A0D;

    private record NavHit(int x, int y, int w, int h, IntConsumer action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    // выбор переживает закрытие меню
    private static Menu lastMenu;
    private static Cat lastCat;
    private static String lastSearch = "";
    private static final Map<Cat, Tab> LAST_TAB = new HashMap<>();
    private static final Set<Object> OPEN = new HashSet<>();

    private final ModuleListView view = new ModuleListView();
    private final List<NavHit> navHits = new ArrayList<>();
    private final List<NavHit> stripHits = new ArrayList<>();
    private final List<NavHit> dropHits = new ArrayList<>();

    private Menu menu;
    private Cat cat;
    private Tab tab;
    private boolean dropdown;
    private boolean classicMode = MenuOptions.classic();
    private boolean navCollapsed = MenuOptions.navCollapsed();
    private String search = lastSearch;
    private boolean searching;
    private final SmoothScroll navScroll = new SmoothScroll();
    private final SmoothScroll stripScroll = new SmoothScroll();

    private int x0, y0, cx, cy, cw, ch, navTop, navBottom;
    /** Куда вернуться по Esc; null — обычное поведение (закрыть экран). */
    private final Screen parent;

    public ClickGuiScreen() {
        this(null);
    }

    public ClickGuiScreen(Screen parent) {
        super(Text.literal("OCL-Client"));
        this.parent = parent;
        List<Menu> menus = MenuLayout.available();
        menu = lastMenu != null && menus.contains(lastMenu) ? lastMenu : menus.get(0);
        cat = lastCat != null && menu.cats.contains(lastCat) && MenuVisibility.catVisible(lastCat) ? lastCat : firstSelectable(menu);
        tab = cat == null ? null : tabFor(cat);
        MenuSoundsModule.fire(MenuSounds.Action.OPEN);
    }

    private void setSearch(String value) {
        search = value;
        lastSearch = value;
    }

    /** Открыть GUI выбранного в настройках типа: OCL-Classic v1 или OCL-Dropdown v1. */
    public static ClickGuiScreen create(Screen parent) {
        return MenuOptions.dropdownGui() ? new DropdownClickGuiScreen(parent) : new ClickGuiScreen(parent);
    }

    /** Открыть сразу на странице «Аккаунт» (например, кнопкой из главного меню). */
    public static ClickGuiScreen account(Screen parent) {
        ClickGuiScreen screen = create(parent);
        screen.openCategory("account");
        return screen;
    }

    /** Открыть указанную категорию (например, «Настройки» после смены типа GUI). */
    public void openCategory(String id) {
        if (id == null) return;
        for (Menu m : MenuLayout.available()) {
            for (Cat c : m.cats) {
                if (!c.id.equals(id) || !MenuVisibility.catVisible(c) || c.kind == Kind.ACTION) continue;
                menu = m;
                lastMenu = m;
                cat = c;
                lastCat = c;
                tab = c.kind == Kind.TREE ? tabFor(c) : null;
                setSearch("");
                searching = false;
                navScroll.reset();
                view.reset();
                return;
            }
        }
    }

    /** Открыть окно настроек функции (например, из контекстного меню HUD). */
    public void openModuleDetail(Module m) {
        if (m == null) return;
        setSearch("");
        searching = false;
        view.openDetail(m);
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void close() {
        if (parent != null && client != null) client.setScreen(parent);
        else super.close();
    }

    @Override
    public void removed() {
        ConfigManager.save();
        MenuSoundsModule.fire(MenuSounds.Action.CLOSE);
    }

    // ================================================================ выбор

    private static Cat firstSelectable(Menu m) {
        for (Cat c : m.cats) if (c.kind != Kind.ACTION && MenuVisibility.catVisible(c)) return c;
        return null;
    }

    private static Group groupOf(Cat c, Tab t) {
        for (Group g : c.groups) {
            for (Tab x : g.tabs) if (x == t || x.subs.contains(t)) return g;
        }
        return null;
    }

    /** Вкладка или подвкладка ещё показана в меню (не вырезана вместе с родителями). */
    private static boolean tabOk(Cat c, Tab t) {
        for (Group g : c.groups) {
            if (!MenuVisibility.groupVisible(c, g)) continue;
            for (Tab x : g.tabs) {
                if (!MenuVisibility.tabVisible(c, g, x)) continue;
                if (x == t) return true;
                for (Tab sub : x.subs) if (sub == t && MenuVisibility.subVisible(c, g, x, sub)) return true;
            }
        }
        return false;
    }

    private static Tab firstVisibleSub(Cat c, Tab t) {
        Group g = groupOf(c, t);
        if (g == null) return null;
        for (Tab s : t.subs) if (MenuVisibility.subVisible(c, g, t, s)) return s;
        return null;
    }

    /** Вкладка категории: запомненная или первая (раскрывает её группу). Вырезанные пункты пропускаются. */
    private Tab tabFor(Cat c) {
        if (c.kind != Kind.TREE) return null;
        Tab t = LAST_TAB.get(c);
        if (t != null && tabOk(c, t)) return t;
        for (Group g : c.groups) {
            if (!MenuVisibility.groupVisible(c, g)) continue;
            for (Tab first : g.tabs) {
                if (!MenuVisibility.tabVisible(c, g, first)) continue;
                OPEN.add(g);
                if (MenuVisibility.modules(first.modules).isEmpty() && !first.subs.isEmpty()) {
                    Tab sub = firstVisibleSub(c, first);
                    if (sub != null) {
                        OPEN.add(first);
                        return sub;
                    }
                }
                return first;
            }
        }
        return null;
    }

    /** Переключили «старое меню» в настройках: пересобрать меню, оставшись в той же категории. */
    private void switchMode() {
        classicMode = MenuOptions.classic();
        dropdown = false;
        Menu m = MenuLayout.available().get(0);
        String id = cat == null ? "" : cat.id;
        Cat next = null;
        for (Cat c : m.cats) if (c.id.equals(id)) next = c;
        menu = m;
        lastMenu = m;
        cat = next != null ? next : firstSelectable(m);
        lastCat = cat;
        tab = cat == null || cat.kind != Kind.TREE ? null : tabFor(cat);
        navScroll.reset();
        view.reset();
    }

    private void selectMenu(Menu m) {
        if (m != menu) MenuSoundsModule.fire(MenuSounds.Action.SWITCH_MENU);
        menu = m;
        lastMenu = m;
        cat = firstSelectable(m);
        lastCat = cat;
        tab = cat == null ? null : tabFor(cat);
        setSearch("");
        navScroll.reset();
        view.reset();
    }

    private void selectCat(Cat c) {
        if (c.kind == Kind.ACTION) {
            if (client != null) client.setScreen(c.opener.apply(this));
            return;
        }
        if (c != cat) MenuSoundsModule.fire(MenuSounds.Action.SELECT);
        blurPage();
        cat = c;
        lastCat = c;
        tab = tabFor(c);
        setSearch("");
        navScroll.reset();
        view.reset();
    }

    /** Сворачивает раскрытые вкладки, кроме keep и его родителя. */
    private void collapseOthers(Tab keep) {
        if (cat == null) return;
        for (Group g : cat.groups) {
            for (Tab x : g.tabs) {
                if (x != keep && !x.subs.contains(keep)) OPEN.remove(x);
            }
        }
    }

    private void selectTab(Tab t) {
        if (t != tab) MenuSoundsModule.fire(MenuSounds.Action.SELECT);
        collapseOthers(t);
        tab = t;
        if (cat != null) LAST_TAB.put(cat, t);
        view.reset();
    }

    /** ЛКМ по вкладке выбирает её (раскрывая подвкладки), ПКМ раскрывает/закрывает подвкладки. */
    private void tabClick(Tab t, int button) {
        if (button == 1) {
            if (!t.subs.isEmpty() && !OPEN.remove(t)) {
                collapseOthers(t);
                OPEN.add(t);
            }
            return;
        }
        if (!t.subs.isEmpty()) {
            collapseOthers(t);
            OPEN.add(t);
            if (MenuVisibility.modules(t.modules).isEmpty()) {
                Tab fs = cat == null ? null : firstVisibleSub(cat, t);
                if (fs != null && !t.subs.contains(tab)) selectTab(fs);
                return;
            }
        }
        selectTab(t);
    }

    /** ПКМ по группе раскрывает/закрывает её, ЛКМ только раскрывает. */
    private void groupClick(Group g, int button) {
        if (button == 1) {
            if (!OPEN.remove(g)) OPEN.add(g);
        } else {
            OPEN.add(g);
        }
    }

    private void blurPage() {
        if (cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null) cat.pageInstance().blur();
    }

    // ================================================================ содержимое

    private List<Module> contentModules() {
        if (!search.isEmpty()) {
            String q = search.toLowerCase(Locale.ROOT);
            List<Module> r = new ArrayList<>();
            for (Module m : MenuVisibility.modules(ModuleManager.all())) if (m != dev.ocl.client.script.SandboxModule.INSTANCE && m.name.toLowerCase(Locale.ROOT).contains(q)) r.add(m);
            return r;
        }
        if (cat == null) return MenuVisibility.modules(menu.direct);
        if (cat.kind != Kind.TREE) return List.of();
        if (navCollapsed) {
            Group g = groupOf(cat, tab);
            if (g != null) {
                Set<Module> seen = new LinkedHashSet<>();
                for (Tab t : g.tabs) if (MenuVisibility.tabVisible(cat, g, t)) collectTab(cat, g, t, seen);
                return new ArrayList<>(seen);
            }
        }
        if (tab != null) return MenuVisibility.modules(tab.modules);
        return MenuVisibility.modules(cat.direct);
    }

    private String title() {
        if (!search.isEmpty()) return "Поиск: " + search;
        if (cat == null) return menu.title;
        if (cat.kind != Kind.TREE) return cat.title;
        if (navCollapsed) {
            Group g = groupOf(cat, tab);
            if (g != null && !g.title.isEmpty()) return g.title;
        }
        if (tab == null) return cat.title;
        for (Group g : cat.groups) {
            for (Tab t : g.tabs) if (t.subs.contains(tab)) return t.title + " › " + tab.title;
        }
        return tab.title;
    }

    // ================================================================ отрисовка

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (classicMode != MenuOptions.classic()) switchMode();
        if (navCollapsed != MenuOptions.navCollapsed()) {
            navCollapsed = MenuOptions.navCollapsed();
            navScroll.reset();
        }
        x0 = (width - W) / 2;
        y0 = Math.max(34, (height - H) / 2);
        int navW = navWidth();
        cx = x0 + STRIP + navW + 10;
        cy = y0 + HEADER_H + 22;
        cw = W - STRIP - navW - 20;
        ch = H - HEADER_H - 32;
        navTop = y0 + HEADER_H + 6;
        navBottom = y0 + H - (navCollapsed ? 54 : 34);
        navHits.clear();
        stripHits.clear();
        dropHits.clear();

        boolean overDrop = dropdown;
        int mx = overDrop ? -9999 : mouseX, my = overDrop ? -9999 : mouseY;

        ctx.fill(0, 0, width, height, 0x80000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.bg());
        boolean bg = MenuBackground.draw(ctx, x0, y0, W, H);
        ctx.fill(x0 + 1, y0 + HEADER_H, x0 + STRIP, y0 + H - 1, bg ? 0xB00A0A0D : PAGE_BG);
        ctx.fill(x0 + STRIP, y0 + HEADER_H, x0 + STRIP + navW, y0 + H - 1, bg ? 0x990E0E11 : Theme.sidebar());

        drawHeader(ctx, bg, mx, my);
        if (!classicMode) drawTopBar(ctx, mx, my);
        drawStrip(ctx, mx, my);
        drawNav(ctx, mx, my);
        if (pageNavActive()) cat.pageInstance().renderNav(pageNavContext(ctx), mx, my);
        drawBottomLeft(ctx, mx, my);

        // заголовок и содержимое
        ctx.drawText(textRenderer, Text.literal(title()).formatted(Formatting.BOLD), cx, y0 + HEADER_H + 7, Theme.TEXT, false);
        if (search.isEmpty() && cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null) {
            cat.pageInstance().render(new PageContext(ctx, textRenderer, cx, cy, cw, ch), mx, my);
        } else {
            String empty = cat != null && cat.kind == Kind.TREE && tab == null && cat.direct.isEmpty()
                    ? ("scripts".equals(cat.id) ? "Модулей пока нет: создай первый в категории «Создание модулей»" : "Выбери вкладку слева")
                    : "Здесь пока нет функций";
            view.render(ctx, textRenderer, contentModules(), cx, cy, cw, ch, mx, my, empty);
        }

        if (dropdown) drawDropdown(ctx, mouseX, mouseY);
    }

    /** Шапка окна: логотип, название с версией, статус подключения к серверу. */
    private void drawHeader(DrawContext ctx, boolean bg, int mx, int my) {
        int bot = y0 + HEADER_H;
        ctx.fill(x0 + 1, y0 + 1, x0 + W - 1, bot, bg ? 0xC0141418 : 0xFF17171C);
        ctx.fill(x0 + 1, bot - 1, x0 + W - 1, bot, 0x22FFFFFF);

        int lx = x0 + 8, ly = y0 + (HEADER_H - 20) / 2 + 1;
        Icons.draw(ctx, "logo", lx, ly, 20, 0xFFFFFFFF);

        int tx = lx + 20 + 7;
        Text title = Text.literal(ClientInfo.NAME).formatted(Formatting.BOLD);
        ctx.drawText(textRenderer, title, tx, y0 + 6, Theme.TEXT, false);
        String sub = ClientInfo.VERSION + " \u2022 " + ClientInfo.CHANNEL;
        Compat.push(ctx);
        Compat.translate(ctx, tx, y0 + 17, 0);
        Compat.scale(ctx, 0.75, 0.75, 1);
        ctx.drawText(textRenderer, sub, 0, 0, Theme.TEXT_DIM, false);
        Compat.pop(ctx);

        int tw = Math.max(textRenderer.getWidth(title), (int) (textRenderer.getWidth(sub) * 0.75f));
        int dx = tx + tw + 10;
        ctx.fill(dx, y0 + 7, dx + 1, bot - 7, 0x30FFFFFF);

        boolean online = ServerStatus.isOnline();
        int color = online ? 0xFF3DDC5A : 0xFFE5484D;
        Render2D.round(ctx, dx + 9, y0 + (HEADER_H - 6) / 2, 6, 6, color);
        ctx.drawText(textRenderer, online ? "Онлайн" : "Оффлайн", dx + 20, y0 + (HEADER_H - 8) / 2 + 1,
                online ? Theme.TEXT : color, false);

        // поле поиска справа (тот же поиск, что и внизу слева)
        int sw = 150, sh = 18, sx = x0 + W - 8 - sw, sy = y0 + (HEADER_H - sh) / 2;
        boolean shov = mx >= sx && mx < sx + sw && my >= sy && my < sy + sh;
        Render2D.round(ctx, sx, sy, sw, sh, searching ? Theme.CARD_HI : shov ? 0xFF202027 : Theme.CARD);
        boolean empty = search.isEmpty() && !searching;
        Icons.draw(ctx, "search", sx + 3, sy + (sh - 16) / 2, 16, empty ? Theme.TEXT_DIM : Theme.TEXT);
        String shown = empty ? "Поиск..." : search + (searching && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
        ctx.enableScissor(sx + 22, sy, sx + sw - 3, sy + sh);
        int textW = textRenderer.getWidth(shown);
        int textX = textW > sw - 26 ? sx + sw - 4 - textW : sx + 23;
        ctx.drawText(textRenderer, shown, textX, sy + 5, empty ? Theme.TEXT_DIM : Theme.TEXT, false);
        ctx.disableScissor();
        navHits.add(new NavHit(sx, sy, sw, sh, b -> searching = true));
    }

    /** Панель выбора меню в самом верху экрана. */
    private void drawTopBar(DrawContext ctx, int mx, int my) {
        int pw = 190, ph = 20, px = (width - pw) / 2, py = 6;
        boolean hov = mx >= px && mx < px + pw && my >= py && my < py + ph;
        Render2D.round(ctx, px, py, pw, ph, hov || dropdown ? 0xF0262630 : 0xF0141418);
        ctx.fill(px + 2, py + ph - 1, px + pw - 2, py + ph, 0x40FFFFFF);
        ctx.drawText(textRenderer, "Меню", px + 8, py + 6, Theme.TEXT_DIM, false);
        String cur = menu.title;
        ctx.drawText(textRenderer, cur, px + pw - 18 - textRenderer.getWidth(cur), py + 6, Theme.TEXT, false);
        ctx.drawText(textRenderer, dropdown ? "▴" : "▾", px + pw - 12, py + 6, Theme.TEXT_DIM, false);
        navHits.add(new NavHit(px, py, pw, ph, b -> { if (b == 0) dropdown = !dropdown; }));
    }

    private void drawStrip(DrawContext ctx, int mx, int my) {
        int count = 0;
        for (Cat c : menu.cats) if (MenuVisibility.catVisible(c)) count++;
        int top = y0 + HEADER_H, bottom = y0 + H - 1;
        // иконок может быть больше, чем помещается по высоте (старое меню собирает категории всех меню) — полоса скроллится
        double max = Math.max(0, count * ICON_STEP + 4 - (bottom - top));
        int offset = (int) stripScroll.update(max);
        ctx.enableScissor(x0 + 1, top, x0 + STRIP, bottom);
        int n = 0;
        for (Cat c : menu.cats) {
            if (!MenuVisibility.catVisible(c)) continue;
            int i = n++;
            int x = x0 + 2, y = top + 4 + i * ICON_STEP - offset;
            if (y + TILE < top || y > bottom) continue;
            boolean sel = c == cat && search.isEmpty();
            boolean hov = mx >= x && mx < x + TILE && my >= Math.max(y, top) && my < Math.min(y + TILE, bottom);
            int tileBg = sel ? 0xFF22222A : hov ? MenuBackground.panel(Theme.CARD_HI) : MenuBackground.panel(Theme.CARD);
            Render2D.round(ctx, x, y, TILE, TILE, tileBg);
            Icons.drawCategory(ctx, c.id, c.icon, x + (TILE - ICON) / 2, y + (TILE - ICON) / 2, ICON,
                    sel ? 0xFFFFFFFF : hov ? 0xFFDDDDDD : 0xFF9A9AA2);
            int hy = Math.max(y, top), hh = Math.min(y + TILE, bottom) - hy;
            stripHits.add(new NavHit(x, hy, TILE, hh, b -> { if (b == 0) selectCat(c); }));
        }
        ctx.disableScissor();
        if (max > 0) {
            int trackH = bottom - top - 4;
            int thumbH = Math.max(12, (int) (trackH * (bottom - top) / (double) (bottom - top + max)));
            int thumbY = top + 2 + (int) ((trackH - thumbH) * stripScroll.fraction());
            ctx.fill(x0 + STRIP - 3, thumbY, x0 + STRIP - 1, thumbY + thumbH, 0x66FFFFFF);
        }
    }

    private int navWidth() {
        return navCollapsed ? NAV_COLLAPSED : COL;
    }

    private void toggleNav() {
        navCollapsed = !navCollapsed;
        MenuOptions.setNavCollapsed(navCollapsed);
        navScroll.reset();
    }

    private void selectGroup(Group g) {
        if (cat == null || groupOf(cat, tab) == g) return;
        for (Tab t : g.tabs) {
            if (!MenuVisibility.tabVisible(cat, g, t)) continue;
            if (MenuVisibility.modules(t.modules).isEmpty() && !t.subs.isEmpty()) {
                Tab sub = firstVisibleSub(cat, t);
                if (sub != null) {
                    OPEN.add(t);
                    OPEN.add(g);
                    selectTab(sub);
                    return;
                }
            }
            OPEN.add(g);
            selectTab(t);
            return;
        }
    }

    private void drawNav(DrawContext ctx, int mx, int my) {
        int x = x0 + STRIP;

        if (cat == null || cat.kind != Kind.TREE || !search.isEmpty()) return;
        if (navCollapsed) {
            drawNavCollapsed(ctx, x, mx, my);
            return;
        }

        // группы / вкладки / подвкладки
        int total = 0;
        for (Group g : cat.groups) {
            if (!MenuVisibility.groupVisible(cat, g)) continue;
            boolean flat = g.title.isEmpty();
            if (!flat) total += GROUP_H + 2;
            if (!flat && !OPEN.contains(g)) continue;
            for (Tab t : g.tabs) {
                if (!MenuVisibility.tabVisible(cat, g, t)) continue;
                total += TAB_H + 1;
                if (t.subs.isEmpty() || !OPEN.contains(t)) continue;
                for (Tab s : t.subs) if (MenuVisibility.subVisible(cat, g, t, s)) total += SUB_H + 1;
            }
        }
        double max = Math.max(0, total - (navBottom - navTop));
        int offset = (int) navScroll.update(max);

        ctx.enableScissor(x0 + STRIP, navTop, x0 + STRIP + COL, navBottom);
        int y = navTop - offset;
        for (Group g : cat.groups) {
            if (!MenuVisibility.groupVisible(cat, g)) continue;
            boolean flat = g.title.isEmpty();
            boolean open = flat || OPEN.contains(g);
            if (!flat) drawGroupRow(ctx, x + 6, y, COL - 12, GROUP_H, g, open, g == groupOf(cat, tab), mx, my);
            if (!flat) y += GROUP_H + 2;
            if (!open) continue;
            for (Tab t : g.tabs) {
                if (!MenuVisibility.tabVisible(cat, g, t)) continue;
                boolean tOpen = !t.subs.isEmpty() && OPEN.contains(t);
                boolean sel = tab == t;
                drawRow(ctx, x + (flat ? 6 : 12), y, COL - (flat ? 12 : 18), TAB_H, t.title, t.subs.isEmpty() ? null : (tOpen ? "▴" : "▾"),
                        sel ? Theme.CARD_HI : 0x00000000, sel ? Theme.TEXT : 0xFFB4B4BE, sel, mx, my, b -> tabClick(t, b));
                y += TAB_H + 1;
                if (!tOpen) continue;
                for (Tab s : t.subs) {
                    if (!MenuVisibility.subVisible(cat, g, t, s)) continue;
                    boolean ss = tab == s;
                    drawRow(ctx, x + 20, y, COL - 26, SUB_H, s.title, null,
                            ss ? 0x40FFFFFF : 0x1CFFFFFF, ss ? Theme.TEXT : Theme.TEXT_DIM, ss, mx, my, b -> { if (b == 0) selectTab(s); });
                    y += SUB_H + 1;
                }
            }
        }
        ctx.disableScissor();
    }

    /** Свёрнутый список: только иконки групп, без названий, вкладок и подвкладок. */
    private void drawNavCollapsed(DrawContext ctx, int x, int mx, int my) {
        List<Group> groups = new ArrayList<>();
        for (Group g : cat.groups) if (MenuVisibility.groupVisible(cat, g)) groups.add(g);
        double max = Math.max(0, groups.size() * ICON_STEP + 4 - (navBottom - navTop));
        int offset = (int) navScroll.update(max);

        ctx.enableScissor(x, navTop, x + NAV_COLLAPSED, navBottom);
        Group active = groupOf(cat, tab);
        int tx = x + (NAV_COLLAPSED - TILE) / 2;
        int y = navTop + 4 - offset;
        for (Group g : groups) {
            if (y + TILE < navTop || y > navBottom) {
                y += ICON_STEP;
                continue;
            }
            boolean sel = g == active;
            boolean hov = mx >= tx && mx < tx + TILE && my >= Math.max(y, navTop) && my < Math.min(y + TILE, navBottom);
            int tileBg = sel ? 0xFF22222A : hov ? MenuBackground.panel(Theme.CARD_HI) : MenuBackground.panel(Theme.CARD);
            Render2D.round(ctx, tx, y, TILE, TILE, tileBg);
            Icons.draw(ctx, groupIcon(g.title), tx + (TILE - ICON) / 2, y + (TILE - ICON) / 2, ICON,
                    sel ? 0xFFFFFFFF : hov ? 0xFFDDDDE4 : 0xFF9A9AA6);
            int top = Math.max(y, navTop), bot = Math.min(y + TILE, navBottom);
            navHits.add(new NavHit(tx, top, TILE, bot - top, b -> selectGroup(g)));
            y += ICON_STEP;
        }
        ctx.disableScissor();
    }

    /** Собрать видимые функции группы с учётом вкладок и подвкладок. */
    private static void collectTab(Cat c, Group g, Tab t, Set<Module> seen) {
        for (Module m : MenuVisibility.modules(t.modules)) seen.add(m);
        for (Tab s : t.subs) {
            if (!MenuVisibility.subVisible(c, g, t, s)) continue;
            for (Module m : MenuVisibility.modules(s.modules)) seen.add(m);
            collectSub(c, g, t, s, seen);
        }
    }

    private static void collectSub(Cat c, Group g, Tab t, Tab s, Set<Module> seen) {
        for (Module m : MenuVisibility.modules(s.modules)) seen.add(m);
        for (Tab sub : s.subs) {
            if (!MenuVisibility.subVisible(c, g, t, sub)) continue;
            collectSub(c, g, t, sub, seen);
        }
    }

    private static int countGroup(Cat c, Group g) {
        Set<Module> seen = new HashSet<>();
        for (Tab t : g.tabs) if (MenuVisibility.tabVisible(c, g, t)) collectTab(c, g, t, seen);
        return seen.size();
    }

    private static String groupIcon(String title) {
        return switch (title) {
            case "Бой" -> "g_combat";
            case "Движение" -> "g_movement";
            case "Визуал" -> "g_visual";
            case "Игрок" -> "g_player";
            case "Мир" -> "g_world";
            case "Чат и записи" -> "g_chat";
            case "HUD" -> "g_hud";
            default -> "g_other";
        };
    }

    /** Шеврон 5×3: вниз (группа закрыта) или вверх (открыта). */
    private static void chevron(DrawContext ctx, int x, int y, boolean up, int color) {
        for (int i = 0; i < 3; i++) {
            int yy = up ? y + 2 - i : y + i;
            ctx.fill(x + i, yy, x + i + 1, yy + 1, color);
            ctx.fill(x + 4 - i, yy, x + 5 - i, yy + 1, color);
        }
    }

    /** Строка группы: иконка, название, число функций и шеврон. current — в группе выбрана текущая вкладка. */
    private void drawGroupRow(DrawContext ctx, int x, int y, int w, int h, Group g, boolean open, boolean current, int mx, int my) {
        if (!(y + h > navTop && y < navBottom)) return;
        boolean hov = mx >= x && mx < x + w && my >= Math.max(y, navTop) && my < Math.min(y + h, navBottom);
        int base = current ? Theme.CARD_HI : MenuBackground.panel(Theme.CARD);
        Render2D.round(ctx, x, y, w, h, hov ? brighten(base) : base);
        Icons.draw(ctx, groupIcon(g.title), x + 6, y + (h - GICON) / 2, GICON, current ? 0xFFFFFFFF : hov ? 0xFFDDDDE4 : 0xFF9A9AA6);
        String num = MenuOptions.counts() ? Integer.toString(cat == null ? 0 : countGroup(cat, g)) : null;
        int right = num == null ? x + w - 17 : x + w - 17 - textRenderer.getWidth(num);
        int labelX = x + 6 + GICON + 5;
        String label = textRenderer.trimToWidth(g.title, Math.max(10, right - 4 - labelX));
        ctx.drawText(textRenderer, label, labelX, y + (h - 8) / 2 + 1, current ? Theme.TEXT : 0xFFD0D0D8, false);
        if (num != null) ctx.drawText(textRenderer, num, right, y + (h - 8) / 2 + 1, current ? Theme.ACCENT : Theme.TEXT_DIM, false);
        chevron(ctx, x + w - 12, y + (h - 3) / 2, open, current ? Theme.ACCENT : Theme.TEXT_DIM);
        int top = Math.max(y, navTop), bot = Math.min(y + h, navBottom);
        navHits.add(new NavHit(x, top, w, bot - top, b -> groupClick(g, b)));
    }

    private void drawRow(DrawContext ctx, int x, int y, int w, int h, String label, String arrow, int bg, int fg,
                         boolean selected, int mx, int my, IntConsumer action) {
        boolean visible = y + h > navTop && y < navBottom;
        if (!visible) return;
        boolean hov = mx >= x && mx < x + w && my >= Math.max(y, navTop) && my < Math.min(y + h, navBottom);
        int fill = bg;
        if (hov && (bg >>> 24) == 0) fill = 0x14FFFFFF;
        else if (hov) fill = brighten(bg);
        if ((fill >>> 24) != 0) Render2D.round(ctx, x, y, w, h, fill);
        int labelX = x + 8;
        String shown = textRenderer.trimToWidth(label, Math.max(10, w - (arrow != null ? 26 : 16)));
        ctx.drawText(textRenderer, shown, labelX, y + (h - 8) / 2 + 1, fg, false);
        if (arrow != null) ctx.drawText(textRenderer, arrow, x + w - 12, y + (h - 8) / 2 + 1, Theme.TEXT_DIM, false);
        int top = Math.max(y, navTop), bot = Math.min(y + h, navBottom);
        navHits.add(new NavHit(x, top, w, bot - top, action));
    }

    private static int brighten(int argb) {
        int a = argb >>> 24, r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        return (Math.min(255, a + 0x18) << 24) | (Math.min(255, r + 10) << 16) | (Math.min(255, g + 10) << 8) | Math.min(255, b + 10);
    }

    private void drawBottomLeft(DrawContext ctx, int mx, int my) {
        int x = x0 + STRIP;
        int hy = y0 + H - 28, bh = 18;

        if (navCollapsed) {
            int bx = x + (NAV_COLLAPSED - TILE) / 2;
            // редактор HUD (только иконка)
            int iconY = hy - 24;
            boolean hov = mx >= bx && mx < bx + TILE && my >= iconY && my < iconY + bh;
            Render2D.round(ctx, bx, iconY, TILE, bh, hov ? Theme.ACCENT : Theme.CARD_HI);
            Icons.draw(ctx, "pencil", bx + (TILE - 16) / 2, iconY + 1, 16, Theme.TEXT);
            navHits.add(new NavHit(bx, iconY, TILE, bh, b -> { if (b == 0 && client != null) client.setScreen(new HudEditorScreen()); }));
            // развернуть вкладки
            drawNavToggle(ctx, bx, hy, TILE, bh, mx, my, false);
            return;
        }

        // редактор HUD
        int gap = 4, tw = 20;
        int hx = x + 8, hw = COL - 16 - tw - gap;
        boolean hov = mx >= hx && mx < hx + hw && my >= hy && my < hy + bh;
        Render2D.round(ctx, hx, hy, hw, bh, hov ? Theme.ACCENT : Theme.CARD_HI);
        Icons.draw(ctx, "pencil", hx + 4, hy + (bh - 16) / 2, 16, Theme.TEXT);
        String label = textRenderer.trimToWidth("Редактор HUD", hw - 26);
        ctx.drawText(textRenderer, label, hx + 24, hy + 5, Theme.TEXT, false);
        navHits.add(new NavHit(hx, hy, hw, bh, b -> { if (b == 0 && client != null) client.setScreen(new HudEditorScreen()); }));
        // свернуть вкладки в иконки
        drawNavToggle(ctx, hx + hw + gap, hy, tw, bh, mx, my, true);
    }

    private void drawNavToggle(DrawContext ctx, int x, int y, int w, int h, int mx, int my, boolean pointLeft) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : Theme.CARD_HI);
        sideChevron(ctx, x + (w - 5) / 2, y + (h - 7) / 2, !pointLeft, hov ? Theme.TEXT : 0xFFB4B4BE);
        navHits.add(new NavHit(x, y, w, h, b -> { if (b == 0) toggleNav(); }));
    }

    /** Треугольная стрелка 5×7: влево для сворачивания, вправо для разворачивания. */
    private static void sideChevron(DrawContext ctx, int x, int y, boolean right, int color) {
        for (int i = 0; i < 4; i++) {
            int xx = right ? x + i : x + 3 - i;
            ctx.fill(xx, y + 3 - i, xx + 1, y + 4 + i, color);
        }
    }

    private void drawDropdown(DrawContext ctx, int mx, int my) {
        int pw = 190, px = (width - pw) / 2, py = 28;
        List<Menu> menus = MenuLayout.available();
        int h = menus.size() * 18 + 4;
        Render2D.round(ctx, px, py, pw, h, 0xFF1A1A20);
        for (int i = 0; i < menus.size(); i++) {
            Menu m = menus.get(i);
            int ry = py + 2 + i * 18;
            boolean hov = mx >= px && mx < px + pw && my >= ry && my < ry + 18;
            if (hov) Render2D.round(ctx, px + 2, ry, pw - 4, 18, Theme.CARD_HI);
            if (m == menu) ctx.fill(px + 2, ry + 3, px + 4, ry + 15, Theme.ACCENT);
            ctx.drawText(textRenderer, m.title, px + 10, ry + 5, m == menu ? Theme.TEXT : 0xFFB4B4BE, false);
            dropHits.add(new NavHit(px, ry, pw, 18, b -> selectMenu(m)));
        }
    }

    // ================================================================ ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        searching = false;

        if (dropdown) {
            dropdown = false;
            for (NavHit h : dropHits) if (h.in(mx, my)) { h.action().accept(button); break; }
            return true;
        }

        boolean inContent = mx >= cx && mx < cx + cw && my >= cy && my < cy + ch;
        if (!inContent) {
            blurPage();
            view.closeDropdown();
        }

        if (button == 0) for (NavHit h : stripHits) if (h.in(mx, my)) { h.action().accept(button); return true; }
        if (button <= 1) {
            for (NavHit h : navHits) {
                if (!h.in(mx, my)) continue;
                h.action().accept(button);
                return true;
            }
        }

        if (pageNavActive() && cat.pageInstance().navClicked(pageNavContext(null), mx, my, button)) return true;

        if (inContent) {
            if (search.isEmpty() && cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null) {
                if (cat.pageInstance().mouseClicked(new PageContext(null, textRenderer, cx, cy, cw, ch), mx, my, button)) return true;
            } else if (view.mouseClicked(mx, my, button)) {
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (view.mouseDragged(mx, my)) return true;
        if (pageActive() && cat.pageInstance().mouseDragged(mx, my)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        view.mouseReleased();
        if (pageActive()) cat.pageInstance().mouseReleased();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (mx >= x0 && mx < x0 + STRIP) {
            stripScroll.scrollBy(-vertical * 24);
            return true;
        }
        if (mx >= x0 + STRIP && mx < x0 + STRIP + navWidth()) {
            navScroll.scrollBy(-vertical * 20);
            return true;
        }
        if (search.isEmpty() && cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null) {
            return cat.pageInstance().scrolled(vertical);
        }
        view.scroll(vertical);
        return true;
    }

    private boolean pageActive() {
        return search.isEmpty() && cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null;
    }

    /** У страницы есть собственные вкладки в левой колонке навигации. */
    private boolean pageNavActive() {
        return pageActive() && cat.pageInstance().usesNav();
    }

    private PageContext pageNavContext(DrawContext ctx) {
        return new PageContext(ctx, textRenderer, x0 + STRIP, navTop, navWidth(), navBottom - navTop);
    }

    @Override
    public void onFilesDropped(List<Path> paths) {
        if (pageActive()) cat.pageInstance().filesDropped(paths);
        // .wav, брошенный на меню, попадает в папку звуков
        boolean added = false;
        for (Path p : paths) {
            String name = p.getFileName().toString();
            if (!name.toLowerCase(Locale.ROOT).endsWith(".wav") || !Files.isRegularFile(p)) continue;
            try {
                Files.copy(p, MenuSounds.dir().toPath().resolve(name), StandardCopyOption.REPLACE_EXISTING);
                added = true;
            } catch (Exception ignored) {}
        }
        if (added) {
            MenuSoundsModule.refreshIfOpened();
            dev.ocl.client.util.Toasts.push("Звук добавлен — выбери его в «Звуки меню»");
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdown && keyCode == GLFW.GLFW_KEY_ESCAPE) { dropdown = false; return true; }
        if (view.keyPressed(keyCode)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !searching && view.inDetail() && !view.isEditing()) { view.closeDetail(); return true; }
        if (search.isEmpty() && cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null
                && cat.pageInstance().keyPressed(keyCode, scanCode, modifiers)) return true;
        if (searching) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !search.isEmpty()) {
                setSearch(search.substring(0, search.length() - 1));
                view.reset();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER) {
                searching = false;
                return true;
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (view.charTyped(chr)) return true;
        if (search.isEmpty() && !searching && cat != null && cat.kind == Kind.PAGE && cat.pageInstance() != null
                && cat.pageInstance().charTyped(chr, modifiers)) return true;
        if (searching && chr >= 32 && search.length() < 20) {
            setSearch(search + chr);
            view.reset();
            return true;
        }
        return super.charTyped(chr, modifiers);
    }
}
