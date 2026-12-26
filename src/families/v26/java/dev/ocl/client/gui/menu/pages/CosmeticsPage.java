package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.util.Compat;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/**
 * Косметика. Слева — панель «Надето на твой скин» (превью игрока и что на нём надето, крестик снимает),
 * справа — выбор: вкладки «Плащи» / «Банданы» и карточки предметов (клик — надеть, ещё клик — снять).
 */
public final class CosmeticsPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int LEFT_W = 130, CARD_W = 72, CARD_H = 96, GAP = 8, TIER_STRIP = 4;
    private static final int TIER_GOLD = 0xFFF2C94C, TIER_DIAMOND = 0xFF7DD3FC, TIER_AMETHYST = 0xFFC084FC;

    private static int tierColor(int level) {
        if (level == 2) return TIER_DIAMOND;
        if (level == 3) return TIER_AMETHYST;
        return TIER_GOLD;
    }

    private static String tierLabel(int level) {
        if (level == 2) return "Tier Ⅱ";
        if (level == 3) return "Tier Ⅲ";
        return "Tier Ⅰ";
    }

    private final List<Hit> hits = new ArrayList<>();
    private int tab; // 0 плащи, 1 банданы, 2 щиты

    @Override
    public void render(PageContext c, int mx, int my) {
        GuiGraphicsExtractor ctx = c.ctx();
        Font tr = c.tr();
        Minecraft mc = Minecraft.getInstance();
        hits.clear();
        int x = c.x(), y = c.y(), w = c.w(), h = c.h();

        // ---------- левая панель: что надето ----------
        int ph = h;
        Render2D.round(ctx, x, y, LEFT_W, ph, MenuBackground.panel(Theme.CARD));
        ctx.text(tr, "Надето на твой скин", x + 8, y + 7, Theme.TEXT_DIM, false);
        int bx1 = x + 8, by1 = y + 20, bx2 = x + LEFT_W - 8, by2 = y + 150;
        Render2D.round(ctx, bx1, by1, bx2 - bx1, by2 - by1, 0x40000000);
        if (mc.player != null) {
            InventoryScreen.extractEntityInInventoryFollowsMouse(ctx, bx1, by1, bx2, by2, 50, 0.0625f, mx, my, mc.player);
        } else {
            ctx.text(tr, "Превью — в игре", bx1 + 10, by1 + 50, Theme.TEXT_DIM, false);
        }
        int ry = by2 + 8;
        Cosmetics.Item cape = Cosmetics.cape(), band = Cosmetics.bandana(), shield = Cosmetics.shield();
        equippedRow(ctx, tr, x + 8, ry, LEFT_W - 16, "Плащ", cape, mx, my, () -> Cosmetics.setCape(""));
        equippedRow(ctx, tr, x + 8, ry + 20, LEFT_W - 16, "Бандана", band, mx, my, () -> Cosmetics.setBandana(""));
        equippedRow(ctx, tr, x + 8, ry + 40, LEFT_W - 16, "Щит", shield, mx, my, () -> Cosmetics.setShield(""));
        ctx.text(tr, "Видно только тебе", x + 8, y + ph - 14, 0xFF6E6E78, false);

        // ---------- правая часть: выбор ----------
        int rx = x + LEFT_W + 10, rw = w - LEFT_W - 10;
        String[] tabs = {"Плащи", "Банданы", "Щиты"};
        int tx = rx;
        for (int i = 0; i < tabs.length; i++) {
            int tw = tr.width(tabs[i]) + 20;
            boolean sel = tab == i;
            boolean hov = mx >= tx && mx < tx + tw && my >= y && my < y + 18;
            Render2D.round(ctx, tx, y, tw, 18, MenuBackground.panel(sel || hov ? Theme.CARD_HI : Theme.CARD));
            if (sel) ctx.fill(tx + 2, y + 16, tx + tw - 2, y + 18, Theme.ACCENT);
            ctx.text(tr, tabs[i], tx + 10, y + 5, sel ? Theme.TEXT : Theme.TEXT_DIM, false);
            int idx = i;
            hits.add(new Hit(tx, y, tw, 18, () -> tab = idx));
            tx += tw + 4;
        }

        List<Cosmetics.Item> items = tab == 0 ? Cosmetics.CAPES : tab == 1 ? Cosmetics.BANDANAS : Cosmetics.SHIELDS;
        Cosmetics.Item cur = tab == 0 ? cape : tab == 1 ? band : shield;
        int perRow = Math.max(1, (rw + GAP) / (CARD_W + GAP));
        int gy = y + 28;
        for (int i = -1; i < items.size(); i++) {
            int n = i + 1;
            int cx = rx + (n % perRow) * (CARD_W + GAP);
            int cy = gy + (n / perRow) * (CARD_H + GAP);
            Cosmetics.Item it = i < 0 ? null : items.get(i);
            boolean sel = it == null ? cur == null : cur != null && cur.id().equals(it.id());
            boolean hov = mx >= cx && mx < cx + CARD_W && my >= cy && my < cy + CARD_H;
            Render2D.round(ctx, cx, cy, CARD_W, CARD_H, MenuBackground.panel(sel || hov ? Theme.CARD_HI : Theme.CARD));
            if (it != null) Render2D.round(ctx, cx, cy, TIER_STRIP, CARD_H, tierColor(it.tier()));
            if (it == null) {
                ctx.text(tr, "—", cx + CARD_W / 2 - tr.width("—") / 2, cy + 38, Theme.TEXT_DIM, false);
                center(ctx, tr, "Нет", cx, cy + CARD_H - 14, sel ? Theme.TEXT : Theme.TEXT_DIM);
            } else {
                drawIcon(ctx, it, cx + CARD_W / 2, cy + 14, 0.5f, tab == 1 ? 32 : 64);
                String tl = tierLabel(it.tier());
                String tt = tr.plainSubstrByWidth(tl, CARD_W - TIER_STRIP - 6);
                ctx.text(tr, tt, cx + TIER_STRIP + (CARD_W - TIER_STRIP - tr.width(tt)) / 2, cy + 3, tierColor(it.tier()), false);
                center(ctx, tr, it.title(), cx, cy + CARD_H - 14, sel ? Theme.TEXT : 0xFFB4B4BE);
            }
            int selLeft = it == null ? cx : cx + TIER_STRIP;
            if (sel) {
                if (it == null) ctx.fill(cx, cy, cx + 1, cy + CARD_H, Theme.ACCENT);
                ctx.fill(selLeft, cy, cx + CARD_W, cy + 1, Theme.ACCENT);
                ctx.fill(selLeft, cy + CARD_H - 1, cx + CARD_W, cy + CARD_H, Theme.ACCENT);
                ctx.fill(cx + CARD_W - 1, cy, cx + CARD_W, cy + CARD_H, Theme.ACCENT);
            }
            hits.add(new Hit(cx, cy, CARD_W, CARD_H, () -> {
                String id = it == null ? "" : it.id();
                if (tab == 0) Cosmetics.setCape(sel ? "" : id); else if (tab == 1) Cosmetics.setBandana(sel ? "" : id); else Cosmetics.setShield(sel ? "" : id);
            }));
        }
    }

    private void equippedRow(GuiGraphicsExtractor ctx, Font tr, int x, int y, int w, String label, Cosmetics.Item it, int mx, int my, Runnable remove) {
        Render2D.round(ctx, x, y, w, 16, MenuBackground.panel(Theme.CARD_HI));
        String v = it == null ? "—" : it.title();
        ctx.text(tr, label + ": ", x + 5, y + 4, Theme.TEXT_DIM, false);
        ctx.text(tr, tr.plainSubstrByWidth(v, w - 50 - tr.width(label + ": ") + 20), x + 5 + tr.width(label + ": "), y + 4, it == null ? Theme.TEXT_DIM : Theme.TEXT, false);
        if (it != null) {
            boolean hov = mx >= x + w - 14 && mx < x + w && my >= y && my < y + 16;
            ctx.text(tr, "×", x + w - 10, y + 4, hov ? 0xFFFF6B6B : Theme.TEXT_DIM, false);
            hits.add(new Hit(x + w - 14, y, 14, 16, remove));
        }
    }

    private static void center(GuiGraphicsExtractor ctx, Font tr, String s, int cardX, int y, int color) {
        String t = tr.plainSubstrByWidth(s, CARD_W - 6);
        ctx.text(tr, t, cardX + (CARD_W - tr.width(t)) / 2, y, color, false);
    }

    /** Рисует иконку по центру cx со сдвигом y; scale уменьшает исходную картинку (80×128 → 40×64, 128×64 → 64×32). */
    private static void drawIcon(GuiGraphicsExtractor ctx, Cosmetics.Item it, int cx, int y, float scale, int boxH) {
        int w = Math.round(it.iconW() * scale), h = Math.round(it.iconH() * scale);
        Compat.push(ctx);
        Compat.translate(ctx, (float) (cx - w / 2), (float) (y + (boxH - h) / 2 + (boxH == 32 ? 16 : 0)), 0f);
        Compat.scale(ctx, scale, scale, 1f);
        Compat.tex(ctx, it.icon(), 0, 0, 0f, 0f, it.iconW(), it.iconH(), it.iconW(), it.iconH());
        Compat.pop(ctx);
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        for (Hit h : hits) {
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        return false;
    }
}
