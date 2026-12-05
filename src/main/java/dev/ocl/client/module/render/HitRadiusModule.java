package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Lines;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Hit Radius: зона удара, нарисованная прямо на блоках под ногами. Блоки внутри радиуса закрашены, граница —
 * яркая лента, повторяющая рельеф. Под каждой целью рисуется «след» её хитбокса: зелёный — до неё можно
 * дотянуться, красный — нет. Зона и граница становятся зелёными, когда в досягаемости есть цель.
 */
public class HitRadiusModule extends Module {
    public static HitRadiusModule INSTANCE;

    private static final String FILL_BLOCKS = "Целые блоки";
    private static final String FILL_HALF = "По половине блока";
    private static final String FILL_NONE = "Только граница";

    private final ModeSetting radiusMode = add(new ModeSetting("Радиус", "Авто (дальность удара)", "Авто (дальность удара)", "Свой"));
    private final NumberSetting custom = add(new NumberSetting("Свой радиус", 3.0, 1.0, 8.0, 0.05));
    private final NumberSetting extra = add(new NumberSetting("Запас к радиусу", 0.0, -1.0, 2.0, 0.05));

    private final ModeSetting fill = add(new ModeSetting("Заливка блоков", FILL_HALF, FILL_BLOCKS, FILL_HALF, FILL_NONE));
    private final NumberSetting fillAlpha = add(new NumberSetting("Прозрачность заливки", 0.28, 0.05, 0.8, 0.01));

    private final ColorSetting color = add(new ColorSetting("Цвет круга", 0x2CD8FF));
    private final BoolSetting highlight = add(new BoolSetting("Менять цвет, если цель в зоне", true));
    private final ColorSetting colorHit = add(new ColorSetting("Цвет: цель в зоне", 0x50FF60));
    private final BoolSetting playersOnly = add(new BoolSetting("Цели: только игроки", true));

    private final BoolSetting markTargets = add(new BoolSetting("След под целями (в зоне / вне зоны)", true));
    private final ColorSetting colorOut = add(new ColorSetting("Цвет: цель вне зоны", 0xFF5050));

    private final BoolSetting innerRings = add(new BoolSetting("Кольца каждые 1 блок", false));
    private final NumberSetting thickness = add(new NumberSetting("Толщина", 2, 1, 5, 1));
    private final NumberSetting opacity = add(new NumberSetting("Непрозрачность", 0.9, 0.2, 1.0, 0.05));
    private final NumberSetting height = add(new NumberSetting("Высота над землёй", 0.03, 0.0, 0.5, 0.01));
    private final NumberSetting segments = add(new NumberSetting("Плавность круга", 72, 24, 180, 6));

    // высоты поверхности по колонкам блоков вокруг игрока (NaN — земли нет)
    private double[] ground = new double[0];
    private int gx0, gz0, gn;
    private final float[] quadBuf = new float[12];

    private record Tgt(Entity e, boolean reach) {}

