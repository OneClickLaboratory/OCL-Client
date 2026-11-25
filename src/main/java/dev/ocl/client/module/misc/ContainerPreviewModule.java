package dev.ocl.client.module.misc;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;

import java.util.List;

/** Превью содержимого шалкера и карты при наведении в инвентаре (рисуется из миксина HandledScreen). */
public class ContainerPreviewModule extends Module {
    public static ContainerPreviewModule INSTANCE;

    private static final int[] MULT = {180, 220, 255, 135};

    private final BoolSetting shulker = add(new BoolSetting("Шалкеры", true));
    private final BoolSetting maps = add(new BoolSetting("Карты", true));
    private final NumberSetting mapScale = add(new NumberSetting("Размер карты", 0.8, 0.3, 1.5, 0.1));

    public ContainerPreviewModule() {
        super("Превью контейнеров", "Содержимое шалкеров и карты при наведении", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
    }

    public static void draw(DrawContext ctx, ItemStack stack, int mx, int my) {
        ContainerPreviewModule m = INSTANCE;
        if (m == null || !m.isEnabled() || stack.isEmpty()) return;
        try {
            if (m.shulker.get() && Block.getBlockFromItem(stack.getItem()) instanceof ShulkerBoxBlock) m.drawShulker(ctx, stack, mx, my);
            else if (m.maps.get() && stack.isOf(Items.FILLED_MAP)) m.drawMap(ctx, stack, mx, my);
        } catch (Throwable ignored) {}
    }

    private void drawShulker(DrawContext ctx, ItemStack stack, int mx, int my) {
        ContainerComponent comp = stack.get(DataComponentTypes.CONTAINER);
        if (comp == null) return;
        List<ItemStack> items = comp.stream().toList();
        int w = 9 * 18 + 8, h = 3 * 18 + 8;
        int sw = ctx.getScaledWindowWidth();
        int x = mx + 12 + 160 > sw ? mx - w - 12 : mx + 12;
        int y = Math.max(4, my - h - 8);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, 0f, 400f);
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.ACCENT);
        ctx.fill(x, y, x + w, y + h, 0xF0101014);
        for (int i = 0; i < 27; i++) {
            int sx = x + 4 + (i % 9) * 18, sy = y + 4 + (i / 9) * 18;
            ctx.fill(sx, sy, sx + 17, sy + 17, 0xFF26262E);
            if (i < items.size() && !items.get(i).isEmpty()) {
                ctx.drawItem(items.get(i), sx + 1, sy + 1);
                ctx.drawStackOverlay(mc.textRenderer, items.get(i), sx + 1, sy + 1);
            }
        }
        ctx.getMatrices().pop();
    }

    private void drawMap(DrawContext ctx, ItemStack stack, int mx, int my) {
        MinecraftClient c = MinecraftClient.getInstance();
        MapState st = c.world == null ? null : FilledMapItem.getMapState(stack, c.world);
        float s = (float) mapScale.get();
        int size = (int) (128 * s);
        int sw = ctx.getScaledWindowWidth();
        int x = mx + 12 + size + 8 > sw ? mx - size - 16 : mx + 12;
        int y = Math.max(4, my - size - 12);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, 0f, 400f);
        ctx.fill(x - 3, y - 3, x + size + 3, y + size + 3, Theme.ACCENT);
        ctx.fill(x - 2, y - 2, x + size + 2, y + size + 2, 0xFF101014);
        if (st == null) {
            ctx.drawText(c.textRenderer, "Карта не загружена", x + 4, y + size / 2 - 4, Theme.TEXT_DIM, false);
            ctx.getMatrices().pop();
            return;
        }
        ctx.getMatrices().translate(x, y, 0f);
        ctx.getMatrices().scale(s, s, 1f);
        byte[] col = st.colors;
        for (int row = 0; row < 128; row++) {
            int run = 0, start = 0, cur = -1;
            for (int cx = 0; cx <= 128; cx++) {
                int argb = 0;
                if (cx < 128) argb = argb(col[cx + row * 128]);
                if (cx < 128 && argb == cur) { run++; continue; }
                if (run > 0 && cur != 0) ctx.fill(start, row, start + run, row + 1, cur);
                cur = argb;
                start = cx;
                run = 1;
            }
        }
        ctx.getMatrices().pop();
    }

    private static int argb(byte b) {
        int v = b & 0xFF;
        MapColor mc = MapColor.get(v >> 2);
        if (mc == null || mc == MapColor.CLEAR) return 0;
        int mult = MULT[v & 3];
        int r = ((mc.color >> 16) & 255) * mult / 255;
        int g = ((mc.color >> 8) & 255) * mult / 255;
        int bl = (mc.color & 255) * mult / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
