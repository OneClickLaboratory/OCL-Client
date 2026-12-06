package dev.ocl.client.util;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Средний цвет каждого блока (по его текстуре). Индексация идёт порциями по кадрам, чтобы не вешать игру.
 * Если текстуру найти не удалось — берётся цвет блока на карте.
 */
public final class BlockColors {
    public static final class Entry {
        public final Block block;
        public final Item item;
        public final int rgb;
        public final float r, g, b;

        Entry(Block block, Item item, int rgb) {
            this.block = block;
            this.item = item;
            this.rgb = rgb;
            this.r = ((rgb >> 16) & 255) / 255f;
            this.g = ((rgb >> 8) & 255) / 255f;
            this.b = (rgb & 255) / 255f;
        }
    }

    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static List<Block> queue;
    private static int next;
    private static int total;

    private BlockColors() {}

    public static List<Entry> entries() { return ENTRIES; }
    public static boolean ready() { return queue != null && next >= queue.size(); }
    public static float progress() { return queue == null || total == 0 ? 0f : Math.min(1f, next / (float) total); }

    /** Сбросить индекс (например, после смены ресурспака). */
    public static void reset() {
        ENTRIES.clear();
        queue = null;
        next = 0;
        total = 0;
    }

    /** Обработать очередную порцию блоков. Вызывать каждый кадр, пока !ready(). */
    public static void step(int budgetMs) {
        if (queue == null) {
            queue = new ArrayList<>();
            for (Block b : BuiltInRegistries.BLOCK) {
                Item it = b.asItem();
                if (it == Items.AIR) continue;
                BlockState st = b.defaultBlockState();
                try {
                    if (!st.getFluidState().isEmpty()) continue;
                    if (!Block.isShapeFullBlock(st.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))) continue;
                } catch (Throwable t) {
                    continue;
                }
                queue.add(b);
            }
            total = queue.size();
            next = 0;
        }
        long end = System.currentTimeMillis() + budgetMs;
        while (next < queue.size() && System.currentTimeMillis() < end) {
            Block b = queue.get(next++);
            int rgb;
            try {
                rgb = average(b);
            } catch (Throwable t) {
                rgb = -1;
            }
            if (rgb == -1) {
                try { rgb = b.defaultMapColor().col; } catch (Throwable t) { continue; }
            }
            ENTRIES.add(new Entry(b, b.asItem(), rgb & 0xFFFFFF));
        }
    }

    private static int average(Block b) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(b);
        String[] tries = {id.getPath(), id.getPath() + "_top", id.getPath() + "_side", id.getPath() + "_front"};
        for (String p : tries) {
            int c = readAverage(Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/block/" + p + ".png"));
            if (c != -1) return c;
        }
        return -1;
    }

    private static int readAverage(Identifier tex) {
        Optional<net.minecraft.server.packs.resources.Resource> res = Minecraft.getInstance().getResourceManager().getResource(tex);
        if (res.isEmpty()) return -1;
        try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            long r = 0, g = 0, bl = 0, n = 0;
            int w = img.getWidth(), h = img.getHeight();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = img.getPixel(x, y);
                    if (((argb >>> 24) & 255) < 128) continue;
                    r += (argb >> 16) & 255;
                    g += (argb >> 8) & 255;
                    bl += argb & 255;
                    n++;
                }
            }
            if (n == 0) return -1;
            return ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (bl / n);
        } catch (Throwable t) {
            return -1;
        }
    }

    // ---- цвет: HSV ↔ RGB и близость ----

    public static int hsv(float h, float s, float v) {
        float c = v * s;
        float hh = (h % 1f) * 6f;
        float x = c * (1 - Math.abs(hh % 2 - 1));
        float r = 0, g = 0, b = 0;
        if (hh < 1) { r = c; g = x; }
        else if (hh < 2) { r = x; g = c; }
        else if (hh < 3) { g = c; b = x; }
        else if (hh < 4) { g = x; b = c; }
        else if (hh < 5) { r = x; b = c; }
        else { r = c; b = x; }
        float m = v - c;
        int ri = Math.round((r + m) * 255), gi = Math.round((g + m) * 255), bi = Math.round((b + m) * 255);
        return (ri << 16) | (gi << 8) | bi;
    }

    /** Расстояние между цветами с поправкой на восприятие (redmean). Меньше — ближе. */
    public static double distance(int rgb, Entry e) {
        double r1 = (rgb >> 16) & 255, g1 = (rgb >> 8) & 255, b1 = rgb & 255;
        double r2 = e.r * 255, g2 = e.g * 255, b2 = e.b * 255;
        double rm = (r1 + r2) / 2.0;
        double dr = r1 - r2, dg = g1 - g2, db = b1 - b2;
        return (2 + rm / 256.0) * dr * dr + 4 * dg * dg + (2 + (255 - rm) / 256.0) * db * db;
    }
}