    public HitRadiusModule() {
        super("Hit Radius", "Зона удара на блоках: видно, дотягиваешься ли ты до врага", Category.RENDER);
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

    /** Можно ли дотянуться до хитбокса цели от глаз игрока. */
    private boolean inReach(Vec3d eye, Entity e, double r2) {
        Box b = e.getBoundingBox().expand(e.getTargetingMargin());
        double cx = MathHelper.clamp(eye.x, b.minX, b.maxX);
        double cy = MathHelper.clamp(eye.y, b.minY, b.maxY);
        double cz = MathHelper.clamp(eye.z, b.minZ, b.maxZ);
        double dx = cx - eye.x, dy = cy - eye.y, dz = cz - eye.z;
        return dx * dx + dy * dy + dz * dz <= r2;
    }

    // ------------------------------------------------------------------ рельеф

    private void sampleGround(World w, Vec3d pos, double r) {
        int rr = (int) Math.ceil(r) + 2;
        gn = rr * 2 + 1;
        gx0 = MathHelper.floor(pos.x) - rr;
        gz0 = MathHelper.floor(pos.z) - rr;
        if (ground.length != gn * gn) ground = new double[gn * gn];
        BlockPos.Mutable mp = new BlockPos.Mutable();
        for (int i = 0; i < gn; i++) {
            for (int j = 0; j < gn; j++) ground[i + j * gn] = columnTop(w, mp, gx0 + i, gz0 + j, pos.y);
        }
    }

    /** Верх поверхности в колонке рядом с уровнем ног; NaN, если подходящего блока нет. */
    private static double columnTop(World w, BlockPos.Mutable mp, int x, int z, double feetY) {
        int startY = MathHelper.floor(feetY + 0.6);
        for (int y = startY; y >= startY - 6; y--) {
            mp.set(x, y, z);
            BlockState st = w.getBlockState(mp);
            VoxelShape sh = st.getCollisionShape(w, mp);
            double top;
            if (!sh.isEmpty()) top = y + sh.getMax(Direction.Axis.Y);
            else if (!st.getFluidState().isEmpty()) top = y + 0.9;
            else continue;
            if (top > feetY + 1.1) continue;
            return top;
        }
        return Double.NaN;
    }

    private double h(int bx, int bz) {
        int i = bx - gx0, j = bz - gz0;
        if (i < 0 || j < 0 || i >= gn || j >= gn) return Double.NaN;
        return ground[i + j * gn];
    }

    private double hAt(double x, double z, double fallback) {
        double v = h(MathHelper.floor(x), MathHelper.floor(z));
        return Double.isNaN(v) ? fallback : v;
    }

    // ------------------------------------------------------------------ отрисовка

    /** Горизонтальный прямоугольник, обе стороны (не зависит от порядка обхода). */
    private void flat(VertexConsumer vc, MatrixStack.Entry en, float x1, float x2, float z1, float z2, float y,
                      int rgb, int a) {
        float[] p = quadBuf;
        p[0] = x1; p[1] = y; p[2] = z1;
        p[3] = x2; p[4] = y; p[5] = z1;
        p[6] = x2; p[7] = y; p[8] = z2;
        p[9] = x1; p[10] = y; p[11] = z2;
        emit(vc, en, rgb, a);
    }

    private void emit(VertexConsumer vc, MatrixStack.Entry en, int rgb, int a) {
        float[] p = quadBuf;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        for (int i = 0; i < 4; i++) vc.vertex(en, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, a);
        for (int i = 3; i >= 0; i--) vc.vertex(en, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, a);
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;

        PlayerEntity me = mc.player;
        Vec3d cp = Compat.cameraPos(WorldCompat.camera(c));
        float td = Compat.tickDelta(mc);
        Vec3d pos = me.getLerpedPos(td);
        Vec3d eye = me.getEyePos();
        double r = radius();
        double r2 = r * r;

        // цели и есть ли среди них достижимая
        List<Tgt> targets = new ArrayList<>();
        boolean any = false;
        for (Entity e : mc.world.getEntities()) {
            if (e == me || !(e instanceof LivingEntity) || !((LivingEntity) e).isAlive() || e.isSpectator()) continue;
            if (playersOnly.get() && !(e instanceof PlayerEntity)) continue;
            if (e.squaredDistanceTo(me) > (r + 6) * (r + 6)) continue;
            boolean in = inReach(eye, e, r2);
            any |= in;
            targets.add(new Tgt(e, in));
        }
        int rgb = highlight.get() && any ? colorHit.get() : color.get();

        sampleGround(mc.world, pos, r);
        double ox = -cp.x, oy = -cp.y, oz = -cp.z;
        double lift = height.get() + 0.01;
        MatrixStack.Entry en = m.peek();

        // ---- залитые части (один слой: заливка, следы целей, лента границы)
        VertexConsumer vc = vcp.getBuffer(WorldCompat.lightning());

        String fm = fill.get();
        if (!fm.equals(FILL_NONE)) {
            double s = fm.equals(FILL_BLOCKS) ? 1.0 : 0.5;
            int per = (int) Math.round(1.0 / s);
            int fa = Math.round((float) fillAlpha.get() * 255f);
            int minX = MathHelper.floor(pos.x - r), maxX = MathHelper.floor(pos.x + r);
            int minZ = MathHelper.floor(pos.z - r), maxZ = MathHelper.floor(pos.z + r);
            for (int bx = minX; bx <= maxX; bx++) {
                for (int bz = minZ; bz <= maxZ; bz++) {
                    double top = h(bx, bz);
                    if (Double.isNaN(top)) continue;
                    float y = (float) (top + lift + oy);
                    for (int i = 0; i < per; i++) {
                        for (int j = 0; j < per; j++) {
                            double x1 = bx + i * s, z1 = bz + j * s;
                            double dx = x1 + s / 2 - pos.x, dz = z1 + s / 2 - pos.z;
                            if (dx * dx + dz * dz > r2) continue;
                            flat(vc, en, (float) (x1 + ox), (float) (x1 + s + ox), (float) (z1 + oz), (float) (z1 + s + oz), y, rgb, fa);
                        }
                    }
                }
            }
        }

        if (markTargets.get()) {
            for (Tgt t : targets) {
                Entity e = t.e();
                Vec3d lp = e.getLerpedPos(td);
                Box b = e.getBoundingBox();
                double hw = (b.maxX - b.minX) / 2, hd = (b.maxZ - b.minZ) / 2;
                int col = t.reach() ? colorHit.get() : colorOut.get();
                float y = (float) (lp.y + 0.02 + oy);
                double hl = 0.12;
                flat(vc, en, (float) (lp.x - hw - hl + ox), (float) (lp.x + hw + hl + ox),
                        (float) (lp.z - hd - hl + oz), (float) (lp.z + hd + hl + oz), y, col, 80);
                flat(vc, en, (float) (lp.x - hw + ox), (float) (lp.x + hw + ox),
                        (float) (lp.z - hd + oz), (float) (lp.z + hd + oz), y + 0.004f, col, t.reach() ? 190 : 130);
            }
        }

        // граница: лента, повторяющая рельеф
        int n = segments.getInt();
        double hw = 0.02 + 0.015 * thickness.getInt();
        int ra = Math.round((float) opacity.get() * 255f);
        double fy = pos.y;
        double px = 0, pz = 0, ppx = 0, ppz = 0, py = 0;
        for (int i = 0; i <= n; i++) {
            double ang = (Math.PI * 2.0 * i) / n;
            double cs = Math.cos(ang), sn = Math.sin(ang);
            double y = hAt(pos.x + cs * r, pos.z + sn * r, fy) + lift + 0.006 + oy;
            double ix = pos.x + cs * (r - hw) + ox, iz = pos.z + sn * (r - hw) + oz;
            double xx = pos.x + cs * (r + hw) + ox, zz = pos.z + sn * (r + hw) + oz;
            if (i > 0) {
                float[] p = quadBuf;
                p[0] = (float) px; p[1] = (float) py; p[2] = (float) pz;
                p[3] = (float) ppx; p[4] = (float) py; p[5] = (float) ppz;
                p[6] = (float) xx; p[7] = (float) y; p[8] = (float) zz;
                p[9] = (float) ix; p[10] = (float) y; p[11] = (float) iz;
                emit(vc, en, rgb, ra);
            }
            px = ix; pz = iz; ppx = xx; ppz = zz; py = y;
        }

        // ---- тонкие кольца каждые 1 блок (линии)
        if (innerRings.get()) {
            VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
            int a2 = Math.round(ra * 0.5f);
            for (int k = 1; k < (int) Math.floor(r); k++) {
                double lx = 0, ly = 0, lz = 0;
                for (int i = 0; i <= n; i++) {
                    double ang = (Math.PI * 2.0 * i) / n;
                    double wx = pos.x + Math.cos(ang) * k, wz = pos.z + Math.sin(ang) * k;
                    double x = wx + ox, y = hAt(wx, wz, fy) + lift + 0.01 + oy, z = wz + oz;
                    if (i > 0) Lines.line(m, lines, lx, ly, lz, x, y, z, rgb, a2);
                    lx = x; ly = y; lz = z;
                }
            }
        }
    }
}
