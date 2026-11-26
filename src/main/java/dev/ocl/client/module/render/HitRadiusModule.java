package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Lines;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Hit Radius: круг на земле вокруг игрока с радиусом дальности удара.
 * Пока враг за кругом — достать его нельзя, как только хитбокс врага касается круга — можно бить.
 * Круг меняет цвет, когда в зоне удара есть цель.
 */
public class HitRadiusModule extends Module {
    public static HitRadiusModule INSTANCE;

    private final ModeSetting radiusMode = add(new ModeSetting("Радиус", "Авто (дальность удара)", "Авто (дальность удара)", "Свой"));
    private final NumberSetting custom = add(new NumberSetting("Свой радиус", 3.0, 1.0, 8.0, 0.05));
    private final NumberSetting extra = add(new NumberSetting("Запас к радиусу", 0.0, -1.0, 2.0, 0.05));

    private final ColorSetting color = add(new ColorSetting("Цвет круга", 0x2CD8FF));
    private final BoolSetting highlight = add(new BoolSetting("Менять цвет, если цель в зоне", true));
    private final ColorSetting colorHit = add(new ColorSetting("Цвет: цель в зоне", 0x50FF60));
    private final BoolSetting playersOnly = add(new BoolSetting("Цели: только игроки", true));

    private final BoolSetting innerRings = add(new BoolSetting("Кольца каждые 1 блок", false));
    private final BoolSetting spokes = add(new BoolSetting("Лучи (по сторонам света)", false));
    private final NumberSetting thickness = add(new NumberSetting("Толщина", 2, 1, 4, 1));
    private final NumberSetting opacity = add(new NumberSetting("Непрозрачность", 0.9, 0.2, 1.0, 0.05));
    private final NumberSetting height = add(new NumberSetting("Высота над землёй", 0.03, 0.0, 1.0, 0.01));
    private final NumberSetting segments = add(new NumberSetting("Плавность круга", 72, 24, 180, 6));

    public HitRadiusModule() {
        super("Hit Radius", "Круг вокруг тебя с радиусом удара: видно, когда можно бить врага", Category.RENDER);
        INSTANCE = this;
    }

    /** Текущий радиус удара в блоках. */
    public double radius() {
        double base = custom.get();
        if (radiusMode.is("Авто (дальность удара)") && mc.player != null) {
            base = mc.player.getEntityInteractionRange();
        }
        return Math.max(0.5, base + extra.get());
    }

    /** Есть ли цель, до хитбокса которой можно дотянуться. */
    private boolean targetInReach(PlayerEntity me, double r) {
        if (mc.world == null) return false;
        Vec3d eye = me.getEyePos();
        double r2 = r * r;
        for (var e : mc.world.getEntities()) {
            if (e == me || !(e instanceof LivingEntity le) || !le.isAlive() || le.isSpectator()) continue;
            if (playersOnly.get() && !(e instanceof PlayerEntity)) continue;
            if (e.squaredDistanceTo(me) > (r + 6) * (r + 6)) continue;
            Box b = e.getBoundingBox().expand(e.getTargetingMargin());
            double cx = MathHelper.clamp(eye.x, b.minX, b.maxX);
            double cy = MathHelper.clamp(eye.y, b.minY, b.maxY);
            double cz = MathHelper.clamp(eye.z, b.minZ, b.maxZ);
            double dx = cx - eye.x, dy = cy - eye.y, dz = cz - eye.z;
            if (dx * dx + dy * dy + dz * dz <= r2) return true;
        }
        return false;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null) return;
        MatrixStack m = c.matrixStack();
        VertexConsumerProvider vcp = c.consumers();
        if (m == null || vcp == null) return;

        PlayerEntity me = mc.player;
        Vec3d cp = c.camera().getPos();
        float td = mc.getRenderTickCounter().getTickDelta(false);
        Vec3d pos = me.getLerpedPos(td);

        double r = radius();
        int rgb = highlight.get() && targetInReach(me, r) ? colorHit.get() : color.get();
        int alpha = Math.round((float) opacity.get() * 255f);
        VertexConsumer lines = vcp.getBuffer(RenderLayer.getLines());

        double cx = pos.x - cp.x;
        double cy = pos.y + height.get() - cp.y;
        double cz = pos.z - cp.z;
        int n = segments.getInt();
        int t = thickness.getInt();

        for (int k = 0; k < t; k++) {
            double rr = r + (k - (t - 1) / 2.0) * 0.012;
            ring(m, lines, cx, cy, cz, rr, n, rgb, alpha);
        }
        if (innerRings.get()) {
            int a2 = Math.round(alpha * 0.45f);
            for (int i = 1; i < (int) Math.floor(r); i++) ring(m, lines, cx, cy, cz, i, n, rgb, a2);
        }
        if (spokes.get()) {
            int a2 = Math.round(alpha * 0.45f);
            for (int i = 0; i < 4; i++) {
                double ang = i * Math.PI / 2.0;
                double dx = Math.cos(ang) * r, dz = Math.sin(ang) * r;
                Lines.line(m, lines, cx - dx, cy, cz - dz, cx + dx, cy, cz + dz, rgb, a2);
            }
        }
    }

    private static void ring(MatrixStack m, VertexConsumer vc, double cx, double cy, double cz,
                             double r, int n, int rgb, int a) {
        double px = cx + r, pz = cz;
        for (int i = 1; i <= n; i++) {
            double ang = (Math.PI * 2.0 * i) / n;
            double x = cx + Math.cos(ang) * r;
            double z = cz + Math.sin(ang) * r;
            Lines.line(m, vc, px, cy, pz, x, cy, z, rgb, a);
            px = x;
            pz = z;
        }
    }
}
