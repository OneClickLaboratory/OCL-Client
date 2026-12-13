package dev.ocl.client.gui;

import dev.ocl.client.module.misc.BinderModule;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.BindManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.List;

/**
 * Радиальное колесо. Зажал клавишу → навёл курсор → отпустил: выбрано.
 * Быстро нажал и отпустил → колесо остаётся открытым, выбор кликом (повторное нажатие клавиши или Esc закрывает).
 */
public class BindWheelScreen extends OclScreen {
    public static long lastClosed;

    private static final double XSTRETCH = 1.55;
    private static final int BW = 80, BH = 28;

    private final List<BindManager.Bind> entries;
    private final KeybindSetting key;
    private final String header;
    private final long openedAt = System.currentTimeMillis();
    private boolean tapMode, wasDown = true;
    private int hovered = -1;

    public BindWheelScreen(List<BindManager.Bind> entries, KeybindSetting key) {
        this(entries, key, null);
    }

    /** header — что писать в центре, пока ничего не выбрано (например, ник игрока). */
    public BindWheelScreen(List<BindManager.Bind> entries, KeybindSetting key, String header) {
        super(Text.literal("Колесо"));
        this.entries = entries;
        this.key = key;
        this.header = header;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void removed() { lastClosed = System.currentTimeMillis(); }

    private double radius() {
        BinderModule m = BinderModule.INSTANCE;
        return m == null ? 80 : m.radius.get();
    }

    private int hoverAt(double mx, double my) {
        int n = entries.size();
        double dx = (mx - width / 2.0) / XSTRETCH, dy = my - height / 2.0;
        if (n == 0 || Math.hypot(dx, dy) < 22) return -1;
        double ang = Math.atan2(dx, -dy);
        if (ang < 0) ang += 2 * Math.PI;
        return (int) Math.round(ang / (2 * Math.PI / n)) % n;
    }

    @Override
    public void tick() {
        if (client == null) return;
        boolean down = key.isDown(client.getWindow().getHandle());
        if (!tapMode) {
            if (!down) {
                if (System.currentTimeMillis() - openedAt >= 250) choose(hovered);
                else tapMode = true;
            }
        } else if (down && !wasDown) {
            close();
        }
        wasDown = down;
    }

    private void choose(int idx) {
        if (idx < 0 || idx >= entries.size()) { close(); return; }
        BindManager.Bind b = entries.get(idx);
        client.setScreen(null);
        BindManager.run(b);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int h = hoverAt(mx, my);
            if (h >= 0) { choose(h); return true; }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0x70000000);
        int cx = width / 2, cy = height / 2, n = entries.size();
        double ry = radius(), rx = ry * XSTRETCH;
        hovered = hoverAt(mx, my);

        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            int ex = (int) (cx + rx * Math.sin(a)), ey = (int) (cy - ry * Math.cos(a));
            int x = ex - BW / 2, y = ey - BH / 2;
            BindManager.Bind b = entries.get(i);
            boolean hov = i == hovered;
            ctx.fill(x - 1, y - 1, x + BW + 1, y + BH + 1, hov ? 0xFFFFFFFF : 0xFF000000);
            ctx.fill(x, y, x + BW, y + BH, hov ? Theme.ACCENT : Theme.CARD);
            String label = BindManager.label(b);
            ItemStack icon = BindManager.icon(b);
            if (!icon.isEmpty()) {
                ctx.drawItem(icon, x + 4, y + 6);
                ctx.drawText(textRenderer, textRenderer.trimToWidth(label, BW - 28), x + 24, y + 10, Theme.TEXT, true);
            } else {
                String t = textRenderer.trimToWidth(label, BW - 8);
                ctx.drawText(textRenderer, t, x + (BW - textRenderer.getWidth(t)) / 2, y + 10, Theme.TEXT, true);
            }
        }

        String title = hovered >= 0 ? BindManager.label(entries.get(hovered)) : (header != null ? header : "Выбери действие");
        ctx.drawCenteredTextWithShadow(textRenderer, title, cx, cy - 10, Theme.TEXT);
        String hint = tapMode ? "Клик — выбрать, Esc — закрыть" : "Отпусти клавишу, чтобы выбрать";
        ctx.drawCenteredTextWithShadow(textRenderer, hint, cx, cy + 2, Theme.TEXT_DIM);
    }
}
