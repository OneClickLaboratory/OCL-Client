package dev.ocl.client.util;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** Мелкие помощники для отрисовки HUD. */
public final class Hud {
    private Hud() {}

    public static int sw() { return MinecraftClient.getInstance().getWindow().getScaledWidth(); }
    public static int sh() { return MinecraftClient.getInstance().getWindow().getScaledHeight(); }
    public static int right(int w) { return sw() - w - 6; }

    /** Фон HUD-блока с настраиваемыми цветом, скруглением и обводкой. */
    public static void bg(DrawContext ctx, int x, int y, int w, int h) {
        Module m = HudStyleRuntime.current();
        int fill = Theme.hudBg();
        int radius = m == null ? 1 : m.hudBgRadius();
        if ((fill >>> 24) != 0) Render2D.shape(ctx, x, y, w, h, radius, fill);
        if (m != null && m.hudBgBorderEnabled()) {
            int border = 0xFF000000 | (m.hudBgBorderColorRgb() & 0xFFFFFF);
            Render2D.shapeOutline(ctx, x, y, w, h, radius, m.hudBgBorderWidth(), border);
        }
    }

    /** Плашка с необязательной акцентной полоской слева (по умолчанию выключена). */
    public static void panel(DrawContext ctx, int x, int y, int w, int h) {
        bg(ctx, x, y, w, h);
        accentBar(ctx, x, y, 2, h);
    }

    /** Акцентная полоса слева: рисуется, только если включена в настройках HUD этого элемента. */
    public static void accentBar(DrawContext ctx, int x, int y, int w, int h) {
        accentBar(ctx, x, y, w, h, Theme.ACCENT);
    }

    public static void accentBar(DrawContext ctx, int x, int y, int w, int h, int color) {
        if (!HudStyleRuntime.accentBarEnabled(HudStyleRuntime.current())) return;
        ctx.fill(x, y, x + w, y + h, color);
    }

    public static int withAlpha(int rgb, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (rgb & 0xFFFFFF);
    }

    /** Красный → жёлтый → зелёный по доле 0..1. */
    public static int ratioColor(float r) {
        r = Math.max(0f, Math.min(1f, r));
        int red = r < 0.5f ? 255 : (int) (255 * (1 - r) * 2);
        int green = r > 0.5f ? 255 : (int) (255 * r * 2);
        return 0xFF000000 | (red << 16) | (green << 8) | 0x30;
    }
}
