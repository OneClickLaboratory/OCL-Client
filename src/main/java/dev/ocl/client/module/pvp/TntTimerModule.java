package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Gradient;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.TntEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.Locale;

/** Таймер до взрыва над зажжённым TNT. */
public class TntTimerModule extends Module {
    private static final float FULL_FUSE = 80f;

    private final BoolSetting through = add(new BoolSetting("Видно сквозь стены", true));
    private final NumberSetting range = add(new NumberSetting("Дистанция", 48, 8, 128, 2));
    private final NumberSetting size = add(new NumberSetting("Размер", 1.0, 0.5, 3.0, 0.1));

    public TntTimerModule() {
        super("TNT Timer", "Время до взрыва над зажжённым TNT", Category.PVP);
        setEnabled(true);
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        TextRenderer tr = mc.textRenderer;
        float td = Compat.tickDelta(mc);
        double r2 = range.get() * range.get();

        for (Entity e : mc.world.getEntities()) {
            if (!(e instanceof TntEntity tnt)) continue;
            if (tnt.squaredDistanceTo(mc.player) > r2) continue;
            double x = MathHelper.lerp(td, tnt.lastRenderX, tnt.getX());
            double y = MathHelper.lerp(td, tnt.lastRenderY, tnt.getY());
            double z = MathHelper.lerp(td, tnt.lastRenderZ, tnt.getZ());
            double dx = x - cp.x, dy = y + tnt.getHeight() + 0.5 - cp.y, dz = z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            float left = Math.max(0f, tnt.getFuse() - td);
            String text = String.format(Locale.ROOT, "%.1fс", left / 20f);
            int rgb = Gradient.durability(left / FULL_FUSE);

            m.push();
            m.translate(dx, dy, dz);
            m.multiply(cam.getRotation());
            float k = (float) (Math.max(1.0, dist / 8.0) * 0.025 * size.get());
            m.scale(k, -k, k);
            Matrix4f mat = m.peek().getPositionMatrix();
            tr.draw(text, -tr.getWidth(text) / 2f, 0, 0xFF000000 | rgb, true, mat, vcp,
                    through.get() ? TextRenderer.TextLayerType.SEE_THROUGH : TextRenderer.TextLayerType.NORMAL,
                    0x50000000, 0xF000F0);
            m.pop();
        }
    }
}
