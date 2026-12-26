package dev.ocl.client.gui;

import dev.ocl.client.cloud.OclCloud;
import dev.ocl.client.ui.UiManager;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Экран входа в аккаунт OCL, который открывается вместо меню, пока пользователь не вошёл.
 * Один вход — через сайт OCL (connect.html, device flow): нажимаешь кнопку, браузер открывает
 * страницу подключения с кодом, после подтверждения экран сам открывает обычное меню.
 */
public class SiteLoginScreen extends OclScreen {
    private static final int W = 430, H = 286;
    private static final Identifier LOGO = Identifier.of("oclclient", "textures/gui/icons/logo.png");

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private int x0, y0;
    private String note = "";
    private long noteUntil;
    private boolean leaving;

    public SiteLoginScreen() {
        this(null);
    }

    public SiteLoginScreen(Screen parent) {
        super(Text.literal("Вход в OCL"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    private void say(String t) {
        note = t == null ? "" : t;
        noteUntil = System.currentTimeMillis() + 4000;
    }

    @Override
    public void close() {
        OclCloud.cancelSiteAuth();
        if (client != null) client.setScreen(parent);
        else super.close();
    }

    private void leaveToMenu() {
        if (leaving || client == null) return;
        leaving = true;
        client.setScreen(UiManager.openClientGui());
    }

    private void startAuth() {
        note = "";
        OclCloud.startSiteAuth();
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String label, int mx, int my, boolean accent, Runnable action) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = accent ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? Theme.CARD_HI : Theme.CARD;
        ctx.fill(x, y, x + w, y + h, bg);
        if (!accent) Render2D.outline(ctx, x, y, w, h, hov ? 0xFF454552 : 0xFF2C2C36);
        String t = textRenderer.getWidth(label) <= w - 4 ? label : textRenderer.trimToWidth(label, w - 10) + "…";
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2 + 1,
                accent ? 0xFFFFFFFF : 0xFFD0D0DA, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        if (OclCloud.loggedIn()) {
            leaveToMenu();
            return;
        }
        hits.clear();
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        ctx.fill(0, 0, width, height, 0x90000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.bg());
        Render2D.outline(ctx, x0, y0, W, H, 0xFF2C2C36);
        ctx.fill(x0, y0 + 1, x0 + W - 1, y0 + 2, Theme.ACCENT);

        // шапка
        Compat.texScaled(ctx, LOGO, x0 + 18, y0 + 16, 38, 38, 64, 64);
        ctx.drawText(textRenderer, "OCL-Client", x0 + 68, y0 + 20, Theme.TEXT, true);
        ctx.drawText(textRenderer, "OneClickLabs · вход в аккаунт", x0 + 68, y0 + 35, Theme.TEXT_DIM, false);
        ctx.fill(x0 + 18, y0 + 64, x0 + W - 18, y0 + 65, 0xFF2C2C36);

        int x = x0 + 18, w = W - 36;
        OclCloud.AuthFlow flow = OclCloud.authFlow();
        int y = y0 + 78;
        if (flow != null && flow.site) {
            ctx.drawText(textRenderer, "Подтвердите вход на сайте", x, y, Theme.TEXT, false);
            y += 18;
            ctx.drawText(textRenderer, "Код подключения", x, y, Theme.TEXT_DIM, false);
            y += 12;
            Render2D.round(ctx, x, y, w, 38, 0xFF141419);
            Render2D.outline(ctx, x, y, w, 38, 0xFF2C2C36);
            String code = flow.userCode == null ? "" : flow.userCode;
            int cw = textRenderer.getWidth(code);
            int center = x0 + W / 2;
            ctx.drawText(textRenderer, code, center - cw / 2, y + 12, Theme.TEXT, true);
            y += 48;

            long left = Math.max(0, (flow.expiresAt - System.currentTimeMillis()) / 1000L);
            String wait = "Ожидаем подтверждение… (" + left + " с)";
            ctx.drawText(textRenderer, wait, x, y, OclCloud.busy() ? Theme.TEXT_DIM : 0xFF7CE38B, false);
            y += 20;

            button(ctx, x, y, 150, 24, "Открыть сайт ещё раз", mx, my, true, OclCloud::openAuthUrl);
            button(ctx, x + 158, y, 104, 24, "Новый код", mx, my, false, () -> {
                OclCloud.cancelSiteAuth();
                startAuth();
            });
            button(ctx, x + 270, y, 124, 24, "Отменить", mx, my, false, () -> {
                note = "";
                OclCloud.cancelSiteAuth();
            });
            y += 34;

            String link = flow.verificationUrl == null ? "" : flow.verificationUrl;
            ctx.drawText(textRenderer, textRenderer.trimToWidth("Страница connect.html открыта в браузере", w), x, y, Theme.TEXT_DIM, false);
            y += 12;
            ctx.drawText(textRenderer, textRenderer.trimToWidth(link, w), x, y, 0xFF6AA0FF, false);
        } else {
            ctx.drawText(textRenderer, "Вход через сайт OCL", x, y, Theme.TEXT, false);
            y += 18;
            ctx.drawText(textRenderer, "1. Нажмите кнопку — откроется сайт connect.html.", x, y, Theme.TEXT_DIM, false);
            y += 14;
            ctx.drawText(textRenderer, "2. Войдите в OCL-ID и подтвердите подключение.", x, y, Theme.TEXT_DIM, false);
            y += 14;
            ctx.drawText(textRenderer, "3. После подтверждения меню откроется само.", x, y, Theme.TEXT_DIM, false);
            y += 28;

            boolean creating = OclCloud.busy();
            button(ctx, x, y, 186, 26, creating ? "Создаём код…" : "Войти через сайт", mx, my, true, this::startAuth);
            button(ctx, x + 194, y, 120, 26, "Закрыть", mx, my, false, this::close);
            y += 38;

            Render2D.round(ctx, x, y, w, 38, 0xFF141419);
            Render2D.outline(ctx, x, y, w, 38, 0xFF2C2C36);
            ctx.drawText(textRenderer, "Один вход для сайта, косметики и облака OCL.", x + 10, y + 8, Theme.TEXT_DIM, false);
            ctx.drawText(textRenderer, "Код действует 10 минут.", x + 10, y + 21, Theme.TEXT_DIM, false);
        }

        String status = System.currentTimeMillis() < noteUntil && !note.isEmpty() ? note : OclCloud.status();
        if (status != null && !status.isEmpty()) {
            int col = status.startsWith("Нет связи") || status.contains("ошибк") || status.startsWith("Сессия")
                    || status.startsWith("Срок") || status.startsWith("Код истёк") || status.startsWith("Не удалось")
                    ? 0xFFFF8A8A : Theme.ACCENT;
            ctx.drawText(textRenderer, textRenderer.trimToWidth(status, w), x, y0 + H - 28, col, false);
        }

        if (flow == null || !flow.site) {
            button(ctx, x + w - 96, y0 + H - 34, 96, 20, "ESC", mx, my, false, this::close);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return true;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
