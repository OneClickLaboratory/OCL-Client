package dev.ocl.client.util;

import net.minecraft.client.gui.DrawContext;

public final class Render2D {
    private Render2D() {}

    /** Прямоугольник со скруглением 1px по углам. */
    public static void round(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x + 1, y, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }
}
