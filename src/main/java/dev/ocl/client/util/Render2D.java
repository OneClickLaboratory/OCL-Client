package dev.ocl.client.util;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

public final class Render2D {
    private Render2D() {}

    /** Прямоугольник со скруглением 1px по углам. */
    public static void round(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x + 1, y, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** Рамка 1px. */
    public static void outline(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y, x + 1, y + h, color);
        ctx.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** Подсказка рядом с курсором (поверх всего). */
    public static void tooltip(DrawContext ctx, TextRenderer tr, String text, int mx, int my, int screenW) {
        int w = tr.getWidth(text) + 10;
        int x = Math.max(2, Math.min(mx + 10, screenW - w - 2));
        int y = Math.max(2, my - 22);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, 0f, 400f);
        round(ctx, x, y, w, 16, 0xF0100014);
        outline(ctx, x, y, w, 16, 0xFF3A3A55);
        ctx.drawText(tr, text, x + 5, y + 4, 0xFFFFFFFF, false);
        ctx.getMatrices().pop();
    }
}
