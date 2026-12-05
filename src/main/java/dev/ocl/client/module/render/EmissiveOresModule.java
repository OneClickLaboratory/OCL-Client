package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Руды светятся в темноте. Не зависит от мешера чанков (работает и с Sodium): модуль раз в полсекунды находит открытые
 * руды вокруг игрока и дорисовывает поверх них тот же блок с полной яркостью (чуть крупнее, чтобы не мерцал).
 * Светится весь блок руды, а не только вкрапления.
 */
public class EmissiveOresModule extends Module {
    public static EmissiveOresModule INSTANCE;

    private final NumberSetting radius = add(new NumberSetting("Радиус (блоков)", 20, 8, 40, 2));
    private final NumberSetting level = add(new NumberSetting("Уровень света руды", 15, 1, 15, 1));
    private final BoolSetting debris = add(new BoolSetting("Древние обломки и позолоченный чёрный камень", true));
    private final BoolSetting raw = add(new BoolSetting("Блоки сырой руды", false));

    private static final Map<Block, Boolean> CACHE = new IdentityHashMap<>();
    private volatile List<BlockPos> ores = new ArrayList<>();
    private int tick;

    public EmissiveOresModule() {
        super("Светящиеся руды", "Руды светятся в темноте, их легко найти (вокруг тебя, в радиусе до 40 блоков)", Category.RENDER);
        INSTANCE = this;
    }

    @Override public void onEnable() { CACHE.clear(); ores = new ArrayList<>(); tick = 0; }
    @Override public void onDisable() { ores = new ArrayList<>(); }

    private boolean isOre(Block b) {
        Boolean c = CACHE.get(b);
        if (c == null) {
            String p = Registries.BLOCK.getId(b).getPath();
            c = p.endsWith("_ore") || (debris.get() && (p.equals("ancient_debris") || p.equals("gilded_blackstone")))
                    || (raw.get() && p.startsWith("raw_") && p.endsWith("_block"));
            CACHE.put(b, c);
        }
        return c;
    }

    @Override
    public void onTick() {
        if (mc.world == null || mc.player == null) { ores = new ArrayList<>(); return; }
        if (tick++ % 10 != 0) return;
        World w = mc.world;
        int r = radius.getInt();
        BlockPos c = mc.player.getBlockPos();
        List<BlockPos> found = new ArrayList<>();
        BlockPos.Mutable p = new BlockPos.Mutable();
        BlockPos.Mutable n = new BlockPos.Mutable();
        int minY = Math.max(w.getBottomY(), c.getY() - r), maxY = Math.min((w.getBottomY() + w.getHeight() - 1), c.getY() + r);
        outer:
        for (int x = c.getX() - r; x <= c.getX() + r; x++) {
            for (int z = c.getZ() - r; z <= c.getZ() + r; z++) {
                for (int y = minY; y <= maxY; y++) {
                    p.set(x, y, z);
                    BlockState s = w.getBlockState(p);
                    if (s.isAir() || !isOre(s.getBlock())) continue;
                    boolean open = false;
                    for (Direction d : Direction.values()) {
                        n.set(x + d.getOffsetX(), y + d.getOffsetY(), z + d.getOffsetZ());
                        if (!w.getBlockState(n).isOpaque()) { open = true; break; }
                    }
                    if (!open) continue;
                    found.add(p.toImmutable());
                    if (found.size() >= 700) break outer;
                }
            }
        }
        ores = found;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        List<BlockPos> list = ores;
        if (list.isEmpty() || mc.world == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3d cp = Compat.cameraPos(WorldCompat.camera(c));
        int lv = level.getInt();
        int light = (lv << 4) | (lv << 20);
        for (BlockPos p : list) {
            BlockState s = mc.world.getBlockState(p);
            if (!isOre(s.getBlock())) continue;
            try {
                if (!WorldCompat.visible(c, new Box(p))) continue;
            } catch (Throwable ignored) {}
            m.push();
            m.translate(p.getX() - cp.x, p.getY() - cp.y, p.getZ() - cp.z);
            m.translate(0.5, 0.5, 0.5);
            m.scale(1.004f, 1.004f, 1.004f);
            m.translate(-0.5, -0.5, -0.5);
            mc.getBlockRenderManager().renderBlockAsEntity(s, m, vcp, light, OverlayTexture.DEFAULT_UV);
            m.pop();
        }
    }
}
