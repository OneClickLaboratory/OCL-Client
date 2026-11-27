package dev.ocl.client.gui.menu;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Область и инструменты, которые экран выдаёт странице для отрисовки. */
public record PageContext(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h) {
    public boolean inside(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
