package dev.ocl.client.util;

import dev.ocl.client.gui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Мелкие помощники для отрисовки HUD. */
public final class Hud {
    private Hud() {}

    public static int sw() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
    public static int sh() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }
    public static int right(int w) { return sw() - w - 6; }

    /** Плашка с акцентной полоской слева. */
    public static void panel(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
        Render2D.round(ctx, x, y, w, h, Theme.hudBg());
        ctx.fill(x, y, x + 2, y + h, Theme.ACCENT);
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
