package dev.ocl.client.gui;

import dev.ocl.client.module.misc.AutoLoginModule;
import dev.ocl.client.module.misc.AutoLoginStore;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Пароли серверов для автовхода: адрес → пароль. Можно сохранить пароль для
 * текущего сервера или вписать адрес вручную (например, до первого входа).
 * Пароль лежит в config/oclclient/autologin.json в открытом виде.
 */
public class AutoLoginScreen extends OclScreen {
    private static final int W = 450, H = 320, ROW = 24;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final net.minecraft.client.gui.screen.Screen parent;
    private TextFieldWidget serverField, passField;
    private boolean reveal;
    private double scroll;
    private int x0, y0, listTop, listBottom;
    private String notice = "";
    private long noticeUntil;

    public AutoLoginScreen(net.minecraft.client.gui.screen.Screen parent) {
        super(Text.literal("Автовход по паролю"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
        else super.close();
    }

    @Override
    protected void init() {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        if (serverField == null) {
            serverField = field(128, "");
            serverField.setPlaceholder(Text.literal("адрес сервера, например play.server.net"));
            passField = field(64, "");
            passField.setPlaceholder(Text.literal("пароль"));
            Compat.fieldFormatter(passField, (s, i) -> masked(s));
            String key = AutoLoginModule.currentServerKey();
            if (key != null) {
                serverField.setText(key);
                String p = AutoLoginStore.get(key);
                if (p != null) passField.setText(p);
            }
        }
    }

    private TextFieldWidget field(int max, String text) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, 0, 0, 100, 14, Text.literal(""));
        f.setDrawsBackground(false);
        f.setMaxLength(max);
        f.setText(text);
        return f;
    }

    private OrderedText masked(String s) {
        String out = reveal ? s : "•".repeat(s.length());
        return OrderedText.styledForwardsVisitedString(out, Style.EMPTY);
    }

    private void say(String t) {
        notice = t;
        noticeUntil = System.currentTimeMillis() + 4000;
    }

    private void save() {
        String key = AutoLoginStore.normalizeKey(serverField.getText());
        if (key.isEmpty()) { say("Укажи адрес сервера"); return; }
        String pass = passField.getText();
        if (pass.isEmpty()) {
            AutoLoginStore.remove(key);
            say("Пароль для " + key + " удалён");
        } else {
            AutoLoginStore.put(key, pass);
            say("Сохранено: " + key);
        }
        serverField.setText(key);
    }

    private void useCurrent() {
        String key = AutoLoginModule.currentServerKey();
        if (key == null) { say("Сейчас нет подключения к серверу"); return; }
        serverField.setText(key);
        String p = AutoLoginStore.get(key);
        passField.setText(p == null ? "" : p);
    }

    // ---------------------------------------------------------------- отрисовка

