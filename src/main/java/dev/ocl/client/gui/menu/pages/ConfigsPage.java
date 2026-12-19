package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.config.AutoConfig;
import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Конфиги: список профилей, сохранить / загрузить / перезаписать / удалить. */
public final class ConfigsPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, boolean clip, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private String name = "", msg = "";
    private boolean naming;
    private final SmoothScroll scroll = new SmoothScroll();
    private int listTop, bottom;

    private void saveNew() {
        String n = ConfigManager.sanitize(name);
        if (n.isEmpty()) { msg = "Введи название конфига"; return; }
        ConfigManager.saveProfile(n);
        msg = "Сохранено: " + n;
        name = "";
        naming = false;
    }

    private void button(PageContext c, int x, int y, int w, int h, String t, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
    }

    /** Строка-переключатель: заголовок, подпись и тумблер справа; возвращает y следующей строки. */
    private int toggle(DrawContext ctx, TextRenderer tr, int x, int y, int w, String title, String sub, boolean on, Runnable action) {
        Render2D.round(ctx, x, y, w, 30, Theme.CARD);
        ctx.drawText(tr, title, x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, tr.trimToWidth(sub, w - 50), x + 8, y + 18, 0xFF6E6E78, false);
        int tx = x + w - 28, ty = y + 10;
        Render2D.round(ctx, tx, ty, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? tx + 10 : tx + 1;
        ctx.fill(kx, ty + 1, kx + 7, ty + 8, Theme.TEXT);
        hits.add(new Hit(x, y, w, 30, false, action));
        return y + 34;
    }

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        int x = c.x(), y = c.y(), cw = c.w();
        bottom = c.y() + c.h();

        // автоконфиг: свой конфиг для каждого сервера
        String sub = !AutoConfig.enabled() ? "Выключено"
                : AutoConfig.currentServer() != null ? AutoConfig.currentServer() + " → " + AutoConfig.currentProfile()
                : AutoConfig.onServer() ? "Сервер без конфига" : "Зайди на сервер: конфиг применится сам";
        y = toggle(ctx, tr, x, y, cw, "Автоконфиг для каждого сервера", sub, AutoConfig.enabled(), () -> AutoConfig.setEnabled(!AutoConfig.enabled()));
        y = toggle(ctx, tr, x, y, cw, "Сохранять изменения в конфиг сервера при выходе", "Настройки сервера не теряются и не попадают на другие серверы",
                AutoConfig.saveBack(), () -> AutoConfig.setSaveBack(!AutoConfig.saveBack()));
        y += 4;

        int iw = cw - 100;
        Render2D.round(ctx, x, y, iw, 18, naming ? Theme.CARD_HI : Theme.CARD);
        boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
        String t = name.isEmpty() && !naming ? "Название нового конфига" : name + (naming && blink ? "_" : "");
        ctx.drawText(tr, t, x + 6, y + 5, name.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);
        hits.add(new Hit(x, y, iw, 18, false, () -> naming = true));
        button(c, x + iw + 6, y, cw - iw - 6, 18, "Сохранить", mx, my);
        hits.add(new Hit(x + iw + 6, y, cw - iw - 6, 18, false, this::saveNew));

        y += 24;
        if (!msg.isEmpty()) ctx.drawText(tr, msg, x, y, Theme.ACCENT, false);
        y += 14;
        listTop = y;

        List<String> names = ConfigManager.listProfiles();
        double maxScroll = Math.max(0, names.size() * 26 - (bottom - y));
        int offset = (int) scroll.update(maxScroll);

        ctx.enableScissor(x, y, x + cw, bottom);
        if (names.isEmpty()) {
            ctx.drawText(tr, "Конфигов пока нет. Введи название и нажми «Сохранить».", x + 2, y + 4, Theme.TEXT_DIM, false);
        }
        int ry = y - offset;
        for (String n : names) {
            final String cfg = n;
            Render2D.round(ctx, x, ry, cw, 22, Theme.CARD);
            boolean bound = AutoConfig.isBound(cfg);
            ctx.drawText(tr, cfg, x + 8, ry + 7, Theme.TEXT, false);
            if (bound) ctx.drawText(tr, "● этот сервер", x + 14 + tr.getWidth(cfg), ry + 7, Theme.ACCENT, false);
            int bx = x + cw - 6 - 22;
            button(c, bx, ry + 3, 22, 16, "X", mx, my);
            hits.add(new Hit(bx, ry + 3, 22, 16, true, () -> { ConfigManager.deleteProfile(cfg); msg = "Удалено: " + cfg; }));
            bx -= 4 + 62;
            button(c, bx, ry + 3, 62, 16, "Перезапись", mx, my);
            hits.add(new Hit(bx, ry + 3, 62, 16, true, () -> { ConfigManager.saveProfile(cfg); msg = "Перезаписано: " + cfg; }));
            if (AutoConfig.active() && !bound) {
                bx -= 4 + 62;
                button(c, bx, ry + 3, 62, 16, "Серверу", mx, my);
                hits.add(new Hit(bx, ry + 3, 62, 16, true,
                        () -> msg = AutoConfig.bindCurrent(cfg) ? "Привязан к серверу: " + cfg : "Не удалось привязать: " + cfg));
            }
            bx -= 4 + 62;
            button(c, bx, ry + 3, 62, 16, "Загрузить", mx, my);
            hits.add(new Hit(bx, ry + 3, 62, 16, true,
                    () -> msg = ConfigManager.loadProfile(cfg) ? "Загружен: " + cfg : "Не удалось загрузить: " + cfg));
            ry += 26;
        }
        ctx.disableScissor();
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        naming = false;
        for (Hit h : hits) {
            if (!h.in(mx, my)) continue;
            if (h.clip() && (my < listTop || my >= bottom)) continue;
            h.action().run();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!naming) return false;
        if (key == GLFW.GLFW_KEY_BACKSPACE && !name.isEmpty()) name = name.substring(0, name.length() - 1);
        else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) saveNew();
        else if (key == GLFW.GLFW_KEY_ESCAPE) naming = false;
        return true;
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (naming && chr >= 32 && name.length() < 24) { name += chr; return true; }
        return false;
    }

    @Override
    public boolean scrolled(double amount) { scroll.scrollBy(-amount * 20); return true; }

    @Override
    public void blur() { naming = false; }
}
