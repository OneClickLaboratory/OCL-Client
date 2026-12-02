package dev.ocl.client.gui;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.module.render.FakeTrimModule;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * Окно Fake Trim: слева превью твоего персонажа в броне (если брони нет — временно показывается алмазная),
 * справа выбор детали (Все / шлем / нагрудник / поножи / ботинки), узора и материала. Изменения видны сразу.
 */
public class FakeTrimScreen extends Screen {
    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private int sel; // 0 — все, 1..4 — шлем, нагрудник, поножи, ботинки
    private final ItemStack[] backup = new ItemStack[4];
    private final boolean[] temp = new boolean[4];

    public FakeTrimScreen(Screen parent) {
        super(Text.literal("Fake Trim"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        ClientPlayerEntity p = client == null ? null : client.player;
        if (p == null) return;
        ItemStack[] demo = {new ItemStack(Items.DIAMOND_BOOTS), new ItemStack(Items.DIAMOND_LEGGINGS),
                new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.DIAMOND_HELMET)};
        for (int i = 0; i < 4; i++) {
            if (p.getInventory().armor.get(i).isEmpty()) {
                backup[i] = ItemStack.EMPTY;
                temp[i] = true;
                p.getInventory().armor.set(i, demo[i]);
            }
        }
    }

    @Override
    public void removed() {
        ClientPlayerEntity p = client == null ? null : client.player;
        if (p != null) for (int i = 0; i < 4; i++) if (temp[i]) p.getInventory().armor.set(i, ItemStack.EMPTY);
        ConfigManager.save();
    }

    @Override
    public void close() { if (client != null) client.setScreen(parent); }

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
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        FakeTrimModule m = FakeTrimModule.INSTANCE;
        ctx.fill(0, 0, width, height, 0x90000000);
        if (m == null) return;
        hits.clear();
        bx = (width - PW) / 2;
        by = (height - PH) / 2;
        Render2D.round(ctx, bx, by, PW, PH, Theme.BG);
        ctx.drawText(textRenderer, "Fake Trim — отделка на твою броню (видно только тебе)", bx + 12, by + 10, Theme.TEXT, false);

        // выключатель функции
        boolean on = m.isEnabled();
        int tx = bx + PW - 96;
        Render2D.round(ctx, tx, by + 6, 84, 16, on ? Theme.ACCENT : Theme.OFF);
        String ts = on ? "Включено" : "Выключено";
        ctx.drawText(textRenderer, ts, tx + 42 - textRenderer.getWidth(ts) / 2, by + 10, Theme.TEXT, false);
        hits.add(new Hit(tx, by + 6, 84, 16, m::toggle));

        // превью
        int px = bx + 12, py = by + 34, pw = 150, ph = PH - 78;
        Render2D.round(ctx, px, py, pw, ph, 0x40000000);
        if (client != null && client.player != null) {
            InventoryScreen.drawEntity(ctx, px, py, px + pw, py + ph, 62, 0.0625f, mouseX, mouseY, client.player);
        }
        ctx.drawText(textRenderer, "Двигай мышь — персонаж повернётся", px + 4, py + ph - 11, 0xFF6E6E78, false);

        // вкладки деталей
        int rx = bx + 176, rw = PW - 176 - 12;
        String[] tabs = {"Все", "Шлем", "Нагрудник", "Поножи", "Ботинки"};
        int x = rx;
        for (int i = 0; i < tabs.length; i++) {
            int w = textRenderer.getWidth(tabs[i]) + 18;
            boolean s = sel == i, hov = mouseX >= x && mouseX < x + w && mouseY >= py && mouseY < py + 18;
            Render2D.round(ctx, x, py, w, 18, s || hov ? Theme.CARD_HI : Theme.CARD);
            if (s) ctx.fill(x + 2, py + 16, x + w - 2, py + 18, Theme.ACCENT);
            ctx.drawText(textRenderer, tabs[i], x + 9, py + 5, s ? Theme.TEXT : Theme.TEXT_DIM, false);
            int idx = i;
            hits.add(new Hit(x, py, w, 18, () -> sel = idx));
            x += w + 4;
        }

        // узоры
        int gy = py + 30;
        ctx.drawText(textRenderer, "Узор", rx, gy, Theme.TEXT_DIM, false);
        gy += 12;
        int cw = (rw - 5 * 4) / 6, ch = 20;
        for (int n = 0; n <= FakeTrimModule.PATTERNS.length; n++) {
            int cx = rx + (n % 6) * (cw + 4), cy = gy + (n / 6) * (ch + 4);
            String id = n == 0 ? FakeTrimModule.NONE : FakeTrimModule.PATTERNS[n - 1];
            String label = n == 0 ? "Нет" : FakeTrimModule.PATTERN_RU[n - 1];
            boolean s = patternSelected(id);
            boolean hov = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + ch;
            Render2D.round(ctx, cx, cy, cw, ch, s ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD);
            String t = textRenderer.trimToWidth(label, cw - 6);
            ctx.drawText(textRenderer, t, cx + (cw - textRenderer.getWidth(t)) / 2, cy + 6, s ? Theme.TEXT : 0xFFB4B4BE, false);
            hits.add(new Hit(cx, cy, cw, ch, () -> applyPattern(id)));
        }
        int rows = (FakeTrimModule.PATTERNS.length + 1 + 5) / 6;
        gy += rows * (ch + 4) + 6;

        // материалы (руды)
        ctx.drawText(textRenderer, "Материал", rx, gy, Theme.TEXT_DIM, false);
        gy += 12;
        int sw = 30, hovMat = -1;
        for (int i = 0; i < FakeTrimModule.MATERIALS.length; i++) {
            int cx = rx + (i % 11) * (sw + 4), cy = gy;
            String id = FakeTrimModule.MATERIALS[i];
            boolean s = materialSelected(id);
            boolean hov = mouseX >= cx && mouseX < cx + sw && mouseY >= cy && mouseY < cy + sw;
            if (hov) hovMat = i;
            Render2D.round(ctx, cx - 2, cy - 2, sw + 4, sw + 4, s ? Theme.ACCENT : hov ? Theme.CARD_HI : 0x00000000);
            Render2D.round(ctx, cx, cy, sw, sw, 0xFF000000 | FakeTrimModule.MATERIAL_COLOR[i]);
            hits.add(new Hit(cx, cy, sw, sw, () -> applyMaterial(id)));
        }
        gy += sw + 6;
        String matName = hovMat >= 0 ? FakeTrimModule.MATERIAL_RU[hovMat] : sel > 0 ? ruMat(m.getMaterial(sel - 1)) : "";
        ctx.drawText(textRenderer, matName, rx, gy, Theme.TEXT, false);

        // нижние кнопки
        int byB = by + PH - 30;
        button(ctx, rx, byB, 130, 20, "Сбросить отделку", mouseX, mouseY, m::clearAll);
        button(ctx, bx + PW - 12 - 90, byB, 90, 20, "Готово", mouseX, mouseY, this::close);
    }

    private static String ruMat(String id) {
        for (int i = 0; i < FakeTrimModule.MATERIALS.length; i++) if (FakeTrimModule.MATERIALS[i].equals(id)) return FakeTrimModule.MATERIAL_RU[i];
        return id;
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String t, int mx, int my, Runnable run) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.CARD_HI : Theme.CARD);
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + 6, Theme.TEXT, false);
        hits.add(new Hit(x, y, w, h, run));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) for (Hit h : hits) if (h.in(mx, my)) { h.run().run(); return true; }
        return super.mouseClicked(mx, my, button);
    }
}
