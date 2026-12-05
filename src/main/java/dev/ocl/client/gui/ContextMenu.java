package dev.ocl.client.gui;

import dev.ocl.client.util.Compat;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/** Простое контекстное меню (ПКМ). Рисуется поверх всего, закрывается любым кликом. */
public final class ContextMenu {
    public record Entry(String label, Runnable action, int color) {
        public Entry(String label, Runnable action) { this(label, action, Theme.TEXT); }
    }

    private static final int ROW = 14, PAD = 3;

    private final List<Entry> entries = new ArrayList<>();
    private boolean open;
    private int x, y, w;

    public boolean isOpen() { return open; }
    public void close() { open = false; }

    public void open(TextRenderer tr, int mx, int my, int screenW, int screenH, List<Entry> list) {
        entries.clear();
        entries.addAll(list);
        w = 60;
        for (Entry e : entries) w = Math.max(w, tr.getWidth(e.label) + 16);
        int h = entries.size() * ROW + PAD * 2;
        x = Math.max(2, Math.min(mx, screenW - w - 2));
        y = Math.max(2, Math.min(my, screenH - h - 2));
        open = true;
    }

    public void render(DrawContext ctx, TextRenderer tr, int mx, int my) {
        if (!open) return;
        Compat.push(ctx);
        Compat.translate(ctx, 0f, 0f, 600f);
        int h = entries.size() * ROW + PAD * 2;
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.ACCENT);
        ctx.fill(x, y, x + w, y + h, 0xFF16161B);
        for (int i = 0; i < entries.size(); i++) {
            int ry = y + PAD + i * ROW;
            boolean in = mx >= x && mx < x + w && my >= ry && my < ry + ROW;
            if (in) ctx.fill(x + 1, ry, x + w - 1, ry + ROW, Theme.CARD_HI);
            ctx.drawText(tr, entries.get(i).label, x + 8, ry + 3, entries.get(i).color, false);
        }
        Compat.pop(ctx);
    }

    /** Обрабатывает клик; меню закрывается в любом случае. Возвращает true, если клик «съеден». */
    public boolean click(double mx, double my) {
        if (!open) return false;
        open = false;
        for (int i = 0; i < entries.size(); i++) {
            int ry = y + PAD + i * ROW;
            if (mx >= x && mx < x + w && my >= ry && my < ry + ROW) {
                entries.get(i).action.run();
                break;
            }
        }
        return true;
    }
}
