package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.MenuOptions;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;
import net.minecraft.client.font.TextRenderer;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Настройки меню: вид, иконки, плавная прокрутка, фон и затемнение. */
public final class SettingsPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int ROW_GAP = 34;
    private static final int ITEM_H = 16;

    private final List<Hit> hits = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private final SmoothScroll bgScroll = new SmoothScroll();
    private List<String> files = List.of();
    private final List<String> bgOptions = new ArrayList<>();
    private long lastScan;
    private int contentHeight;
    private boolean dragging;
    private int sx, sw, sy;

    private boolean bgOpen;
    private int bgRowX, bgRowY, bgRowW;
    private int bgX, bgY, bgW, bgH, bgVisible;
    private double bgMax;

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        long now = System.currentTimeMillis();
        if (now - lastScan > 1000) {
            List<String> prev = files;
            files = MenuBackground.files();
            if (!files.equals(prev)) bgScroll.update(0);
            lastScan = now;
        }

        int x = c.x(), viewTop = c.y(), viewH = c.h(), w = c.w();
        int offset = (int) scroll.update(Math.max(0, contentHeight - viewH));
        int y = viewTop - offset - 2;

        ctx.enableScissor(x, viewTop, x + w, viewTop + viewH);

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

        // выбор набора иконок
        selector(ctx, tr, x, y, w, "Иконки меню",
                "Набор иконок категорий и групп",
                new String[]{"OCL", "Google"}, MenuOptions.googleIcons() ? 1 : 0,
                i -> MenuOptions.setGoogleIcons(i == 1));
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

        // выбор фона: селектор со списком
        bgRowX = x;
        bgRowY = y;
        bgRowW = w;
        boolean rowHov = mx >= x && mx < x + w && my >= y && my < y + 30;
        Render2D.round(ctx, x, y, w, 30, MenuBackground.panel(bgOpen ? Theme.CARD_HI : rowHov ? Theme.CARD_HI : Theme.CARD));
        ctx.drawText(tr, "Фон меню", x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, "Картинка или GIF из папки backgrounds", x + 8, y + 18, 0xFF6E6E78, false);
        String cur = MenuBackground.selected();
        String shownBg = cur.isEmpty() ? "Без фона" : cur;
        shownBg = tr.trimToWidth(shownBg, Math.max(30, w / 2 - 24));
        ctx.drawText(tr, shownBg, x + w - 20 - tr.getWidth(shownBg), y + 11, cur.isEmpty() ? Theme.TEXT_DIM : Theme.ACCENT, false);
        ctx.drawText(tr, bgOpen ? "▴" : "▾", x + w - 14, y + 11, Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, 30, () -> {
            bgOpen = !bgOpen;
            if (bgOpen) bgScroll.reset();
        }));
        y += 36;

        // кнопки
        int bw = (w - 8) / 2;
        button(ctx, tr, x, y, bw, 16, "Открыть папку с фонами", mx, my, () -> {
            try { Util.getOperatingSystem().open(MenuBackground.dir().toFile()); } catch (Throwable ignored) {}
        });
        button(ctx, tr, x + bw + 8, y, bw, 16, "Убрать фон", mx, my, () -> MenuBackground.select(""));
        y += 24;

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

        // состояние
        String info;
        int infoColor = Theme.TEXT_DIM;
        if (MenuBackground.isLoading()) info = "Загрузка фона…";
        else if (!MenuBackground.error().isEmpty()) { info = MenuBackground.error(); infoColor = 0xFFFF6B6B; }
        else info = "Положи PNG / JPG / GIF в папку или перетащи файл в это окно";
        ctx.drawText(tr, tr.trimToWidth(info, w - 4), x + 2, y, infoColor, false);
        y += 14;

        ctx.disableScissor();
        contentHeight = (y + offset) - viewTop + 2;

        if (bgOpen) drawBgDropdown(ctx, tr, c, mx, my);
    }

    /** Выпадающий список фонов поверх содержимого страницы. */
    private void drawBgDropdown(DrawContext ctx, TextRenderer tr, PageContext c, int mx, int my) {
        bgOptions.clear();
        bgOptions.add("");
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
            String label = raw.isEmpty() ? "Без фона" : raw;
            ctx.drawText(tr, tr.trimToWidth(label, Math.max(10, textMax)), bgX + 8, iy + 4,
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

    private void selector(DrawContext ctx, TextRenderer tr, int x, int y, int w, String title, String sub,
                          String[] options, int selected, java.util.function.IntConsumer action) {
        Render2D.round(ctx, x, y, w, 30, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, title, x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, tr.trimToWidth(sub, w - 140), x + 8, y + 18, 0xFF6E6E78, false);
        int bw = 58, gap = 4, total = options.length * bw + (options.length - 1) * gap;
        int bx = x + w - 8 - total, by = y + 6;
        for (int i = 0; i < options.length; i++) {
            boolean sel = i == selected;
            int ox = bx + i * (bw + gap);
            Render2D.round(ctx, ox, by, bw, 18, sel ? Theme.ACCENT : Theme.CARD_HI);
            ctx.drawText(tr, options[i], ox + (bw - tr.getWidth(options[i])) / 2, by + 5, Theme.TEXT, false);
            final int idx = i;
            hits.add(new Hit(ox, by, bw, 18, () -> action.accept(idx)));
        }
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

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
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
        if (mx >= sx - 2 && mx < sx + sw + 2 && my >= sy && my < sy + 11) {
            dragging = true;
            setDimFromMouse(mx);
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
    public boolean mouseDragged(double mx) {
        if (!dragging) return false;
        setDimFromMouse(mx);
        return true;
    }

    @Override
    public void mouseReleased() {
        if (dragging) {
            dragging = false;
            MenuBackground.saveSettings();
        }
    }

    @Override
    public boolean scrolled(double amount) {
        if (bgOpen) {
            bgScroll.scrollBy(-amount);
            return true;
        }
        scroll.scrollBy(-amount * 20);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (bgOpen && key == GLFW.GLFW_KEY_ESCAPE) {
            bgOpen = false;
            return true;
        }
        return false;
    }

    @Override
    public void blur() { bgOpen = false; }

    @Override
    public void filesDropped(List<Path> paths) {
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
