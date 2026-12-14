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

    /** Прямоугольник со скруглёнными углами (радиус в пикселях). */
    public static void rounded(DrawContext ctx, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        for (int i = 0; i < h; i++) {
            int inset = 0;
            double dy;
            if (i < r) dy = r - i - 0.5;
            else if (i >= h - r) dy = i - (h - r) + 0.5;
            else dy = 0;
            if (dy > 0) {
                inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * (double) r - dy * dy)));
            }
            ctx.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
        }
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
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 400f);
        round(ctx, x, y, w, 16, 0xF0100014);
        outline(ctx, x, y, w, 16, 0xFF3A3A55);
        ctx.drawText(tr, text, x + 5, y + 4, 0xFFFFFFFF, false);
        Compat.pop(ctx);
    }
}
