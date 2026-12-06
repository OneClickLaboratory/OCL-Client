package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.WorldRenderContext;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
        if (mc.player == null || mc.level == null) return;
        if (t++ % 8 != 0) return;
        Level w = mc.level;
        BlockPos pp = mc.player.blockPosition();
        int r = radius.getInt(), vr = vertical.getInt();
        List<int[]> res = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                for (int dy = -vr; dy <= vr; dy++) {
                    p.set(pp.getX() + dx, pp.getY() + dy, pp.getZ() + dz);
                    BlockState here = w.getBlockState(p);
                    if (!here.getCollisionShape(w, p).isEmpty() || !here.getFluidState().isEmpty()) continue;
                    BlockPos below = p.below();
                    BlockState bs = w.getBlockState(below);
                    if (!bs.isFaceSturdy(w, below, Direction.UP)) continue;
                    BlockPos up = p.above();
                    if (!w.getBlockState(up).getCollisionShape(w, up).isEmpty()) continue;
                    int bl = w.getBrightness(LightLayer.BLOCK, p);
                    int sl = w.getBrightness(LightLayer.SKY, p);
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
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3 cp = Compat.cameraPos(WorldCompat.camera(c));
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
        for (int[] k : marks) {
            float r = 0.2f, g = 0.2f, b = 0.2f;
            switch (k[3]) {
                case 0 -> { r = 1f; g = 0.15f; b = 0.15f; }
                case 1 -> { r = 1f; g = 0.9f; b = 0.1f; }
                default -> { r = 0.2f; g = 1f; b = 0.3f; }
            }
            double x = k[0] - cp.x, y = k[1] - cp.y + 0.02, z = k[2] - cp.z;
            WorldCompat.drawBox(m, lines, new AABB(x + 0.2, y, z + 0.2, x + 0.8, y + 0.001, z + 0.8), r, g, b, 1f);
        }
    }
}
