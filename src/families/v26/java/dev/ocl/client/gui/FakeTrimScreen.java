package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.module.render.FakeTrimModule;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Окно Fake Trim: слева превью твоего персонажа в броне (если брони нет — временно показывается алмазная),
 * справа выбор детали (Все / шлем / нагрудник / поножи / ботинки), узора и материала. Изменения видны сразу.
 */
public class FakeTrimScreen extends OclScreen {
    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private int sel; // 0 — все, 1..4 — шлем, нагрудник, поножи, ботинки
    private final ItemStack[] backup = new ItemStack[4];
    private final boolean[] temp = new boolean[4];
    private static final int CELL = 23, GAP = 2, PER_ROW = 11;
    private final ItemStack[] armorIcons = {new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
            new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS)};

    public FakeTrimScreen(Screen parent) {
        super(Component.literal("Fake Trim"));
        this.parent = parent;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        LocalPlayer p = minecraft == null ? null : minecraft.player;
        if (p == null) return;
        ItemStack[] demo = {new ItemStack(Items.DIAMOND_BOOTS), new ItemStack(Items.DIAMOND_LEGGINGS),
                new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.DIAMOND_HELMET)};
        for (int i = 0; i < 4; i++) {
            if (Compat.armorGet(p, i).isEmpty()) {
                backup[i] = ItemStack.EMPTY;
                temp[i] = true;
                Compat.armorSet(p, i, demo[i]);
            }
        }
    }

    @Override
    public void removed() {
        LocalPlayer p = minecraft == null ? null : minecraft.player;
        if (p != null) for (int i = 0; i < 4; i++) if (temp[i]) Compat.armorSet(p, i, ItemStack.EMPTY);
        ConfigManager.save();
    }

    @Override
    public void onClose() { if (minecraft != null) Mc26.setScreen(parent); }

    private int bx, by;
    private static final int PW = 470, PH = 292;

    private void applyPattern(String id) {
        FakeTrimModule m = FakeTrimModule.INSTANCE;
        if (sel == 0) for (int i = 0; i < 4; i++) m.set(i, id, null);
        else m.set(sel - 1, id, null);
    }

    private void applyMaterial(String id) {
        FakeTrimModule m = FakeTrimModule.INSTANCE;
        if (sel == 0) for (int i = 0; i < 4; i++) m.set(i, null, id);
        else m.set(sel - 1, null, id);
    }

    private boolean patternSelected(String id) {
        FakeTrimModule m = FakeTrimModule.INSTANCE;
        if (sel > 0) return m.getPattern(sel - 1).equals(id);
        for (int i = 0; i < 4; i++) if (!m.getPattern(i).equals(id)) return false;
        return true;
    }

    private boolean materialSelected(String id) {
        FakeTrimModule m = FakeTrimModule.INSTANCE;
        if (sel > 0) return m.getMaterial(sel - 1).equals(id);
        for (int i = 0; i < 4; i++) if (!m.getMaterial(i).equals(id)) return false;
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        FakeTrimModule m = FakeTrimModule.INSTANCE;
        ctx.fill(0, 0, width, height, 0x90000000);
        if (m == null) return;
        hits.clear();
        bx = (width - PW) / 2;
        by = (height - PH) / 2;
        Render2D.round(ctx, bx, by, PW, PH, Theme.BG);
        ctx.text(font, "Fake Trim — отделка на твою броню (видно только тебе)", bx + 12, by + 10, Theme.TEXT, false);

        // выключатель функции
        boolean on = m.isEnabled();
        int tx = bx + PW - 96;
        Render2D.round(ctx, tx, by + 6, 84, 16, on ? Theme.ACCENT : Theme.OFF);
        String ts = on ? "Включено" : "Выключено";
        ctx.text(font, ts, tx + 42 - font.width(ts) / 2, by + 10, Theme.TEXT, false);
        hits.add(new Hit(tx, by + 6, 84, 16, m::toggle));

        // превью
        int px = bx + 12, py = by + 34, pw = 150, ph = PH - 78;
        Render2D.round(ctx, px, py, pw, ph, 0x40000000);
        if (minecraft != null && minecraft.player != null) {
            InventoryScreen.extractEntityInInventoryFollowsMouse(ctx, px, py, px + pw, py + ph, 62, 0.0625f, mouseX, mouseY, minecraft.player);
        }
        ctx.text(font, "Двигай мышь — персонаж повернётся", px + 4, py + ph - 11, 0xFF6E6E78, false);

        // вкладки деталей: «Все» и иконки брони
        int rx = bx + 176, rw = PW - 176 - 12;
        String tip = null;
        int x = rx;
        {
            int w = 40;
            boolean s = sel == 0, hov = in(mouseX, mouseY, x, py, w, 22);
            Render2D.round(ctx, x, py, w, 22, s || hov ? Theme.CARD_HI : Theme.CARD);
            if (s) ctx.fill(x + 2, py + 20, x + w - 2, py + 22, Theme.ACCENT);
            ctx.text(font, "Все", x + (w - font.width("Все")) / 2, py + 7, s ? Theme.TEXT : Theme.TEXT_DIM, false);
            hits.add(new Hit(x, py, w, 22, () -> sel = 0));
            if (hov) tip = "Все детали сразу";
            x += w + 4;
        }
        for (int i = 1; i <= 4; i++) {
            int w = 30;
            boolean s = sel == i, hov = in(mouseX, mouseY, x, py, w, 22);
            Render2D.round(ctx, x, py, w, 22, s || hov ? Theme.CARD_HI : Theme.CARD);
            if (s) ctx.fill(x + 2, py + 20, x + w - 2, py + 22, Theme.ACCENT);
            ctx.item(armorIcons[i - 1], x + 7, py + 3);
            int idx = i;
            hits.add(new Hit(x, py, w, 22, () -> sel = idx));
            if (hov) tip = FakeTrimModule.SLOTS_RU[i - 1];
            x += w + 4;
        }

        // узоры: иконки шаблонов
        int gy = py + 32;
        ctx.text(font, "Узор", rx, gy, Theme.TEXT_DIM, false);
        String curP = currentPatternName(m);
        ctx.text(font, curP, rx + rw - font.width(curP), gy, Theme.TEXT, false);
        gy += 12;
        for (int n = 0; n <= FakeTrimModule.PATTERNS.length; n++) {
            int cx = rx + (n % PER_ROW) * (CELL + GAP), cy = gy + (n / PER_ROW) * (CELL + GAP);
            String id = n == 0 ? FakeTrimModule.NONE : FakeTrimModule.PATTERNS[n - 1];
            boolean s = patternSelected(id);
            boolean hov = in(mouseX, mouseY, cx, cy, CELL, CELL);
            cell(ctx, cx, cy, s, hov);
            ctx.item(FakeTrimModule.patternIcon(id), cx + 3, cy + 3);
            hits.add(new Hit(cx, cy, CELL, CELL, () -> applyPattern(id)));
            if (hov) tip = n == 0 ? "Без отделки" : FakeTrimModule.PATTERN_RU[n - 1];
        }
        int rows = (FakeTrimModule.PATTERNS.length + 1 + PER_ROW - 1) / PER_ROW;
        gy += rows * (CELL + GAP) + 6;

        // материалы: иконки предметов
        ctx.text(font, "Материал", rx, gy, Theme.TEXT_DIM, false);
        String curM = currentMaterialName(m);
        ctx.text(font, curM, rx + rw - font.width(curM), gy, Theme.TEXT, false);
        gy += 12;
        for (int i = 0; i < FakeTrimModule.MATERIALS.length; i++) {
            int cx = rx + (i % PER_ROW) * (CELL + GAP), cy = gy;
            String id = FakeTrimModule.MATERIALS[i];
            boolean s = materialSelected(id);
            boolean hov = in(mouseX, mouseY, cx, cy, CELL, CELL);
            cell(ctx, cx, cy, s, hov);
            ctx.item(FakeTrimModule.materialIcon(i), cx + 3, cy + 3);
            hits.add(new Hit(cx, cy, CELL, CELL, () -> applyMaterial(id)));
            if (hov) tip = FakeTrimModule.MATERIAL_RU[i];
        }
        gy += CELL + 8;
        ctx.text(font, "Наведи на иконку — увидишь название. Узор без материала не виден.", rx, gy, 0xFF6E6E78, false);

        // нижние кнопки
        int byB = by + PH - 30;
        button(ctx, rx, byB, 130, 20, "Сбросить отделку", mouseX, mouseY, m::clearAll);
        button(ctx, bx + PW - 12 - 90, byB, 90, 20, "Готово", mouseX, mouseY, this::onClose);
        if (tip != null) Render2D.tooltip(ctx, font, tip, mouseX, mouseY, width);
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void cell(GuiGraphicsExtractor ctx, int x, int y, boolean selected, boolean hover) {
        if (selected) Render2D.round(ctx, x - 1, y - 1, CELL + 2, CELL + 2, Theme.ACCENT);
        Render2D.round(ctx, x, y, CELL, CELL, hover || selected ? Theme.CARD_HI : Theme.CARD);
    }

    private String currentPatternName(FakeTrimModule m) {
        String first = null;
        for (int i = 0; i < 4; i++) {
            if (sel > 0 && i != sel - 1) continue;
            String p = m.getPattern(i);
            if (first == null) first = p;
            else if (!first.equals(p)) return "разные";
        }
        return first == null || first.equals(FakeTrimModule.NONE) ? "нет" : ruPattern(first);
    }

    private String currentMaterialName(FakeTrimModule m) {
        String first = null;
        for (int i = 0; i < 4; i++) {
            if (sel > 0 && i != sel - 1) continue;
            String p = m.getMaterial(i);
            if (first == null) first = p;
            else if (!first.equals(p)) return "разные";
        }
        return first == null ? "" : ruMat(first);
    }

    private static String ruPattern(String id) {
        for (int i = 0; i < FakeTrimModule.PATTERNS.length; i++) if (FakeTrimModule.PATTERNS[i].equals(id)) return FakeTrimModule.PATTERN_RU[i];
        return id;
    }

    private static String ruMat(String id) {
        for (int i = 0; i < FakeTrimModule.MATERIALS.length; i++) if (FakeTrimModule.MATERIALS[i].equals(id)) return FakeTrimModule.MATERIAL_RU[i];
        return id;
    }

    private void button(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String t, int mx, int my, Runnable run) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.CARD_HI : Theme.CARD);
        ctx.text(font, t, x + (w - font.width(t)) / 2, y + 6, Theme.TEXT, false);
        hits.add(new Hit(x, y, w, h, run));
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (button == 0) for (Hit h : hits) if (h.in(mx, my)) { h.run().run(); return true; }
        return super.mouseClicked(oclClick, oclDbl);
    }
}
