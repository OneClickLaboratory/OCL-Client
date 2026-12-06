package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.util.BlockColors;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/**
 * Builder studio → «Блоки по цвету»: крутишь палитру (оттенок, насыщенность, яркость) —
 * справа сразу подбираются блоки ближайшего цвета. В творческом режиме клик выдаёт блок в руку.
 */
public final class BuilderPalettePage extends MenuModel.Page {
    private float hue = 0.58f, sat = 0.6f, val = 0.8f;
    private int drag; // 0 — нет, 1 — квадрат S/V, 2 — полоса оттенка
    private int sqX, sqY, sqS, barX, barW;

    private List<BlockColors.Entry> shown = new ArrayList<>();
    private int shownRgb = -1;
    private int hoverIdx = -1;
    private String msg = "";

    private int currentRgb() { return BlockColors.hsv(hue, sat, val); }

    private void rebuild() {
        int rgb = currentRgb();
        shownRgb = rgb;
        List<BlockColors.Entry> all = new ArrayList<>(BlockColors.entries());
        all.sort(Comparator.comparingDouble(e -> BlockColors.distance(rgb, e)));
        shown = new ArrayList<>(all.subList(0, Math.min(60, all.size())));
    }

    @Override
    public void render(PageContext c, int mx, int my) {
        GuiGraphicsExtractor ctx = c.ctx();
        int x = c.x(), y = c.y();

        if (!BlockColors.ready()) BlockColors.step(8);

        // перетаскивание: координаты берём из кадра
        if (drag == 1) {
            sat = clamp((mx - sqX) / (float) sqS);
            val = 1f - clamp((my - sqY) / (float) sqS);
        } else if (drag == 2) {
            hue = clamp((mx - barX) / (float) barW) * 0.999f;
        }

        // ---- палитра ----
        sqS = Math.min(120, c.h() - 60);
        sqX = x;
        sqY = y + 4;
        int step = 4;
        for (int i = 0; i < sqS; i += step) {
            for (int j = 0; j < sqS; j += step) {
                float s = i / (float) sqS, v = 1f - j / (float) sqS;
                ctx.fill(sqX + i, sqY + j, sqX + i + step, sqY + j + step, 0xFF000000 | BlockColors.hsv(hue, s, v));
            }
        }
        int px = sqX + Math.round(sat * (sqS - 1)), py = sqY + Math.round((1f - val) * (sqS - 1));
        ctx.fill(px - 3, py - 1, px + 4, py + 2, 0xFFFFFFFF);
        ctx.fill(px - 1, py - 3, px + 2, py + 4, 0xFFFFFFFF);
        ctx.fill(px - 2, py, px + 3, py + 1, 0xFF000000);
        ctx.fill(px, py - 2, px + 1, py + 3, 0xFF000000);

        barX = x;
        barW = sqS;
        int barY = sqY + sqS + 8;
        for (int i = 0; i < barW; i++) {
            ctx.fill(barX + i, barY, barX + i + 1, barY + 12, 0xFF000000 | BlockColors.hsv(i / (float) barW, 1f, 1f));
        }
        int hx = barX + Math.round(hue * (barW - 1));
        ctx.fill(hx - 1, barY - 2, hx + 2, barY + 14, 0xFFFFFFFF);

        int rgb = currentRgb();
        int swY = barY + 20;
        ctx.fill(x, swY, x + sqS, swY + 16, 0xFF000000 | rgb);
        String hex = String.format("#%06X", rgb);
        ctx.text(c.tr(), hex, x, swY + 22, Theme.TEXT, false);

        // ---- блоки ----
        int gx = x + sqS + 18;
        int gw = c.w() - (gx - x);
        if (!BlockColors.ready()) {
            ctx.text(c.tr(), "Индексация блоков… " + Math.round(BlockColors.progress() * 100) + "%", gx, y + 6, Theme.TEXT_DIM, false);
        } else {
            if (shownRgb != rgb) rebuild();
            ctx.text(c.tr(), "Блоки этого цвета (ближайшие сверху)", gx, y + 6, Theme.TEXT_DIM, false);
        }
        int cell = 22;
        int cols = Math.max(1, gw / cell);
        int gy = y + 20;
        hoverIdx = -1;
        for (int i = 0; i < shown.size(); i++) {
            int cx = gx + (i % cols) * cell, cy = gy + (i / cols) * cell;
            if (cy + cell > y + c.h() - 14) break;
            boolean hov = mx >= cx && mx < cx + cell && my >= cy && my < cy + cell;
            if (hov) hoverIdx = i;
            Render2D.round(ctx, cx, cy, cell - 2, cell - 2, hov ? Theme.CARD_HI : Theme.CARD);
            ctx.item(new ItemStack(shown.get(i).item), cx + 1, cy + 1);
        }
        if (hoverIdx >= 0) {
            BlockColors.Entry e = shown.get(hoverIdx);
            ctx.text(c.tr(), Mc26.itemName(e.item).getString() + "  " + String.format("#%06X", e.rgb), gx, y + c.h() - 10, Theme.TEXT, false);
        } else if (!msg.isEmpty()) {
            ctx.text(c.tr(), msg, gx, y + c.h() - 10, Theme.TEXT_DIM, false);
        }
    }

    private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        if (mx >= sqX && mx < sqX + sqS && my >= sqY && my < sqY + sqS) { drag = 1; return true; }
        int barY = sqY + sqS + 8;
        if (mx >= barX && mx < barX + barW && my >= barY - 2 && my < barY + 14) { drag = 2; return true; }
        if (hoverIdx >= 0 && hoverIdx < shown.size()) {
            giveToHand(shown.get(hoverIdx));
            return true;
        }
        return false;
    }

    private void giveToHand(BlockColors.Entry e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) return;
        if (!mc.player.getAbilities().instabuild) {
            msg = "Выдача работает только в творческом режиме";
            return;
        }
        int slot = mc.player.getInventory().getSelectedSlot();
        ItemStack st = new ItemStack(e.item, 64);
        mc.player.getInventory().setItem(slot, st);
        mc.gameMode.handleCreativeModeItemAdd(st, 36 + slot);
        msg = "Выдано: " + Mc26.itemName(e.item).getString();
    }

    @Override public boolean mouseDragged(double mx) { return drag != 0; }
    @Override public void mouseReleased() { drag = 0; }
    @Override public void blur() { drag = 0; }
}
