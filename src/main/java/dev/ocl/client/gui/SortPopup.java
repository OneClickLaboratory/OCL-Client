package dev.ocl.client.gui;

import dev.ocl.client.module.misc.AutoSortModule;
import dev.ocl.client.util.InvTemplates;
import dev.ocl.client.util.Render2D;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Окно выбора шаблона автосортировки поверх инвентаря/контейнера: плитки с маленькими превью.
 * Клик по плитке — сортировка по этому шаблону. Свои раскладки доступны только для инвентаря игрока.
 */
public final class SortPopup {
    private static final int TW = 80, TH = 58, GAP = 4, CELL = 7, COLS = 4;

    private final HandledScreen<?> screen;
    private boolean open;
    private boolean container;
    private double scroll;
    private int px, py, pw, ph, listY, listH;

    private record Tile(String label, String mode, ItemStack icon, InvTemplates.Tpl tpl, boolean settings) {}

    private SortPopup(HandledScreen<?> screen) { this.screen = screen; }

    public static SortPopup attach(HandledScreen<?> hs) {
        SortPopup p = new SortPopup(hs);
        ScreenEvents.afterRender(hs).register((s, ctx, mx, my, delta) -> p.render(ctx, mx, my));
        ScreenMouseEvents.allowMouseClick(hs).register((s, mx, my, button) -> !p.open || !p.click(mx, my, button));
        ScreenMouseEvents.allowMouseScroll(hs).register((s, mx, my, h, v) -> {
            if (!p.open) return true;
            p.scroll -= v * 20;
            return false;
        });
        ScreenKeyboardEvents.allowKeyPress(hs).register((s, key, scan, mods) -> {
            if (p.open && key == GLFW.GLFW_KEY_ESCAPE) { p.open = false; return false; }
            return true;
        });
        return p;
    }

    public void show(boolean forContainer) {
        container = forContainer;
        scroll = 0;
        open = true;
    }

    private List<Tile> tiles() {
        List<Tile> t = new ArrayList<>();
        t.add(new Tile("По категориям", "По категориям", new ItemStack(Items.CHEST), null, false));
        t.add(new Tile("PvP", "PvP", new ItemStack(Items.DIAMOND_SWORD), null, false));
        t.add(new Tile("Выживание", "Выживание", new ItemStack(Items.IRON_PICKAXE), null, false));
        t.add(new Tile("По алфавиту", "По алфавиту", new ItemStack(Items.NAME_TAG), null, false));
        t.add(new Tile("По количеству", "По количеству", new ItemStack(Items.HOPPER), null, false));
        if (!container) {
            for (InvTemplates.Tpl tpl : InvTemplates.SORT.all()) {
                t.add(new Tile(tpl.name, AutoSortModule.USER_PREFIX + tpl.name, ItemStack.EMPTY, tpl, false));
            }
        }
        t.add(new Tile("Настроить", null, new ItemStack(Items.COMPARATOR), null, true));
        return t;
    }

    private void layout(int tileCount) {
        int sw = screen.width, sh = screen.height;
        int rows = (tileCount + COLS - 1) / COLS;
        pw = COLS * (TW + GAP) + GAP;
        int maxRows = Math.max(1, (sh - 80) / (TH + GAP));
        int shownRows = Math.min(rows, maxRows);
        listH = shownRows * (TH + GAP) + GAP;
        ph = 22 + listH;
        px = (sw - pw) / 2;
        py = (sh - ph) / 2;
        listY = py + 22;
    }

    private int tx(int i) { return px + GAP + (i % COLS) * (TW + GAP); }
    private int ty(int i) { return listY + GAP + (i / COLS) * (TH + GAP) - (int) scroll; }

    private int tileAt(double mx, double my, int count) {
        if (my < listY || my >= listY + listH) return -1;
        for (int i = 0; i < count; i++) {
            int x = tx(i), y = ty(i);
            if (mx >= x && mx < x + TW && my >= y && my < y + TH) return i;
        }
        return -1;
    }

    private void render(DrawContext ctx, int mx, int my) {
        if (!open) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        List<Tile> tiles = tiles();
        layout(tiles.size());
        int rows = (tiles.size() + COLS - 1) / COLS;
        double max = Math.max(0, rows * (TH + GAP) + GAP - listH);
        scroll = Math.max(0, Math.min(max, scroll));

        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, 0f, 500f);
        ctx.fill(0, 0, screen.width, screen.height, 0x90000000);
        Render2D.round(ctx, px - 1, py - 1, pw + 2, ph + 2, Theme.ACCENT);
        Render2D.round(ctx, px, py, pw, ph, Theme.bg());
        String title = container ? "Сортировка контейнера — выбери шаблон" : "Сортировка инвентаря — выбери шаблон";
        ctx.drawText(mc.textRenderer, title, px + 6, py + 7, Theme.TEXT, true);

        AutoSortModule m = AutoSortModule.INSTANCE;
        String current = m == null ? "" : m.template.get();
        int hover = tileAt(mx, my, tiles.size());
        ctx.enableScissor(px, listY, px + pw, listY + listH);
        for (int i = 0; i < tiles.size(); i++) {
            int x = tx(i), y = ty(i);
            if (y + TH < listY || y > listY + listH) continue;
            Tile t = tiles.get(i);
            boolean sel = t.mode != null && t.mode.equals(current);
            Render2D.round(ctx, x, y, TW, TH, i == hover ? Theme.CARD_HI : Theme.CARD);
            if (sel) {
                ctx.fill(x, y + TH - 2, x + TW, y + TH, Theme.ACCENT);
            }
            if (t.tpl != null) {
                InvPreview.draw(ctx, mc.textRenderer, t.tpl, x + (TW - InvPreview.width(CELL)) / 2, y + 7, CELL, false, -1);
            } else {
                ctx.drawItem(t.icon, x + (TW - 16) / 2, y + 12);
            }
            String name = mc.textRenderer.trimToWidth(t.label, TW - 6);
            ctx.drawText(mc.textRenderer, name, x + (TW - mc.textRenderer.getWidth(name)) / 2, y + TH - 15,
                    sel ? Theme.ACCENT : Theme.TEXT, false);
        }
        ctx.disableScissor();
        if (hover >= 0 && tiles.get(hover).settings) {
            ctx.drawTooltip(mc.textRenderer, Text.literal("Создать и изменить свои шаблоны"), mx, my);
        }
        ctx.getMatrices().pop();
    }

    /** true — клик обработан окном (в инвентарь он не попадает). */
    private boolean click(double mx, double my, int button) {
        List<Tile> tiles = tiles();
        layout(tiles.size());
        boolean inside = mx >= px && mx < px + pw && my >= py && my < py + ph;
        if (!inside) { open = false; return true; }
        if (button != 0) return true;
        int i = tileAt(mx, my, tiles.size());
        if (i < 0) return true;
        Tile t = tiles.get(i);
        open = false;
        AutoSortModule m = AutoSortModule.INSTANCE;
        if (m == null) return true;
        if (t.settings) {
            m.openTemplates();
            return true;
        }
        m.template.set(t.mode);
        if (container) m.sortContainer(t.mode); else m.sortInventory(t.mode);
        return true;
    }
}
