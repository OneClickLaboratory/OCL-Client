package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.cloud.OclCloud;
import dev.ocl.client.util.Compat;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.render.RenderLayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Косметика. Слева — панель «Надето на твой скин» (превью игрока и что на нём надето, крестик снимает),
 * справа — выбор: вкладки «Плащи» / «Щиты» и карточки предметов (клик — надеть, ещё клик — снять).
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

    private static int dimColor(int argb) {
        return (argb & 0x00FFFFFF) | 0xB3000000;
    }

    private final List<Hit> hits = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private int tab; // 0 плащи, 1 щиты
    private String note = "";

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        MinecraftClient mc = MinecraftClient.getInstance();
        hits.clear();
        int x = c.x(), y = c.y(), w = c.w(), h = c.h();

        // ---------- левая панель: что надето ----------
        int ph = h;
        Render2D.round(ctx, x, y, LEFT_W, ph, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, "Надето на твой скин", x + 8, y + 7, Theme.TEXT_DIM, false);
        int bx1 = x + 8, by1 = y + 20, bx2 = x + LEFT_W - 8, by2 = y + 150;
        Render2D.round(ctx, bx1, by1, bx2 - bx1, by2 - by1, 0x40000000);
        if (mc.player != null) {
            InventoryScreen.drawEntity(ctx, bx1, by1, bx2, by2, 50, 0.0625f, mx, my, mc.player);
        } else {
            ctx.drawText(tr, "Превью — в игре", bx1 + 10, by1 + 50, Theme.TEXT_DIM, false);
        }
        int ry = by2 + 8;
        Cosmetics.Item cape = Cosmetics.cape(), shield = Cosmetics.shield();
        equippedRow(ctx, tr, x + 8, ry, LEFT_W - 16, "Плащ", cape, mx, my, () -> Cosmetics.setCape(""));
        equippedRow(ctx, tr, x + 8, ry + 20, LEFT_W - 16, "Щит", shield, mx, my, () -> Cosmetics.setShield(""));
        String foot = !note.isEmpty() ? note : (!OclCloud.status().isEmpty() ? OclCloud.status()
                : (OclCloud.loggedIn()
                        ? (OclCloud.premiumActive() ? OclCloud.premiumTierLabel() + " • " + OclCloud.username()
                                : "Без подписки • " + OclCloud.username())
                        : "Вход через OCL-аккаунт"));
        ctx.drawText(tr, ellipsize(tr, foot, LEFT_W - 12), x + 8, y + ph - 14,
                note.isEmpty() ? 0xFF6E6E78 : 0xFFFFB86B, false);

        // ---------- правая часть: выбор ----------
        int rx = x + LEFT_W + 10, rw = w - LEFT_W - 10;
        String[] tabs = {"Плащи", "Щиты"};
        int tx = rx;
        for (int i = 0; i < tabs.length; i++) {
            int tw = tr.getWidth(tabs[i]) + 20;
            boolean sel = tab == i;
            boolean hov = mx >= tx && mx < tx + tw && my >= y && my < y + 18;
            Render2D.round(ctx, tx, y, tw, 18, MenuBackground.panel(sel || hov ? Theme.CARD_HI : Theme.CARD));
            if (sel) ctx.fill(tx + 2, y + 16, tx + tw - 2, y + 18, Theme.ACCENT);
            ctx.drawText(tr, tabs[i], tx + 10, y + 5, sel ? Theme.TEXT : Theme.TEXT_DIM, false);
            int idx = i;
            hits.add(new Hit(tx, y, tw, 18, () -> {
                if (tab != idx) scroll.reset();
                tab = idx;
                note = "";
            }));
            tx += tw + 4;
        }

        List<Cosmetics.Item> items = tab == 0 ? Cosmetics.CAPES : Cosmetics.SHIELDS;
        Cosmetics.Item cur = tab == 0 ? cape : shield;
        int gy = y + 28;
        int gh = Math.max(0, y + h - gy);
        int perRow = Math.max(1, (rw + GAP) / (CARD_W + GAP));
        int total = items.size() + 1;
        int rows = (total + perRow - 1) / perRow;
        int contentH = rows * CARD_H + Math.max(0, rows - 1) * GAP;
        int maxScroll = Math.max(0, contentH - gh);
        int offset = (int) Math.round(scroll.update(maxScroll));
        int screenW = MinecraftClient.getInstance().getWindow().getScaledWidth();
        String hoverHint = "";
        if (gh > 0) ctx.enableScissor(rx, gy, rx + rw, y + h);
        for (int i = -1; i < items.size(); i++) {
            int n = i + 1;
            int cx = rx + (n % perRow) * (CARD_W + GAP);
            int cy = gy + (n / perRow) * (CARD_H + GAP) - offset;
            if (cy + CARD_H <= gy || cy >= y + h) continue;
            Cosmetics.Item it = i < 0 ? null : items.get(i);
            boolean sel = it == null ? cur == null : cur != null && cur.id().equals(it.id());
            boolean hov = mx >= cx && mx < cx + CARD_W && my >= Math.max(cy, gy) && my < Math.min(cy + CARD_H, y + h);
            boolean locked = it != null && !OclCloud.isUsable(it.id());
            int tier = it == null ? 0 : OclCloud.itemTierLevel(it.id());
            Render2D.round(ctx, cx, cy, CARD_W, CARD_H, MenuBackground.panel(sel || hov ? Theme.CARD_HI : Theme.CARD));
            if (it != null) {
                Render2D.round(ctx, cx, cy, TIER_STRIP, CARD_H, locked ? dimColor(tierColor(tier)) : tierColor(tier));
            }
            if (it == null) {
                ctx.drawText(tr, "—", cx + CARD_W / 2 - tr.getWidth("—") / 2, cy + 38, Theme.TEXT_DIM, false);
                center(ctx, tr, "Нет", cx, cy + CARD_H - 14, sel ? Theme.TEXT : Theme.TEXT_DIM);
            } else {
                drawIcon(ctx, it, cx + CARD_W / 2, cy + 14, 0.5f, 64);
                if (locked) {
                    // Затемнение заблокированной карточки (на ховере чуть слабее), как .item.locked на сайте.
                    ctx.fill(cx + TIER_STRIP, cy + 1, cx + CARD_W - 1, cy + CARD_H - 1, hov ? 0x40000000 : 0x59000000);
                }
                String tierTxt = OclCloud.itemTierLabel(it.id());
                if (!tierTxt.isEmpty()) {
                    String tt = ellipsize(tr, tierTxt, CARD_W - TIER_STRIP - 6);
                    ctx.drawText(tr, tt, cx + TIER_STRIP + (CARD_W - TIER_STRIP - tr.getWidth(tt)) / 2, cy + 3,
                            locked ? 0xFF8A8A94 : tierColor(tier), false);
                }
                center(ctx, tr, it.title(), cx, cy + CARD_H - 14, locked ? 0xFF777780 : (sel ? Theme.TEXT : 0xFFB4B4BE));
                if (hov && locked) {
                    String hint = OclCloud.lockHint(it.id());
                    if (!hint.isEmpty()) hoverHint = hint;
                }
            }
            int selLeft = it == null ? cx : cx + TIER_STRIP;
            if (sel) {
                if (it == null) ctx.fill(cx, cy, cx + 1, cy + CARD_H, Theme.ACCENT);
                ctx.fill(selLeft, cy, cx + CARD_W, cy + 1, Theme.ACCENT);
                ctx.fill(selLeft, cy + CARD_H - 1, cx + CARD_W, cy + CARD_H, Theme.ACCENT);
                ctx.fill(cx + CARD_W - 1, cy, cx + CARD_W, cy + CARD_H, Theme.ACCENT);
            }
            int hy0 = Math.max(cy, gy), hy1 = Math.min(cy + CARD_H, y + h);
            if (hy1 > hy0) {
                hits.add(new Hit(cx, hy0, CARD_W, hy1 - hy0, () -> {
                    String id = it == null ? "" : it.id();
                    if (it != null && !sel && !OclCloud.isUsable(id)) {
                        note = OclCloud.itemPremiumOnly(id)
                                ? "Нужен " + OclCloud.itemTierLabel(id)
                                : OclCloud.lockHint(id);
                        return;
                    }
                    note = "";
                    if (tab == 0) Cosmetics.setCape(sel ? "" : id); else Cosmetics.setShield(sel ? "" : id);
                }));
            }
        }
        if (gh > 0) ctx.disableScissor();
        if (maxScroll > 0) {
            int trackX = x + w - 3, trackY = gy, trackH = gh;
            int thumbH = Math.max(14, (int) (trackH * (double) gh / contentH));
            int thumbY = trackY + (int) ((trackH - thumbH) * scroll.fraction());
            ctx.fill(trackX, trackY, trackX + 2, trackY + trackH, 0x22FFFFFF);
            ctx.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0x66FFFFFF);
        }
        if (!hoverHint.isEmpty()) {
            Render2D.tooltip(ctx, tr, hoverHint, mx, my, screenW);
        }
    }

    @Override
    public boolean scrolled(double amount) {
        scroll.scrollBy(-amount * 28);
        return true;
    }

    private void equippedRow(DrawContext ctx, TextRenderer tr, int x, int y, int w, String label, Cosmetics.Item it, int mx, int my, Runnable remove) {
        Render2D.round(ctx, x, y, w, 16, MenuBackground.panel(Theme.CARD_HI));
        String v = it == null ? "—" : it.title();
        ctx.drawText(tr, label + ": ", x + 5, y + 4, Theme.TEXT_DIM, false);
        ctx.drawText(tr, ellipsize(tr, v, w - 50 - tr.getWidth(label + ": ") + 20), x + 5 + tr.getWidth(label + ": "), y + 4, it == null ? Theme.TEXT_DIM : Theme.TEXT, false);
        if (it != null) {
            boolean hov = mx >= x + w - 14 && mx < x + w && my >= y && my < y + 16;
            ctx.drawText(tr, "×", x + w - 10, y + 4, hov ? 0xFFFF6B6B : Theme.TEXT_DIM, false);
            hits.add(new Hit(x + w - 14, y, 14, 16, remove));
        }
    }

    private static String ellipsize(TextRenderer tr, String s, int maxW) {
        if (s == null || s.isEmpty() || maxW <= 0) return "";
        if (tr.getWidth(s) <= maxW) return s;
        String dots = "…";
        int dw = tr.getWidth(dots);
        if (maxW <= dw) return tr.trimToWidth(dots, maxW);
        return tr.trimToWidth(s, maxW - dw) + dots;
    }

    private static void center(DrawContext ctx, TextRenderer tr, String s, int cardX, int y, int color) {
        String t = ellipsize(tr, s, CARD_W - 6);
        ctx.drawText(tr, t, cardX + (CARD_W - tr.getWidth(t)) / 2, y, color, false);
    }

    /** Рисует иконку по центру cx со сдвигом y; scale уменьшает исходную картинку (80×128 → 40×64, 128×64 → 64×32). */
    private static void drawIcon(DrawContext ctx, Cosmetics.Item it, int cx, int y, float scale, int boxH) {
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
