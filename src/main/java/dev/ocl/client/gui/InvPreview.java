package dev.ocl.client.gui;

import dev.ocl.client.util.InvTemplates;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;

/** Рисует инвентарь 9×4 (основной инвентарь сверху, хотбар снизу) — и маленьким превью, и крупной сеткой для редактора. */
public final class InvPreview {
    private InvPreview() {}

    public static int gap(int cell) { return cell >= 16 ? 4 : 2; }
    public static int width(int cell) { return 9 * cell; }
    public static int height(int cell) { return 4 * cell + gap(cell); }

    /** Индекс слота PlayerInventory для клетки (row 0–2 — основной инвентарь, row 3 — хотбар). */
    public static int index(int row, int col) { return row < 3 ? 9 + row * 9 + col : col; }

    public static int cellX(int x, int col, int cell) { return x + col * cell; }
    public static int cellY(int y, int row, int cell) { return y + row * cell + (row == 3 ? gap(cell) : 0); }

    /** Индекс слота под курсором или -1. */
    public static int hit(int x, int y, int cell, double mx, double my) {
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 9; c++) {
                int cx = cellX(x, c, cell), cy = cellY(y, r, cell);
                if (mx >= cx && mx < cx + cell && my >= cy && my < cy + cell) return index(r, c);
            }
        }
        return -1;
    }

    // ---- броня и вторая рука: ряд под инвентарём (слоты 36 ботинки, 37 поножи, 38 нагрудник, 39 шлем, 40 вторая рука) ----
    private static final int[] EXTRA_ORDER = {39, 38, 37, 36, 40}; // шлем, нагрудник, поножи, ботинки, … вторая рука
    private static final String[] EXTRA_LABEL = {"Шлем", "Грудь", "Ноги", "Боты", "Рука"};

    private static int extraCol(int k) { return k < 4 ? k : 8; }
    public static int extraY(int y, int cell) { return y + height(cell) + 6; }

    /** Индекс слота 36–40 под курсором или -1. */
    public static int extraHit(int x, int y, int cell, double mx, double my) {
        int cy = extraY(y, cell);
        for (int k = 0; k < EXTRA_ORDER.length; k++) {
            int cx = cellX(x, extraCol(k), cell);
            if (mx >= cx && mx < cx + cell && my >= cy && my < cy + cell) return EXTRA_ORDER[k];
        }
        return -1;
    }

    public static void drawExtras(DrawContext ctx, TextRenderer tr, InvTemplates.Tpl t, int x, int y, int cell, int hoverIndex) {
        int cy = extraY(y, cell);
        for (int k = 0; k < EXTRA_ORDER.length; k++) {
            int idx = EXTRA_ORDER[k];
            int cx = cellX(x, extraCol(k), cell);
            ItemStack s = t.get(idx);
            int bg = idx == hoverIndex ? 0xFF3C3C48 : (!s.isEmpty() ? 0xFF2C2C36 : 0xFF202028);
            ctx.fill(cx, cy, cx + cell - 1, cy + cell - 1, bg);
            if (s.isEmpty()) {
                ctx.getMatrices().push();
                ctx.getMatrices().translate((float) cx + 2f, (float) cy + cell / 2f - 3f, 0f);
                ctx.getMatrices().scale(0.6f, 0.6f, 1f);
                ctx.drawText(tr, EXTRA_LABEL[k], 0, 0, 0xFF6E6E78, false);
                ctx.getMatrices().pop();
            } else {
                int ix = cx + (cell - 1 - 16) / 2, iy = cy + (cell - 1 - 16) / 2;
                ctx.drawItem(s, ix, iy);
                ctx.drawStackOverlay(tr, s, ix, iy);
            }
        }
    }

    /** Рамка вокруг слота хотбара, который в основной руке. */
    public static void outlineSelected(DrawContext ctx, int x, int y, int cell, int slot) {
        if (slot < 0 || slot > 8) return;
        int cx = cellX(x, slot, cell), cy = cellY(y, 3, cell);
        int c = 0xFFFFD84A;
        ctx.fill(cx - 1, cy - 1, cx + cell, cy, c);
        ctx.fill(cx - 1, cy + cell - 1, cx + cell, cy + cell, c);
        ctx.fill(cx - 1, cy - 1, cx, cy + cell, c);
        ctx.fill(cx + cell - 1, cy - 1, cx + cell, cy + cell, c);
    }

    public static void draw(DrawContext ctx, TextRenderer tr, InvTemplates.Tpl t, int x, int y, int cell, boolean overlay, int hoverIndex) {
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 9; c++) {
                int idx = index(r, c);
                int cx = cellX(x, c, cell), cy = cellY(y, r, cell);
                ItemStack s = t.get(idx);
                int bg = idx == hoverIndex ? 0xFF3C3C48 : (!s.isEmpty() ? 0xFF2C2C36 : 0xFF202028);
                ctx.fill(cx, cy, cx + cell - 1, cy + cell - 1, bg);
                if (s.isEmpty()) continue;
                if (cell >= 16) {
                    int ix = cx + (cell - 1 - 16) / 2, iy = cy + (cell - 1 - 16) / 2;
                    ctx.drawItem(s, ix, iy);
                    if (overlay) ctx.drawStackOverlay(tr, s, ix, iy);
                } else {
                    float sc = (cell - 1) / 16f;
                    ctx.getMatrices().push();
                    ctx.getMatrices().translate((float) cx, (float) cy, 0f);
                    ctx.getMatrices().scale(sc, sc, 1f);
                    ctx.drawItem(s, 0, 0);
                    ctx.getMatrices().pop();
                }
            }
        }
    }
}
