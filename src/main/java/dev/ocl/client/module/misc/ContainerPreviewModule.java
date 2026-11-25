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
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.registry.Registries;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Превью содержимого шалкера и карты: при наведении в инвентаре (вместо обычной подсказки)
 * и на полу/в мире — когда целишься в выброшенный шалкер, рамку с предметом или поставленный шалкер,
 * чьё содержимое ты уже открывал (берётся из базы сундуков).
 */
public class ContainerPreviewModule extends Module {
    public static ContainerPreviewModule INSTANCE;

    private static final int[] MULT = {180, 220, 255, 135};

    private final BoolSetting shulker = add(new BoolSetting("Шалкеры", true));
    private final BoolSetting maps = add(new BoolSetting("Карты", true));
    private final BoolSetting onlyPreview = add(new BoolSetting("Только превью (без обычной подсказки)", true));
    private final BoolSetting floor = add(new BoolSetting("Показывать на полу и в мире", true));
    private final BoolSetting placed = add(new BoolSetting("Поставленные шалкеры (из памяти)", true));
    private final NumberSetting mapScale = add(new NumberSetting("Размер карты", 0.8, 0.3, 1.5, 0.1));

    // что сейчас под прицелом
    private ItemStack floorStack = ItemStack.EMPTY;
    private List<ItemStack> floorItems;

