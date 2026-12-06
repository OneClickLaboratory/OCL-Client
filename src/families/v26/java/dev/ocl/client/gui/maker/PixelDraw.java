package dev.ocl.client.gui.maker;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Рисование пикселей картинки в GUI заливками (без текстур). */
public final class PixelDraw {
    private PixelDraw() {}

    /** Миниатюра: любую картинку ужимает до ≤16 клеток в ширину; size — размер квадрата в пикселях GUI. */
    public static void thumb(GuiGraphicsExtractor ctx, int[] data, int w, int h, int x, int y, int size) {
        if (data == null || w <= 0 || h <= 0) return;
        int big = Math.max(w, h);
        int cells = Math.min(16, big);
        int cell = Math.max(1, size / cells);
        float scale = big / (float) cells;
        for (int gy = 0; gy < cells; gy++) {
            for (int gx = 0; gx < cells; gx++) {
                int sx = (int) (gx * scale), sy = (int) (gy * scale);
                if (sx >= w || sy >= h) continue;
                int c = data[sy * w + sx];
                if ((c >>> 24) == 0) continue;
                ctx.fill(x + gx * cell, y + gy * cell, x + (gx + 1) * cell, y + (gy + 1) * cell, c);
            }
        }
    }

    /** Участок картинки (sx, sy, sw, sh) один-в-один с увеличением cell. */
    public static void region(GuiGraphicsExtractor ctx, int[] data, int w, int sx, int sy, int sw, int sh, int x, int y, int cell) {
        if (data == null) return;
        for (int j = 0; j < sh; j++) {
            for (int i = 0; i < sw; i++) {
                int idx = (sy + j) * w + (sx + i);
                if (idx < 0 || idx >= data.length) continue;
                int c = data[idx];
                if ((c >>> 24) == 0) continue;
                ctx.fill(x + i * cell, y + j * cell, x + (i + 1) * cell, y + (j + 1) * cell, c);
            }
        }
    }
}
