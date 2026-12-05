package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Подсветка блоков, где могут появиться мобы (правила Overworld, Java 1.18+):
 * красный — светло 0 везде, спавн в любое время; жёлтый — блок-свет 0, но есть небесный (спавн ночью).
 */
public class LightLevelModule extends Module {
    private final NumberSetting radius = add(new NumberSetting("Радиус", 7, 2, 14, 1));
    private final NumberSetting vertical = add(new NumberSetting("Высота ±", 3, 1, 8, 1));
    private final BoolSetting yellow = add(new BoolSetting("Жёлтые (только ночью)", true));
    private final BoolSetting green = add(new BoolSetting("Безопасные (зелёные)", false));

    private final List<int[]> marks = new ArrayList<>();
    private int t;

    public LightLevelModule() { super("Уровень света", "Подсветка мест спавна мобов", Category.RENDER); }

    @Override
    public void onDisable() { marks.clear(); }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) return;
        if (t++ % 8 != 0) return;
        World w = mc.world;
        BlockPos pp = mc.player.getBlockPos();
        int r = radius.getInt(), vr = vertical.getInt();
        List<int[]> res = new ArrayList<>();
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                for (int dy = -vr; dy <= vr; dy++) {
                    p.set(pp.getX() + dx, pp.getY() + dy, pp.getZ() + dz);
                    BlockState here = w.getBlockState(p);
                    if (!here.getCollisionShape(w, p).isEmpty() || !here.getFluidState().isEmpty()) continue;
                    BlockPos below = p.down();
                    BlockState bs = w.getBlockState(below);
                    if (!bs.isSideSolidFullSquare(w, below, Direction.UP)) continue;
                    BlockPos up = p.up();
                    if (!w.getBlockState(up).getCollisionShape(w, up).isEmpty()) continue;
                    int bl = w.getLightLevel(LightType.BLOCK, p);
                    int sl = w.getLightLevel(LightType.SKY, p);
                    int type;
                    if (bl == 0 && sl == 0) type = 0;
                    else if (bl == 0 && yellow.get()) type = 1;
                    else if (bl > 0 && green.get()) type = 2;
                    else continue;
                    res.add(new int[]{p.getX(), p.getY(), p.getZ(), type});
                    if (res.size() >= 2500) break;
                }
        marks.clear();
        marks.addAll(res);
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (marks.isEmpty()) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3d cp = Compat.cameraPos(WorldCompat.camera(c));
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
        for (int[] k : marks) {
            float r = 0.2f, g = 0.2f, b = 0.2f;
            switch (k[3]) {
                case 0 -> { r = 1f; g = 0.15f; b = 0.15f; }
                case 1 -> { r = 1f; g = 0.9f; b = 0.1f; }
                default -> { r = 0.2f; g = 1f; b = 0.3f; }
            }
            double x = k[0] - cp.x, y = k[1] - cp.y + 0.02, z = k[2] - cp.z;
            WorldCompat.drawBox(m, lines, new Box(x + 0.2, y, z + 0.2, x + 0.8, y + 0.001, z + 0.8), r, g, b, 1f);
        }
    }
}