    public ContainerPreviewModule() {
        super("Превью контейнеров", "Содержимое шалкеров и карты при наведении, в том числе на полу", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
    }

    // ---------- инвентарь ----------
    private static boolean isShulker(ItemStack s) {
        return Block.getBlockFromItem(s.getItem()) instanceof ShulkerBoxBlock;
    }

    private boolean canPreview(ItemStack s) {
        if (s.isEmpty()) return false;
        if (shulker.get() && isShulker(s)) return s.get(DataComponentTypes.CONTAINER) != null;
        return maps.get() && s.isOf(Items.FILLED_MAP);
    }

    /** true — обычную подсказку нужно скрыть, рисуем только превью. */
    public static boolean takesOver(ItemStack stack) {
        ContainerPreviewModule m = INSTANCE;
        return m != null && m.isEnabled() && m.onlyPreview.get() && m.canPreview(stack);
    }

    public static void draw(DrawContext ctx, ItemStack stack, int mx, int my) {
        ContainerPreviewModule m = INSTANCE;
        if (m == null || !m.isEnabled() || stack.isEmpty()) return;
        try {
            if (m.canPreview(stack)) m.drawStack(ctx, stack, mx + 12, my + 12, true);
        } catch (Throwable ignored) {}
    }

    private void drawStack(DrawContext ctx, ItemStack stack, int x, int y, boolean clamp) {
        if (isShulker(stack)) {
            ContainerComponent comp = stack.get(DataComponentTypes.CONTAINER);
            if (comp == null) return;
            DyeColor dc = ShulkerBoxBlock.getColor(stack.getItem());
            drawGrid(ctx, stack.getName().getString(), dc == null ? 0x8A5CC8 : dc.getFireworkColor(),
                    comp.stream().toList(), x, y, clamp);
        } else if (stack.isOf(Items.FILLED_MAP)) {
            drawMap(ctx, stack, x, y, clamp);
        }
    }

    private void drawGrid(DrawContext ctx, String title, int rgb, List<ItemStack> items, int x, int y, boolean clamp) {
        int w = 9 * 18 + 8, h = 3 * 18 + 8 + 12;
        if (clamp) {
            int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
            if (x + w > sw - 2) x = Math.max(2, x - w - 24);
            if (y + h > sh - 2) y = Math.max(2, sh - h - 2);
        }
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, 0f, 400f);
        int accent = 0xFF000000 | rgb;
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, accent);
        ctx.fill(x, y, x + w, y + h, 0xF0101014);
        ctx.fill(x, y, x + w, y + 12, 0xFF000000 | ((rgb >> 1) & 0x7F7F7F));
        ctx.drawText(mc.textRenderer, title, x + 4, y + 2, Theme.TEXT, false);
        for (int i = 0; i < 27; i++) {
            int sx = x + 4 + (i % 9) * 18, sy = y + 12 + 4 + (i / 9) * 18;
            ctx.fill(sx, sy, sx + 17, sy + 17, 0xFF26262E);
            if (i < items.size() && !items.get(i).isEmpty()) {
                ctx.drawItem(items.get(i), sx + 1, sy + 1);
                ctx.drawStackOverlay(mc.textRenderer, items.get(i), sx + 1, sy + 1);
            }
        }
        ctx.getMatrices().pop();
    }

    private void drawMap(DrawContext ctx, ItemStack stack, int x, int y, boolean clamp) {
        MinecraftClient c = MinecraftClient.getInstance();
        MapState st = c.world == null ? null : FilledMapItem.getMapState(stack, c.world);
        float s = (float) mapScale.get();
        int size = (int) (128 * s);
        if (clamp) {
            int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
            if (x + size + 6 > sw) x = Math.max(4, x - size - 28);
            if (y + size + 6 > sh) y = Math.max(4, sh - size - 6);
        }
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

    // ---------- пол / мир ----------
    @Override
    public void onDisable() { floorStack = ItemStack.EMPTY; floorItems = null; }

    @Override
    public void onTick() {
        floorStack = ItemStack.EMPTY;
        floorItems = null;
        if (!floor.get() || mc.world == null || mc.player == null || mc.currentScreen != null) return;
        try {
            HitResult ch = mc.crosshairTarget;
            double blockDist = Double.MAX_VALUE;
            if (ch instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK) {
                blockDist = mc.player.getEyePos().distanceTo(bh.getPos());
            }
            // 1) рамка с предметом
            if (ch instanceof EntityHitResult eh && eh.getEntity() instanceof ItemFrameEntity fr) {
                ItemStack s = fr.getHeldItemStack();
                if (canPreview(s)) { floorStack = s; return; }
            }
            // 2) выброшенный предмет (у него нет хитбокса для прицела — считаем луч сами)
            Vec3d eye = mc.player.getEyePos();
            Vec3d end = eye.add(mc.player.getRotationVec(1f).multiply(6.0));
            double best = Math.min(blockDist, 6.0);
            ItemStack found = ItemStack.EMPTY;
            Box area = new Box(eye, end).expand(1.0);
            for (ItemEntity ie : mc.world.getEntitiesByClass(ItemEntity.class, area, e -> true)) {
                ItemStack s = ie.getStack();
                if (!canPreview(s)) continue;
                var hit = ie.getBoundingBox().expand(0.2).raycast(eye, end);
                if (hit.isPresent()) {
                    double d = eye.distanceTo(hit.get());
                    if (d < best) { best = d; found = s; }
                }
            }
            if (!found.isEmpty()) { floorStack = found; return; }
            // 3) поставленный шалкер — содержимое из памяти сундуков
            if (placed.get() && shulker.get() && ch instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK
                    && mc.world.getBlockState(bh.getBlockPos()).getBlock() instanceof ShulkerBoxBlock) {
                var pos = bh.getBlockPos();
                for (ChestDb.Rec r : ChestDb.current()) {
                    if (r.x == pos.getX() && r.y == pos.getY() && r.z == pos.getZ()) {
                        List<ItemStack> list = new ArrayList<>();
                        for (Map.Entry<String, Integer> en : r.items.entrySet()) {
                            Identifier id = Identifier.tryParse(en.getKey());
                            if (id == null) continue;
                            Item it = Registries.ITEM.get(id);
                            list.add(new ItemStack(it, Math.max(1, Math.min(en.getValue(), it.getMaxCount()))));
                        }
                        floorItems = list;
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void renderHud(DrawContext ctx) {
        if (!floor.get() || mc.currentScreen != null) return;
        try {
            int cx = ctx.getScaledWindowWidth() / 2, cy = ctx.getScaledWindowHeight() / 2;
            if (!floorStack.isEmpty()) {
                drawStack(ctx, floorStack, cx + 16, cy - 30, false);
            } else if (floorItems != null) {
                drawGrid(ctx, "Шалкер (из памяти)", 0x8A5CC8, floorItems, cx + 16, cy - 30, false);
            }
        } catch (Throwable ignored) {}
    }
}