    private void button(DrawContext ctx, int x, int y, int w, int h, String label, int mx, int my, boolean accent, Runnable action) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = accent ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? Theme.CARD_HI : Theme.CARD;
        ctx.fill(x, y, x + w, y + h, bg);
        String t = textRenderer.getWidth(label) <= w - 4 ? label : textRenderer.trimToWidth(label, w - 10) + "…";
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2 + 1,
                accent ? Theme.TEXT : 0xFFD0D0DA, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void drawField(DrawContext ctx, TextFieldWidget f, int x, int y, int w, int mx, int my, float delta) {
        ctx.fill(x, y, x + w, y + 16, Theme.CARD);
        ctx.fill(x, y, x + w, y + 1, f.isFocused() ? Theme.ACCENT : 0xFF26262E);
        ctx.fill(x, y + 15, x + w, y + 16, f.isFocused() ? Theme.ACCENT : 0xFF26262E);
        f.setX(x + 5);
        f.setY(y + 4);
        f.setWidth(w - 10);
        f.render(ctx, mx, my, delta);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        hits.clear();
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        ctx.fill(0, 0, width, height, 0x80000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.bg());

        ctx.drawText(textRenderer, "Автовход по паролю", x0 + 12, y0 + 10, Theme.TEXT, true);
        ctx.drawText(textRenderer, "Пароль вводится сам после входа на сервер", x0 + 12, y0 + 24, Theme.TEXT_DIM, false);

        int x = x0 + 12, w = W - 24;
        ctx.drawText(textRenderer, "Сервер", x, y0 + 44, Theme.TEXT_DIM, false);
        drawField(ctx, serverField, x, y0 + 55, w - 106, mx, my, delta);
        button(ctx, x + w - 102, y0 + 55, 102, 16, "Текущий сервер", mx, my, false, this::useCurrent);

        ctx.drawText(textRenderer, "Пароль", x, y0 + 78, Theme.TEXT_DIM, false);
        drawField(ctx, passField, x, y0 + 89, w - 146, mx, my, delta);
        button(ctx, x + w - 142, y0 + 89, 66, 16, reveal ? "Скрыть" : "Показать", mx, my, false, () -> reveal = !reveal);
        button(ctx, x + w - 72, y0 + 89, 72, 16, "Сохранить", mx, my, true, this::save);

        button(ctx, x, y0 + 111, 120, 16, "Войти сейчас", mx, my, false, AutoLoginModule::loginNow);
        button(ctx, x + 124, y0 + 111, 140, 16, "Удалить для сервера", mx, my, false, () -> {
            String key = AutoLoginStore.normalizeKey(serverField.getText());
            if (key.isEmpty()) { say("Укажи адрес сервера"); return; }
            AutoLoginStore.remove(key);
            say("Пароль для " + key + " удалён");
        });
        boolean live = System.currentTimeMillis() < noticeUntil;
        if (live) ctx.drawText(textRenderer, notice, x + 274, y0 + 115, 0xFFFFC840, false);

        listTop = y0 + 138;
        listBottom = y0 + H - 30;
        ctx.drawText(textRenderer, "Сохранённые серверы", x, y0 + 128, Theme.TEXT_DIM, false);
        Render2D.round(ctx, x, listTop, w, listBottom - listTop, 0x40000000);

        Map<String, String> saved = AutoLoginStore.all();
        List<String> keys = new ArrayList<>(saved.keySet());
        Collections.sort(keys);
        String current = AutoLoginModule.currentServerKey();

        if (keys.isEmpty()) {
            ctx.drawText(textRenderer, "Пока пусто. Подключись к серверу и сохрани пароль выше.", x + 8, listTop + 8, Theme.TEXT_DIM, false);
        }
        int visibleH = listBottom - listTop - 2;
        double max = Math.max(0, keys.size() * ROW - visibleH);
        scroll = Math.max(0, Math.min(scroll, max));
        ctx.enableScissor(x + 1, listTop + 1, x + w - 1, listBottom - 1);
        int ry = listTop + 4 - (int) scroll;
        for (String key : keys) {
            boolean hov = mx >= x + 1 && mx < x + w - 1 && my >= Math.max(ry, listTop + 1) && my < Math.min(ry + ROW, listBottom - 1);
            if (hov) ctx.fill(x + 1, ry, x + w - 1, ry + ROW, Theme.CARD_HI);
            boolean active = key.equals(current);
            if (active) ctx.fill(x + 1, ry, x + 3, ry + ROW, Theme.ACCENT);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(key, w - 150), x + 8, ry + 8,
                    active ? Theme.TEXT : 0xFFB4B4BE, false);
            ctx.drawText(textRenderer, "••••••", x + w - 92, ry + 8, Theme.TEXT_DIM, false);
            int bx = x + w - 26;
            boolean bh = mx >= bx && mx < bx + 18 && my >= ry + 3 && my < ry + ROW - 3;
            ctx.drawText(textRenderer, "×", bx + 6, ry + 8, bh ? 0xFFFF6060 : Theme.TEXT_DIM, false);
            final String k = key;
            hits.add(new Hit(bx, ry + 3, 18, ROW - 6, () -> {
                serverField.setText(k);
                String p = AutoLoginStore.get(k);
                passField.setText(p == null ? "" : p);
            }));
            ry += ROW;
        }
        ctx.disableScissor();
        if (max > 0) {
            int bh = Math.max(14, (int) (visibleH * visibleH / (double) (keys.size() * ROW)));
            int by = listTop + (int) ((visibleH - bh) * (scroll / max));
            ctx.fill(x + w - 3, by, x + w - 1, by + bh, 0x60FFFFFF);
        }

        button(ctx, x + w - 76, y0 + H - 23, 76, 16, "Закрыть", mx, my, false, this::close);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return true;
        if (serverField.isMouseOver(mx, my)) {
            setFocused(serverField);
            Compat.widgetClick(serverField, mx, my, button);
            return true;
        }
        if (passField.isMouseOver(mx, my)) {
            setFocused(passField);
            Compat.widgetClick(passField, mx, my, button);
            return true;
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        setFocused(null);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (mx >= x0 + 12 && mx < x0 + W - 12 && my >= listTop && my < listBottom) scroll -= vertical * 24;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (getFocused() != null) setFocused(null);
            else close();
            return true;
        }
        if (getFocused() instanceof TextFieldWidget f) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                save();
                setFocused(null);
                return true;
            }
            Compat.widgetKey(f, key, scan, mods);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (getFocused() instanceof TextFieldWidget f) return Compat.widgetChar(f, chr, mods);
        return false;
    }
}
