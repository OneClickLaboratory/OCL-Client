package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.MenuOptions;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;
import net.minecraft.client.font.TextRenderer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Настройки меню: фон (картинка или GIF), затемнение. */
public final class SettingsPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private List<String> files = List.of();
    private long lastScan;
    private double scroll;
    private boolean dragging;
    private int sx, sw, sy;
    private int ax, ay, aw, ah;

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        ax = c.x(); ay = c.y(); aw = c.w(); ah = c.h();
        long now = System.currentTimeMillis();
        if (now - lastScan > 1000) {
            files = MenuBackground.files();
            lastScan = now;
        }

        int x = c.x(), y = c.y();

        // переключатель старого меню
        toggle(ctx, tr, x, y, c.w(), "Использовать старое меню",
                "Только категории и вкладки: без групп, подвкладок и выбора меню",
                MenuOptions.classic(), () -> MenuOptions.setClassic(!MenuOptions.classic()));
        y += 40;

        // показ количества функций у групп
        toggle(ctx, tr, x, y, c.w(), "Показывать количество функций",
                "Счётчики функций у групп в меню",
                MenuOptions.counts(), () -> MenuOptions.setCounts(!MenuOptions.counts()));
        y += 40;

        // выбор набора иконок
        selector(ctx, tr, x, y, c.w(), "Иконки меню",
                "Набор иконок категорий и групп",
                new String[]{"OCL", "Google"}, MenuOptions.googleIcons() ? 1 : 0,
                i -> MenuOptions.setGoogleIcons(i == 1));
        y += 40;

        ctx.drawText(tr, "Фон меню", x + 2, y, Theme.TEXT, false);
        y += 14;

        // кнопки
        int bw = (c.w() - 8) / 2;
        button(ctx, tr, x, y, bw, 16, "Открыть папку с фонами", mx, my, () -> {
            try { Util.getOperatingSystem().open(MenuBackground.dir().toFile()); } catch (Throwable ignored) {}
        });
        button(ctx, tr, x + bw + 8, y, bw, 16, "Убрать фон", mx, my, () -> MenuBackground.select(""));
        y += 22;

        // затемнение
        ctx.drawText(tr, "Затемнение фона", x + 2, y, Theme.TEXT_DIM, false);
        String pct = Math.round(MenuBackground.dim() * 100) + "%";
        ctx.drawText(tr, pct, x + c.w() - 2 - tr.getWidth(pct), y, Theme.TEXT, false);
        y += 11;
        sx = x + 2;
        sw = c.w() - 4;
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
        ctx.drawText(tr, tr.trimToWidth(info, c.w() - 4), x + 2, y, infoColor, false);
        y += 14;

        // список файлов
        int listTop = y, listH = c.y() + c.h() - y;
        int rowH = 20;
        double max = Math.max(0, files.size() * (rowH + 3) - listH);
        scroll = Math.max(0, Math.min(max, scroll));
        ctx.enableScissor(x, listTop, x + c.w(), listTop + listH);
        if (files.isEmpty()) ctx.drawText(tr, "Папка пока пуста.", x + 4, listTop + 4, Theme.TEXT_DIM, false);
        int ry = listTop - (int) scroll;
        for (String f : files) {
            if (ry + rowH > listTop && ry < listTop + listH) {
                boolean sel = f.equals(MenuBackground.selected());
                boolean hov = mx >= x && mx < x + c.w() && my >= Math.max(ry, listTop) && my < Math.min(ry + rowH, listTop + listH);
                Render2D.round(ctx, x, ry, c.w(), rowH, MenuBackground.panel(sel || hov ? Theme.CARD_HI : Theme.CARD));
                if (sel) ctx.fill(x, ry + 3, x + 2, ry + rowH - 3, Theme.ACCENT);
                String label = tr.trimToWidth(f, c.w() - 70);
                ctx.drawText(tr, label, x + 8, ry + 6, sel ? Theme.TEXT : 0xFFB4B4BE, false);
                String tag = f.toLowerCase().endsWith(".gif") ? "GIF" : "Фото";
                ctx.drawText(tr, tag, x + c.w() - 8 - tr.getWidth(tag), ry + 6, Theme.TEXT_DIM, false);
                int top = Math.max(ry, listTop), bot = Math.min(ry + rowH, listTop + listH);
                hits.add(new Hit(x, top, c.w(), bot - top, () -> MenuBackground.select(f)));
            }
            ry += rowH + 3;
        }
        ctx.disableScissor();
    }

    private void toggle(DrawContext ctx, TextRenderer tr, int x, int y, int w, String title, String sub, boolean on, Runnable a) {
        Render2D.round(ctx, x, y, w, 30, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, title, x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, sub, x + 8, y + 18, 0xFF6E6E78, false);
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
        ctx.drawText(tr, sub, x + 8, y + 18, 0xFF6E6E78, false);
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
        scroll -= amount * 20;
        return true;
    }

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
