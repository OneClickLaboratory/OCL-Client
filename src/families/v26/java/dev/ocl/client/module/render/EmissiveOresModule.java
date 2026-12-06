package dev.ocl.client.module.render;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.WorldRenderContext;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
            String p = BuiltInRegistries.BLOCK.getKey(b).getPath();
            c = p.endsWith("_ore") || (debris.get() && (p.equals("ancient_debris") || p.equals("gilded_blackstone")))
                    || (raw.get() && p.startsWith("raw_") && p.endsWith("_block"));
            CACHE.put(b, c);
        }
        return c;
    }

    @Override
    public void onTick() {
        if (mc.level == null || mc.player == null) { ores = new ArrayList<>(); return; }
        if (tick++ % 10 != 0) return;
        Level w = mc.level;
        int r = radius.getInt();
        BlockPos c = mc.player.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        int minY = Math.max(w.getMinY(), c.getY() - r), maxY = Math.min((w.getMinY() + w.getHeight() - 1), c.getY() + r);
        outer:
        for (int x = c.getX() - r; x <= c.getX() + r; x++) {
            for (int z = c.getZ() - r; z <= c.getZ() + r; z++) {
                for (int y = minY; y <= maxY; y++) {
                    p.set(x, y, z);
                    BlockState s = w.getBlockState(p);
                    if (s.isAir() || !isOre(s.getBlock())) continue;
                    boolean open = false;
                    for (Direction d : Direction.values()) {
                        n.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
                        if (!w.getBlockState(n).canOcclude()) { open = true; break; }
                    }
                    if (!open) continue;
                    found.add(p.immutable());
                    if (found.size() >= 700) break outer;
                }
            }
        }
        ores = found;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        List<BlockPos> list = ores;
        if (list.isEmpty() || mc.level == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3 cp = Compat.cameraPos(WorldCompat.camera(c));
        int lv = level.getInt();
        int light = (lv << 4) | (lv << 20);
        for (BlockPos p : list) {
            BlockState s = mc.level.getBlockState(p);
            if (!isOre(s.getBlock())) continue;
            try {
                if (!WorldCompat.visible(c, new AABB(p))) continue;
            } catch (Throwable ignored) {}
            m.pushPose();
            m.translate(p.getX() - cp.x, p.getY() - cp.y, p.getZ() - cp.z);
            m.translate(0.5, 0.5, 0.5);
            m.scale(1.004f, 1.004f, 1.004f);
            m.translate(-0.5, -0.5, -0.5);
            Mc26.noop(s, m, vcp, light, OverlayTexture.NO_OVERLAY);
            m.popPose();
        }
    }
}
