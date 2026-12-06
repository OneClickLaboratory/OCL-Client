package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.misc.BinderModule;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.BindManager;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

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
    private final long openedAt = System.currentTimeMillis();
    private boolean tapMode, wasDown = true;
    private int hovered = -1;

    public BindWheelScreen(List<BindManager.Bind> entries, KeybindSetting key) {
        super(Component.literal("Колесо"));
        this.entries = entries;
        this.key = key;
    }

    @Override public boolean isPauseScreen() { return false; }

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
        if (minecraft == null) return;
        boolean down = key.isDown(minecraft.getWindow().handle());
        if (!tapMode) {
            if (!down) {
                if (System.currentTimeMillis() - openedAt >= 250) choose(hovered);
                else tapMode = true;
            }
        } else if (down && !wasDown) {
            onClose();
        }
        wasDown = down;
    }

    private void choose(int idx) {
        if (idx < 0 || idx >= entries.size()) { onClose(); return; }
        BindManager.Bind b = entries.get(idx);
        Mc26.setScreen(null);
        BindManager.run(b);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (button == 0) {
            int h = hoverAt(mx, my);
            if (h >= 0) { choose(h); return true; }
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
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
                ctx.item(icon, x + 4, y + 6);
                ctx.text(font, font.plainSubstrByWidth(label, BW - 28), x + 24, y + 10, Theme.TEXT, true);
            } else {
                String t = font.plainSubstrByWidth(label, BW - 8);
                ctx.text(font, t, x + (BW - font.width(t)) / 2, y + 10, Theme.TEXT, true);
            }
        }

        String title = hovered >= 0 ? BindManager.label(entries.get(hovered)) : "Выбери действие";
        ctx.centeredText(font, title, cx, cy - 10, Theme.TEXT);
        String hint = tapMode ? "Клик — выбрать, Esc — закрыть" : "Отпусти клавишу, чтобы выбрать";
        ctx.centeredText(font, hint, cx, cy + 2, Theme.TEXT_DIM);
    }
}
