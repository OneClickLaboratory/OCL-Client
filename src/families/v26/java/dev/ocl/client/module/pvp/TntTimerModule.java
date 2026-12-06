package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Gradient;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;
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
        if (mc.level == null || mc.player == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3 cp = Compat.cameraPos(cam);
        Font tr = mc.font;
        float td = Compat.tickDelta(mc);
        double r2 = range.get() * range.get();

        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof PrimedTnt tnt)) continue;
            if (tnt.distanceToSqr(mc.player) > r2) continue;
            double x = Mth.lerp(td, tnt.xOld, tnt.getX());
            double y = Mth.lerp(td, tnt.yOld, tnt.getY());
            double z = Mth.lerp(td, tnt.zOld, tnt.getZ());
            double dx = x - cp.x, dy = y + tnt.getBbHeight() + 0.5 - cp.y, dz = z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            float left = Math.max(0f, tnt.getFuse() - td);
            String text = String.format(Locale.ROOT, "%.1fс", left / 20f);
            int rgb = Gradient.durability(left / FULL_FUSE);

            m.pushPose();
            m.translate(dx, dy, dz);
            m.mulPose(new org.joml.Matrix4f().rotation(cam.rotation()));
            float k = (float) (Math.max(1.0, dist / 8.0) * 0.025 * size.get());
            m.scale(k, -k, k);
            Matrix4f mat = m.last().pose();
            Mc26.drawInBatch(tr, text, -tr.width(text) / 2f, 0, 0xFF000000 | rgb, true, mat, vcp,
                    through.get() ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL,
                    0x50000000, 0xF000F0);
            m.popPose();
        }
    }
}
