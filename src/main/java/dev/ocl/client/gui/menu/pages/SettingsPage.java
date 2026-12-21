package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.MenuOptions;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Настройки меню: вкладки «Меню», «Иконки» и «Фон» в левой колонке. */
public final class SettingsPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int ROW_GAP = 34;
    private static final int ITEM_H = 16;
    private static final int NAV_ROW_H = 22;
    private static final int NAV_ROW_STEP = 24;
    private static final int NAV_TILE = 22;
    private static final int NAV_ICON = 16;
    private static final int NAV_ICON_STEP = 26;
    private static final String[] TABS = {"Меню", "Иконки", "Фон"};
    private static final String[] GUI_TYPES = {MenuOptions.GUI_CLASSIC, MenuOptions.GUI_DROPDOWN};
    private static final int GUI_ITEM_H = 18;
    private static final String[] TAB_ICONS = {"tab_menu", "tab_icons", "tab_bg"};

    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> navHits = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private final SmoothScroll bgScroll = new SmoothScroll();
    private List<String> files = List.of();
    private final List<String> bgOptions = new ArrayList<>();
    private long lastScan;
    private int contentHeight;
    private boolean dragging;
    private int sx, sw, sy;
    private boolean scaleDragging;
    private int scX, scY, scW;

    private int tab;
    private boolean bgOpen;
    private boolean guiOpen;
    private int guiRowX, guiRowY, guiRowW, guiX, guiY, guiW, guiH;
    private int bgRowX, bgRowY, bgRowW;
    private int bgX, bgY, bgW, bgH, bgVisible;
    private double bgMax;

    // color picker своего цвета фона
    private float pickHue, pickSat, pickVal;
    private int pickSyncRgb = -1;
    private int pickDrag;
    private int pickSqX, pickSqY, pickSqS, pickBarX, pickBarY, pickBarW, pickBarH;

    // ================================================================ вкладки в навигации

    @Override
    public boolean usesNav() { return true; }

    @Override
    public void renderNav(PageContext nav, int mx, int my) {
        DrawContext ctx = nav.ctx();
        TextRenderer tr = nav.tr();
        navHits.clear();
        ctx.enableScissor(nav.x(), nav.y(), nav.x() + nav.w(), nav.y() + nav.h());
        if (nav.w() >= 80) {
            int rx = nav.x() + 6, rw = nav.w() - 12;
            int ry = nav.y() + 4;
            for (int i = 0; i < TABS.length; i++) {
                boolean sel = tab == i;
                boolean hov = mx >= rx && mx < rx + rw && my >= ry && my < ry + NAV_ROW_H;
                int base = sel ? Theme.CARD_HI : MenuBackground.panel(Theme.CARD);
                Render2D.round(ctx, rx, ry, rw, NAV_ROW_H, sel || hov ? Theme.CARD_HI : base);
                Icons.draw(ctx, TAB_ICONS[i], rx + 6, ry + (NAV_ROW_H - NAV_ICON) / 2, NAV_ICON,
                        sel ? 0xFFFFFFFF : hov ? 0xFFDDDDE4 : 0xFF9A9AA6);
                String label = tr.trimToWidth(TABS[i], rw - 36);
                ctx.drawText(tr, label, rx + 28, ry + (NAV_ROW_H - 8) / 2 + 1,
                        sel ? Theme.TEXT : hov ? 0xFFDDDDE4 : 0xFFD0D0D8, false);
                final int idx = i;
                navHits.add(new Hit(rx, ry, rw, NAV_ROW_H, () -> switchTab(idx)));
                ry += NAV_ROW_STEP;
            }
        } else {
            int tx = nav.x() + (nav.w() - NAV_TILE) / 2;
            int ty = nav.y() + 4;
            for (int i = 0; i < TABS.length; i++) {
                boolean sel = tab == i;
                boolean hov = mx >= tx && mx < tx + NAV_TILE && my >= ty && my < ty + NAV_TILE;
                int tileBg = sel ? 0xFF22222A : hov ? MenuBackground.panel(Theme.CARD_HI) : MenuBackground.panel(Theme.CARD);
                Render2D.round(ctx, tx, ty, NAV_TILE, NAV_TILE, tileBg);
                Icons.draw(ctx, TAB_ICONS[i], tx + (NAV_TILE - NAV_ICON) / 2, ty + (NAV_TILE - NAV_ICON) / 2, NAV_ICON,
                        sel ? 0xFFFFFFFF : hov ? 0xFFDDDDE4 : 0xFF9A9AA6);
                final int idx = i;
                navHits.add(new Hit(tx, ty, NAV_TILE, NAV_TILE, () -> switchTab(idx)));
                ty += NAV_ICON_STEP;
            }
        }
        ctx.disableScissor();
    }

    @Override
    public boolean navClicked(PageContext nav, double mx, double my, int button) {
        if (button != 0) return false;
        for (Hit h : navHits) {
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        return false;
    }

    private void switchTab(int idx) {
        if (tab == idx) return;
        if (dragging || scaleDragging || pickDrag != 0) MenuBackground.saveSettings();
        tab = idx;
        bgOpen = false;
        guiOpen = false;
        pickDrag = 0;
        dragging = false;
        scaleDragging = false;
        // геометрия ползунков старой вкладки не должна ловить клики на новой
        sx = sw = sy = 0;
        scX = scY = scW = 0;
        pickSqS = pickBarH = 0;
        scroll.reset();
        contentHeight = 0;
    }

    // ================================================================ содержимое

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        if (tab != 2) {
            // на других вкладках ползунки фона не должны быть активны
            sx = sw = sy = 0;
            scX = scY = scW = 0;
            pickSqS = pickBarH = 0;
            dragging = false;
            scaleDragging = false;
            pickDrag = 0;
        }
        long now = System.currentTimeMillis();
        if (now - lastScan > 1000) {
            List<String> prev = files;
            files = MenuBackground.files();
            if (!files.equals(prev)) bgScroll.update(0);
            lastScan = now;
        }

        int x = c.x(), viewTop = c.y(), viewH = c.h(), w = c.w();
        int offset = (int) scroll.update(Math.max(0, contentHeight - viewH));
        int y = viewTop - offset;

        ctx.enableScissor(x, viewTop, x + w, viewTop + viewH);
        if (tab == 0) {
            renderGuiTypeSelector(ctx, tr, x, y, w, mx, my);
            y += ROW_GAP;

            // переключатель старого меню
            toggle(ctx, tr, x, y, w, "Использовать старое меню",
                    "Только категории и вкладки: без групп, подвкладок и выбора меню",
                    MenuOptions.classic(), () -> MenuOptions.setClassic(!MenuOptions.classic()));
            y += ROW_GAP;

            // показ количества функций у групп
            toggle(ctx, tr, x, y, w, "Показывать количество функций",
                    "Счётчики функций у групп в меню",
                    MenuOptions.counts(), () -> MenuOptions.setCounts(!MenuOptions.counts()));
            y += ROW_GAP;

            // сворачивание вкладок в иконки
            toggle(ctx, tr, x, y, w, "Сворачивать вкладки в иконки",
                    "Только иконки групп; все функции группы показываются сразу",
                    MenuOptions.navCollapsed(), () -> MenuOptions.setNavCollapsed(!MenuOptions.navCollapsed()));
            y += ROW_GAP;

            // плавная прокрутка
            toggle(ctx, tr, x, y, w, "Плавная прокрутка",
                    "Плавное листание списков и меню вместо резкого",
                    MenuOptions.smoothScroll(), () -> MenuOptions.setSmoothScroll(!MenuOptions.smoothScroll()));
            y += ROW_GAP;
        } else if (tab == 1) {
            // выбор набора иконок
            ctx.drawText(tr, "Набор иконок меню", x + 2, y + 2, Theme.TEXT, false);
            y += 14;
            boolean google = MenuOptions.googleIcons();
            y = iconCard(ctx, tr, x, y, w, "Google Material",
                    "Своя иконка у каждой категории и групп", google, mx, my,
                    () -> MenuOptions.setGoogleIcons(true));
            y += 6;
            y = iconCard(ctx, tr, x, y, w, "OCL",
                    "Оригинальные иконки OCL Client", !google, mx, my,
                    () -> MenuOptions.setGoogleIcons(false));
            y += 8;
            y = drawWrapped(ctx, tr, "Иконки меняются сразу. Набор «Google» использует Material Symbols: у каждой категории и группы своя иконка.",
                    x + 2, y, w - 4, Theme.TEXT_DIM);
            y += 2;
        } else {
            renderBackgroundTab(ctx, tr, x, y, w, mx, my);
        }
        ctx.disableScissor();
        contentHeight = (y + offset) - viewTop + 2;

        if (tab == 0 && guiOpen) drawGuiTypeDropdown(ctx, tr, c, mx, my);
        if (tab == 2 && bgOpen) drawBgDropdown(ctx, tr, c, mx, my);
    }


    /** Селектор типа GUI: Classic v1 (текущее меню) или Dropdown v1 (колонки). */
    private void renderGuiTypeSelector(DrawContext ctx, TextRenderer tr, int x, int y, int w, int mx, int my) {
        guiRowX = x;
        guiRowY = y;
        guiRowW = w;
        boolean rowHov = mx >= x && mx < x + w && my >= y && my < y + 30;
        Render2D.round(ctx, x, y, w, 30, MenuBackground.panel(guiOpen ? Theme.CARD_HI : rowHov ? Theme.CARD_HI : Theme.CARD));
        ctx.drawText(tr, "Тип GUI", x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, "Внешний вид меню с функциями", x + 8, y + 18, 0xFF6E6E78, false);
        String cur = MenuOptions.guiTypeLabel();
        ctx.drawText(tr, cur, x + w - 20 - tr.getWidth(cur), y + 11, Theme.ACCENT, false);
        ctx.drawText(tr, guiOpen ? "▴" : "▾", x + w - 14, y + 11, Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, 30, () -> guiOpen = !guiOpen));
    }

    /** Выпадающий список типов GUI поверх содержимого страницы. */
    private void drawGuiTypeDropdown(DrawContext ctx, TextRenderer tr, PageContext c, int mx, int my) {
        int n = GUI_TYPES.length;
        guiW = guiRowW;
        guiX = guiRowX;
        guiH = n * GUI_ITEM_H + 4;
        guiY = guiRowY + 32;
        if (guiY + guiH > c.y() + c.h() - 2) guiY = c.y() + c.h() - 2 - guiH;
        if (guiY < c.y() + 2) guiY = c.y() + 2;
        String selected = MenuOptions.guiTypeLabel();
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 300f);
        Render2D.round(ctx, guiX, guiY, guiW, guiH, 0xFF17171C);
        Render2D.outline(ctx, guiX, guiY, guiW, guiH, 0xFF3A3A55);
        for (int i = 0; i < n; i++) {
            int iy = guiY + 2 + i * GUI_ITEM_H;
            boolean hov = mx >= guiX + 2 && mx < guiX + guiW - 2 && my >= iy && my < iy + GUI_ITEM_H;
            boolean sel = GUI_TYPES[i].equals(selected);
            if (hov) Render2D.round(ctx, guiX + 2, iy, guiW - 4, GUI_ITEM_H, Theme.CARD_HI);
            if (sel) ctx.fill(guiX + 2, iy + 3, guiX + 4, iy + GUI_ITEM_H - 3, Theme.ACCENT);
            ctx.drawText(tr, tr.trimToWidth(GUI_TYPES[i], guiW - 18), guiX + 8, iy + 5,
                    sel || hov ? Theme.TEXT : 0xFFB4B4BE, false);
        }
        Compat.pop(ctx);
    }

    private void chooseGuiType(String label) {
        boolean dropdown = MenuOptions.GUI_DROPDOWN.equals(label);
        boolean changed = MenuOptions.dropdownGui() != dropdown;
        MenuOptions.setDropdownGui(dropdown);
        guiOpen = false;
        if (!changed) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen instanceof ClickGuiScreen) {
            ClickGuiScreen next = ClickGuiScreen.create(null);
            next.openCategory("settings");
            mc.setScreen(next);
        }
    }

    /** Карточка выбора набора иконок. */
    private int iconCard(DrawContext ctx, TextRenderer tr, int x, int y, int w, String title, String sub,
                         boolean sel, int mx, int my, Runnable action) {
        final int h = 46;
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(sel || hov ? Theme.CARD_HI : Theme.CARD));
        if (sel) {
            Render2D.outline(ctx, x, y, w, h, Theme.ACCENT);
            ctx.fill(x + 1, y + 5, x + 3, y + h - 5, Theme.ACCENT);
        }
        ctx.drawText(tr, title, x + 12, y + 9, sel ? Theme.TEXT : 0xFFDDDDE4, false);
        ctx.drawText(tr, tr.trimToWidth(sub, w - 48), x + 12, y + 24, 0xFF6E6E78, false);
        int bx = x + w - 22, by = y + (h - 10) / 2;
        Render2D.round(ctx, bx, by, 10, 10, sel ? Theme.ACCENT : Theme.OFF);
        if (sel) ctx.fill(bx + 3, by + 3, bx + 7, by + 7, Theme.TEXT);
        hits.add(new Hit(x, y, w, h, action));
        return y + h;
    }

    private void renderBackgroundTab(DrawContext ctx, TextRenderer tr, int x, int y, int w, int mx, int my) {
        // выбор фона: селектор со списком
        bgRowX = x;
        bgRowY = y;
        bgRowW = w;
        boolean rowHov = mx >= x && mx < x + w && my >= y && my < y + 30;
        Render2D.round(ctx, x, y, w, 30, MenuBackground.panel(bgOpen ? Theme.CARD_HI : rowHov ? Theme.CARD_HI : Theme.CARD));
        ctx.drawText(tr, "Фон меню", x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, "Картинка, GIF или свой цвет", x + 8, y + 18, 0xFF6E6E78, false);
        String cur = MenuBackground.selected();
        String shownBg = MenuBackground.customColor() ? "Свой цвет" : (cur.isEmpty() ? "Без фона" : cur);
        shownBg = tr.trimToWidth(shownBg, Math.max(30, w / 2 - 24));
        ctx.drawText(tr, shownBg, x + w - 20 - tr.getWidth(shownBg), y + 11,
                cur.isEmpty() ? Theme.TEXT_DIM : Theme.ACCENT, false);
        ctx.drawText(tr, bgOpen ? "▴" : "▾", x + w - 14, y + 11, Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, 30, () -> {
            bgOpen = !bgOpen;
            if (bgOpen) bgScroll.reset();
        }));
        y += 36;

        // кнопки
        int bw = (w - 8) / 2;
        String openLabel = tr.getWidth("Открыть папку с фонами") <= bw - 8 ? "Открыть папку с фонами" : "Открыть папку";
        button(ctx, tr, x, y, bw, 16, openLabel, mx, my, () -> {
            try { Util.getOperatingSystem().open(MenuBackground.dir().toFile()); } catch (Throwable ignored) {}
        });
        button(ctx, tr, x + bw + 8, y, bw, 16, "Убрать фон", mx, my, () -> {
            MenuBackground.select("");
            bgOpen = false;
            pickDrag = 0;
        });
        y += 24;

        // свой цвет фона: color picker появляется после выбора пункта «Свой цвет»
        if (MenuBackground.customColor()) {
            y = drawColorPicker(ctx, tr, x, y, w, mx, my);
        }

        // затемнение
        ctx.drawText(tr, "Затемнение фона", x + 2, y, Theme.TEXT_DIM, false);
        String pct = Math.round(MenuBackground.dim() * 100) + "%";
        ctx.drawText(tr, pct, x + w - 2 - tr.getWidth(pct), y, Theme.TEXT, false);
        y += 11;
        sx = x + 2;
        sw = w - 4;
        ctx.fill(sx, y, sx + sw, y + 3, Theme.OFF);
        int fill = (int) (sw * MenuBackground.dim() / 0.9f);
        ctx.fill(sx, y, sx + fill, y + 3, Theme.ACCENT);
        ctx.fill(sx + fill - 1, y - 1, sx + fill + 1, y + 4, Theme.TEXT);
        sy = y - 4;
        y += 14;

        // масштаб картинки: 100% — как раньше, меньше — видно всю картинку
        if (!MenuBackground.customColor()) {
            ctx.drawText(tr, "Масштаб фона", x + 2, y, Theme.TEXT_DIM, false);
            String scalePct = Math.round(MenuBackground.scale() * 100) + "%";
            ctx.drawText(tr, scalePct, x + w - 2 - tr.getWidth(scalePct), y, Theme.TEXT, false);
            y += 11;
            scX = x + 2;
            scW = w - 4;
            ctx.fill(scX, y, scX + scW, y + 3, Theme.OFF);
            double sf = (MenuBackground.scale() - MenuBackground.MIN_SCALE)
                    / (double) (MenuBackground.MAX_SCALE - MenuBackground.MIN_SCALE);
            int sfill = (int) (scW * Math.max(0, Math.min(1, sf)));
            ctx.fill(scX, y, scX + sfill, y + 3, Theme.ACCENT);
            ctx.fill(scX + sfill - 1, y - 1, scX + sfill + 1, y + 4, Theme.TEXT);
            scY = y - 4;
            y += 14;
        }

        // состояние
        String info;
        int infoColor = Theme.TEXT_DIM;
        if (MenuBackground.customColor()) info = "Квадрат — насыщенность и яркость, полоса — оттенок";
        else if (MenuBackground.isLoading()) info = "Загрузка фона…";
        else if (!MenuBackground.error().isEmpty()) { info = MenuBackground.error(); infoColor = 0xFFFF6B6B; }
        else info = "PNG / JPG / GIF — в папку или перетащи в окно";
        ctx.drawText(tr, tr.trimToWidth(info, w - 4), x + 2, y, infoColor, false);
        y += 14;
    }

    /** Color picker своего цвета фона: квадрат насыщенность/яркость и вертикальная полоса оттенка. */
    private int drawColorPicker(DrawContext ctx, TextRenderer tr, int x, int y, int w, int mx, int my) {
        syncPicker();
        int pickS = Math.max(40, Math.min(96, w - 24));
        int cardH = 20 + pickS + 8;
        Render2D.round(ctx, x, y, w, cardH, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, "Цвет фона", x + 8, y + 5, Theme.TEXT, false);
        int rgb = pickerRgb();
        String hex = String.format(Locale.ROOT, "#%06X", rgb);
        int sw = 16;
        int swX = x + w - 8 - sw;
        ctx.fill(swX - 1, y + 3, swX + sw + 1, y + 17, 0xFF000000);
        ctx.fill(swX, y + 4, swX + sw, y + 16, 0xFF000000 | rgb);
        ctx.drawText(tr, hex, swX - 6 - tr.getWidth(hex), y + 6, Theme.ACCENT, false);

        pickSqX = x + 8;
        pickSqY = y + 20;
        pickSqS = pickS;
        for (int i = 0; i < pickS; i += 2) {
            float sat = i / (float) Math.max(1, pickS - 1);
            int top = 0xFF000000 | (MathHelper.hsvToRgb(pickHue, sat, 1f) & 0xFFFFFF);
            ctx.fillGradient(pickSqX + i, pickSqY, Math.min(pickSqX + pickS, pickSqX + i + 2),
                    pickSqY + pickS, top, 0xFF000000);
        }
        int mkx = pickSqX + Math.round(pickSat * (pickS - 1));
        int mky = pickSqY + Math.round((1f - pickVal) * (pickS - 1));
        ctx.fill(mkx - 3, mky - 3, mkx + 4, mky + 4, 0xFF000000);
        ctx.fill(mkx - 2, mky - 2, mkx + 3, mky + 3, 0xFFFFFFFF);
        ctx.fill(mkx - 1, mky - 1, mkx + 2, mky + 2, 0xFF000000 | rgb);

        pickBarX = pickSqX + pickS + 8;
        pickBarY = pickSqY;
        pickBarW = 12;
        pickBarH = pickS;
        for (int i = 0; i < pickBarH; i++) {
            float h = i / (float) Math.max(1, pickBarH - 1) * 0.999f;
            ctx.fill(pickBarX, pickBarY + i, pickBarX + pickBarW, pickBarY + i + 1,
                    0xFF000000 | (MathHelper.hsvToRgb(h, 1f, 1f) & 0xFFFFFF));
        }
        int hy = pickBarY + Math.round(pickHue * (pickBarH - 1));
        ctx.fill(pickBarX - 2, hy - 1, pickBarX + pickBarW + 2, hy + 2, 0xFF000000);
        ctx.fill(pickBarX - 1, hy, pickBarX + pickBarW + 1, hy + 1, 0xFFFFFFFF);
        return y + cardH + 8;
    }

    private void syncPicker() {
        int rgb = MenuBackground.customColorRgb();
        if (rgb == pickSyncRgb) return;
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
        pickHue = h;
        pickSat = max == 0 ? 0 : d / max;
        pickVal = max;
        pickSyncRgb = rgb;
    }

    private int pickerRgb() { return MathHelper.hsvToRgb(pickHue, pickSat, pickVal) & 0xFFFFFF; }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }

    private void applyPicker(double mx, double my) {
        if (pickDrag == 1) {
            pickSat = clamp01((float) ((mx - pickSqX) / Math.max(1, pickSqS - 1)));
            pickVal = 1f - clamp01((float) ((my - pickSqY) / Math.max(1, pickSqS - 1)));
        } else if (pickDrag == 2) {
            pickHue = clamp01((float) ((my - pickBarY) / Math.max(1, pickBarH - 1))) * 0.999f;
        } else return;
        int rgb = pickerRgb();
        pickSyncRgb = rgb;
        MenuBackground.setCustomColorRgb(rgb);
    }

    /** Выпадающий список фонов поверх содержимого страницы. */
    private void drawBgDropdown(DrawContext ctx, TextRenderer tr, PageContext c, int mx, int my) {
        bgOptions.clear();
        bgOptions.add("");
        bgOptions.add(MenuBackground.CUSTOM_COLOR);
        bgOptions.addAll(files);
        int n = bgOptions.size();
        int maxRows = Math.max(1, (c.h() - 10) / ITEM_H);
        bgVisible = Math.min(n, maxRows);
        bgW = bgRowW;
        bgX = bgRowX;
        bgH = bgVisible * ITEM_H + 4;
        bgY = bgRowY + 32;
        if (bgY + bgH > c.y() + c.h() - 2) bgY = c.y() + c.h() - 2 - bgH;
        if (bgY < c.y() + 2) bgY = c.y() + 2;
        bgMax = Math.max(0, n - bgVisible);
        double sv = bgScroll.update(bgMax);
        String selected = MenuBackground.selected();

        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 300f);
        Render2D.round(ctx, bgX, bgY, bgW, bgH, 0xFF17171C);
        Render2D.outline(ctx, bgX, bgY, bgW, bgH, 0xFF3A3A55);
        boolean scrollbar = n > bgVisible;
        int textMax = bgW - 16 - (scrollbar ? 6 : 0);

        ctx.enableScissor(bgX + 2, bgY + 2, bgX + bgW - 2, bgY + bgH - 2);
        int base = (int) Math.floor(sv);
        double frac = sv - base;
        int firstY = bgY + 2 - (int) Math.round(frac * ITEM_H);
        double rel = (my - (bgY + 2)) / (double) ITEM_H + sv;
        int hovIdx = my >= bgY + 2 && my < bgY + bgH - 2 ? (int) Math.floor(rel) : -1;
        for (int r = 0; r <= bgVisible; r++) {
            int idx = base + r;
            if (idx < 0 || idx >= n) continue;
            int iy = firstY + r * ITEM_H;
            boolean hov = idx == hovIdx && mx >= bgX + 2 && mx < bgX + bgW - 2 && my >= bgY + 2 && my < bgY + bgH - 2;
            boolean sel = bgOptions.get(idx).equals(selected);
            if (hov) Render2D.round(ctx, bgX + 2, iy, bgW - 4, ITEM_H, Theme.CARD_HI);
            if (sel) ctx.fill(bgX + 2, iy + 3, bgX + 4, iy + ITEM_H - 3, Theme.ACCENT);
            String raw = bgOptions.get(idx);
            boolean custom = MenuBackground.CUSTOM_COLOR.equals(raw);
            String label = raw.isEmpty() ? "Без фона" : custom ? "Свой цвет" : raw;
            if (custom) {
                ctx.fill(bgX + 8, iy + 4, bgX + 16, iy + 12, 0xFF000000 | MenuBackground.customColorRgb());
            }
            ctx.drawText(tr, tr.trimToWidth(label, Math.max(10, textMax - (custom ? 11 : 0))),
                    bgX + (custom ? 20 : 8), iy + 4,
                    sel || hov ? Theme.TEXT : 0xFFB4B4BE, false);
        }
        ctx.disableScissor();
        if (scrollbar) {
            int trackY = bgY + 3, trackH = bgH - 6;
            int thumbH = Math.max(8, (int) (trackH * bgVisible / (double) n));
            int thumbY = trackY + (int) ((trackH - thumbH) * bgScroll.fraction());
            ctx.fill(bgX + bgW - 5, trackY, bgX + bgW - 3, trackY + trackH, 0x33FFFFFF);
            ctx.fill(bgX + bgW - 5, thumbY, bgX + bgW - 3, thumbY + thumbH, 0xAAFFFFFF);
        }
        Compat.pop(ctx);
    }

    private int drawWrapped(DrawContext ctx, TextRenderer tr, String text, int x, int y, int w, int color) {
        if (w <= 0) return y;
        for (OrderedText line : tr.wrapLines(Text.literal(text), w)) {
            ctx.drawText(tr, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    private void toggle(DrawContext ctx, TextRenderer tr, int x, int y, int w, String title, String sub, boolean on, Runnable a) {
        Render2D.round(ctx, x, y, w, 30, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, title, x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, tr.trimToWidth(sub, w - 54), x + 8, y + 18, 0xFF6E6E78, false);
        int tx = x + w - 28, ty = y + 10;
        Render2D.round(ctx, tx, ty, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? tx + 10 : tx + 1;
        ctx.fill(kx, ty + 1, kx + 7, ty + 8, Theme.TEXT);
        hits.add(new Hit(x, y, w, 30, a));
    }

    private void button(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String label, int mx, int my, Runnable a) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : MenuBackground.panel(Theme.CARD_HI));
        ctx.drawText(tr, label, x + (w - tr.getWidth(label)) / 2, y + 4, Theme.TEXT, false);
        hits.add(new Hit(x, y, w, h, a));
    }

    private void setDimFromMouse(double mx) {
        MenuBackground.setDim((float) (Math.max(0, Math.min(1, (mx - sx) / sw)) * 0.9));
    }

    private void setScaleFromMouse(double mx) {
        double f = Math.max(0, Math.min(1, (mx - scX) / Math.max(1, scW)));
        MenuBackground.setScale((float) (MenuBackground.MIN_SCALE
                + f * (MenuBackground.MAX_SCALE - MenuBackground.MIN_SCALE)));
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        if (guiOpen) {
            if (mx >= guiX && mx < guiX + guiW && my >= guiY && my < guiY + guiH) {
                int idx = (int) Math.floor((my - (guiY + 2)) / (double) GUI_ITEM_H);
                if (idx >= 0 && idx < GUI_TYPES.length) {
                    chooseGuiType(GUI_TYPES[idx]);
                    return true;
                }
            }
            guiOpen = false;
            return true;
        }
        if (bgOpen) {
            if (mx >= bgX && mx < bgX + bgW && my >= bgY && my < bgY + bgH) {
                int idx = (int) Math.floor((my - (bgY + 2)) / (double) ITEM_H + bgScroll.value());
                if (idx >= 0 && idx < bgOptions.size()) {
                    MenuBackground.select(bgOptions.get(idx));
                    bgOpen = false;
                    return true;
                }
                return true;
            }
            bgOpen = false;
            return true;
        }
        if (tab == 2 && MenuBackground.customColor()) {
            if (pickSqS > 0 && mx >= pickSqX && mx < pickSqX + pickSqS
                    && my >= pickSqY && my < pickSqY + pickSqS) {
                pickDrag = 1;
                applyPicker(mx, my);
                return true;
            }
            if (pickBarH > 0 && mx >= pickBarX - 3 && mx < pickBarX + pickBarW + 3
                    && my >= pickBarY && my < pickBarY + pickBarH) {
                pickDrag = 2;
                applyPicker(mx, my);
                return true;
            }
        }
        if (tab == 2 && sw > 0 && mx >= sx - 2 && mx < sx + sw + 2 && my >= sy && my < sy + 11) {
            dragging = true;
            setDimFromMouse(mx);
            return true;
        }
        if (tab == 2 && !MenuBackground.customColor() && scW > 0
                && mx >= scX - 2 && mx < scX + scW + 2 && my >= scY && my < scY + 11) {
            scaleDragging = true;
            setScaleFromMouse(mx);
            return true;
        }
        for (Hit h : hits) {
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my) {
        if (tab != 2) {
            if (dragging || scaleDragging || pickDrag != 0) {
                dragging = false;
                scaleDragging = false;
                pickDrag = 0;
                MenuBackground.saveSettings();
            }
            return false;
        }
        if (pickDrag != 0 && MenuBackground.customColor()) {
            applyPicker(mx, my);
            return true;
        }
        if (dragging) {
            setDimFromMouse(mx);
            return true;
        }
        if (scaleDragging && !MenuBackground.customColor()) {
            setScaleFromMouse(mx);
            return true;
        }
        return false;
    }

    @Override
    public void mouseReleased() {
        if (pickDrag != 0) {
            pickDrag = 0;
            MenuBackground.saveSettings();
        }
        if (dragging || scaleDragging) {
            dragging = false;
            scaleDragging = false;
            MenuBackground.saveSettings();
        }
    }

    @Override
    public boolean scrolled(double amount) {
        if (tab == 0 && guiOpen) return true;
        if (tab == 2 && bgOpen) {
            bgScroll.scrollBy(-amount);
            return true;
        }
        if (tab == 2 && contentHeight > 0) {
            scroll.scrollBy(-amount * 20);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && (guiOpen || bgOpen)) {
            guiOpen = false;
            bgOpen = false;
            return true;
        }
        return false;
    }

    @Override
    public void blur() {
        guiOpen = false;
        bgOpen = false;
        if (pickDrag != 0) {
            pickDrag = 0;
            MenuBackground.saveSettings();
        }
    }

    @Override
    public void filesDropped(List<Path> paths) {
        tab = 2;
        scroll.reset();
        contentHeight = 0;
        String first = null;
        for (Path p : paths) {
            try {
                String name = p.getFileName().toString();
                if (!MenuBackground.isImage(name) || !Files.isRegularFile(p)) continue;
                Files.copy(p, MenuBackground.dir().resolve(name), StandardCopyOption.REPLACE_EXISTING);
                if (first == null) first = name;
            } catch (Exception ignored) {}
        }
        lastScan = 0;
        if (first != null) MenuBackground.select(first);
    }
}
