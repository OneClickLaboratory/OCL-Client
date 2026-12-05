package dev.ocl.client.util;

import dev.ocl.client.util.LightConfig.Global;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Собственный движок цветного света и мягких теней (поверх ванильного освещения, которое цвет не умеет).
 * <p>
 * Как работает:
 * <ol>
 *   <li>Для каждого источника (рука, выброшенный предмет, рамка) собираются видимые грани твёрдых блоков в радиусе света,
 *       обращённые к источнику;</li>
 *   <li>для каждой грани считается яркость: затухание с расстоянием × угол падения × видимость источника;</li>
 *   <li>видимость — лучи (проход по вокселям) от нескольких точек вокруг источника до грани: если блок на пути,
 *       грань в тени; несколько лучей дают мягкую полутень (Shadow Softness);</li>
 *   <li>результат рисуется каждый кадр полупрозрачными квадратами цвета источника с аддитивным смешиванием.</li>
 * </ol>
 * Расчёт идёт порциями с бюджетом по времени, чтобы не просаживать тики; показывается последний готовый результат.
 */
public final class ColoredLight {
    /** Источник света для движка. halo — рисовать ореол (bloom) вокруг него в мире. */
    public record Emitter(Vec3d pos, int rgb, int level, boolean halo) {}

    private record Task(int x, int y, int z, Direction dir, int emitter, double dist) {}

    private record Quad(float cx, float cy, float cz, Direction dir, int rgb, float a) {}

    private static final double INF = Double.MAX_VALUE;
    // смещения точек вокруг источника для мягких теней (в долях радиуса мягкости)
    private static final double[][] SOFT = {{0, 0, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};

    private static Emitter held;
    private static List<Emitter> world = new ArrayList<>();

    private static List<Emitter> cycle = new ArrayList<>();
    private static List<Task> tasks;
    private static int taskIdx;
    private static List<Quad> back = new ArrayList<>();
    private static List<Quad> front = new ArrayList<>();
    private static long tickNo, lastBuild;

    private ColoredLight() {}

    public static void setHeld(Emitter e) { held = e; }

    public static void setWorld(List<Emitter> list) { world = list; }

    public static void clear() {
        held = null;
        world = new ArrayList<>();
        cycle = new ArrayList<>();
        tasks = null;
        back = new ArrayList<>();
        front = new ArrayList<>();
    }

    private static boolean enabled(Global g) {
        return g.master && g.worldColor && !g.performance;
    }

    private static int reach(Global g) { return g.quality >= 3 ? 12 : g.quality == 2 ? 9 : 6; }
    private static int maxEmitters(Global g) { return g.quality >= 3 ? 6 : g.quality == 2 ? 4 : 2; }
    private static long budgetNs(Global g) { return (g.quality >= 3 ? 5_000_000L : g.quality == 2 ? 3_000_000L : 1_500_000L); }
    private static int maxFaces(Global g) { return g.quality >= 3 ? 3500 : g.quality == 2 ? 2000 : 900; }

    // ------------------------------------------------------------------ расчёт (тик)

    public static void tick(MinecraftClient mc, Global g) {
        ClientWorld w = mc.world;
        if (w == null || mc.player == null || !enabled(g)) {
            if (!front.isEmpty() || tasks != null) { front = new ArrayList<>(); back = new ArrayList<>(); tasks = null; }
            return;
        }
        tickNo++;
        if (tasks != null && taskIdx >= tasks.size()) { // цикл закончен: готовый результат становится видимым
            front = back;
            back = new ArrayList<>();
            tasks = null;
        }
        if (tasks == null) {
            if (tickNo - lastBuild < 3) return;       // не пересобирать задачи каждый тик
            lastBuild = tickNo;
            buildTasks(mc, w, g);
            taskIdx = 0;
        }
        long end = System.nanoTime() + budgetNs(g);
        int samples = g.shadows ? Math.max(1, Math.min(SOFT.length, 1 + g.shadowSoft / 2)) : 0;
        double soft = 0.06 * g.shadowSoft + 0.02;
        BlockPos.Mutable mp = new BlockPos.Mutable();
        while (taskIdx < tasks.size() && System.nanoTime() < end) {
            shade(w, g, tasks.get(taskIdx++), samples, soft, mp);
        }
    }

    private static void buildTasks(MinecraftClient mc, ClientWorld w, Global g) {
        List<Emitter> all = new ArrayList<>(world);
        if (held != null) all.add(held);
        Vec3d pp = Compat.pos(mc.player);
        all.removeIf(e -> e.level() <= 0 || e.pos().squaredDistanceTo(pp) > 48 * 48);
        all.sort(Comparator.comparingDouble(e -> e.pos().squaredDistanceTo(pp)));
        if (all.size() > maxEmitters(g)) all = new ArrayList<>(all.subList(0, maxEmitters(g)));
        cycle = all;

        List<Task> list = new ArrayList<>();
        BlockPos.Mutable mp = new BlockPos.Mutable();
        BlockPos.Mutable np = new BlockPos.Mutable();
        for (int ei = 0; ei < all.size(); ei++) {
            Emitter e = all.get(ei);
            int rr = Math.min(reach(g), Math.max(2, e.level()));
            BlockPos c = BlockPos.ofFloored(e.pos());
            for (int dx = -rr; dx <= rr; dx++) {
                for (int dy = -rr; dy <= rr; dy++) {
                    for (int dz = -rr; dz <= rr; dz++) {
                        if (dx * dx + dy * dy + dz * dz > rr * rr) continue;
                        mp.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
                        BlockState s = w.getBlockState(mp);
                        if (s.isAir() || !s.isSolidBlock(w, mp)) continue;
                        for (Direction d : Direction.values()) {
                            np.set(mp.getX() + d.getOffsetX(), mp.getY() + d.getOffsetY(), mp.getZ() + d.getOffsetZ());
                            if (w.getBlockState(np).isSolidBlock(w, np)) continue;
                            double fx = mp.getX() + 0.5 + d.getOffsetX() * 0.5;
                            double fy = mp.getY() + 0.5 + d.getOffsetY() * 0.5;
                            double fz = mp.getZ() + 0.5 + d.getOffsetZ() * 0.5;
                            double vx = e.pos().x - fx, vy = e.pos().y - fy, vz = e.pos().z - fz;
                            double dot = vx * d.getOffsetX() + vy * d.getOffsetY() + vz * d.getOffsetZ();
                            if (dot <= 0.01) continue; // грань смотрит от источника
                            double dist = Math.sqrt(vx * vx + vy * vy + vz * vz);
                            if (dist > rr) continue;
                            list.add(new Task(mp.getX(), mp.getY(), mp.getZ(), d, ei, dist));
                        }
                    }
                }
            }
        }
        int cap = maxFaces(g);
        if (list.size() > cap) {
            list.sort(Comparator.comparingDouble(Task::dist));
            list = new ArrayList<>(list.subList(0, cap));
        }
        tasks = list;
    }

    private static void shade(ClientWorld w, Global g, Task t, int samples, double soft, BlockPos.Mutable mp) {
        if (t.emitter() >= cycle.size()) return;
        Emitter e = cycle.get(t.emitter());
        Direction d = t.dir();
        double fx = t.x() + 0.5 + d.getOffsetX() * 0.5;
        double fy = t.y() + 0.5 + d.getOffsetY() * 0.5;
        double fz = t.z() + 0.5 + d.getOffsetZ() * 0.5;
        double vx = e.pos().x - fx, vy = e.pos().y - fy, vz = e.pos().z - fz;
        double dist = Math.max(1e-4, t.dist());
        double lambert = (vx * d.getOffsetX() + vy * d.getOffsetY() + vz * d.getOffsetZ()) / dist;
        int rr = Math.min(reach(g), Math.max(2, e.level()));
        double att = Math.pow(Math.max(0, 1 - dist / rr), 1.4);
        double a = att * (0.35 + 0.65 * lambert);

        if (samples > 0 && a > 0.02) {
            // точка чуть над гранью (в соседней клетке), чтобы луч не упирался в саму грань
            double bx = fx + d.getOffsetX() * 0.05, by = fy + d.getOffsetY() * 0.05, bz = fz + d.getOffsetZ() * 0.05;
            int seen = 0;
            for (int i = 0; i < samples; i++) {
                double[] o = SOFT[i];
                if (!blocked(w, e.pos().x + o[0] * soft, e.pos().y + o[1] * soft, e.pos().z + o[2] * soft, bx, by, bz, mp)) seen++;
            }
            a *= (double) seen / samples;
        }
        if (a < 0.03) return;
        back.add(new Quad((float) fx, (float) fy, (float) fz, d, e.rgb(), (float) Math.min(1.0, a)));
    }

    /** Есть ли твёрдый блок на отрезке A→B (проход по вокселям, Amanatides–Woo). Клетки начала и конца не считаются. */
    private static boolean blocked(ClientWorld w, double ax, double ay, double az, double bx, double by, double bz, BlockPos.Mutable mp) {
        int x = (int) Math.floor(ax), y = (int) Math.floor(ay), z = (int) Math.floor(az);
        int ex = (int) Math.floor(bx), ey = (int) Math.floor(by), ez = (int) Math.floor(bz);
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tdx = dx == 0 ? INF : 1.0 / Math.abs(dx);
        double tdy = dy == 0 ? INF : 1.0 / Math.abs(dy);
        double tdz = dz == 0 ? INF : 1.0 / Math.abs(dz);
        double tx = dx == 0 ? INF : (dx > 0 ? (x + 1 - ax) : (ax - x)) * tdx;
        double ty = dy == 0 ? INF : (dy > 0 ? (y + 1 - ay) : (ay - y)) * tdy;
        double tz = dz == 0 ? INF : (dz > 0 ? (z + 1 - az) : (az - z)) * tdz;
        for (int guard = 0; guard < 48; guard++) {
            if (x == ex && y == ey && z == ez) return false;
            if (tx < ty && tx < tz) { x += sx; tx += tdx; }
            else if (ty < tz) { y += sy; ty += tdy; }
            else { z += sz; tz += tdz; }
            if (x == ex && y == ey && z == ez) return false;
            mp.set(x, y, z);
            if (w.getBlockState(mp).isSolidBlock(w, mp)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ отрисовка (кадр)

    public static void render(WorldRenderContext c) {
        Global g = LightConfig.global();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null || !g.master || g.performance) return;
        boolean doWorld = g.worldColor && !front.isEmpty();
        boolean doHalo = g.bloom && !world.isEmpty();
        if (!doWorld && !doHalo) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        Camera cam = WorldCompat.camera(c);
        if (m == null || vcp == null || cam == null) return;
        VertexConsumer vc = vcp.getBuffer(WorldCompat.lightning());
        Vec3d cp = Compat.cameraPos(cam);
        MatrixStack.Entry en = m.peek();

        if (doWorld) {
            double k = g.worldStrength / 100.0;
            for (Quad q : front) {
                int al = (int) Math.max(0, Math.min(255, q.a() * k * 150));
                if (al < 3) continue;
                drawFace(vc, en, q, cp, al);
            }
        }
        if (doHalo) {
            Quaternionf rot = cam.getRotation();
            Vector3f right = new Vector3f(1, 0, 0).rotate(rot);
            Vector3f up = new Vector3f(0, 1, 0).rotate(rot);
            double k = g.bloomStrength / 100.0;
            for (Emitter e : world) {
                if (!e.halo() || e.level() <= 0) continue;
                if (e.pos().squaredDistanceTo(cp) > 40 * 40) continue;
                drawHalo(vc, en, e, cp, right, up, k, g.bloomSoft);
            }
        }
    }

    private static void drawFace(VertexConsumer vc, MatrixStack.Entry en, Quad q, Vec3d cp, int al) {
        Direction d = q.dir();
        double nx = d.getOffsetX() * 0.003, ny = d.getOffsetY() * 0.003, nz = d.getOffsetZ() * 0.003;
        float cx = (float) (q.cx() + nx - cp.x), cy = (float) (q.cy() + ny - cp.y), cz = (float) (q.cz() + nz - cp.z);
        float ux, uy, uz, vx, vy, vz;
        switch (d.getAxis()) {
            case X -> { ux = 0; uy = 0.5f; uz = 0; vx = 0; vy = 0; vz = 0.5f; }
            case Y -> { ux = 0.5f; uy = 0; uz = 0; vx = 0; vy = 0; vz = 0.5f; }
            default -> { ux = 0.5f; uy = 0; uz = 0; vx = 0; vy = 0.5f; vz = 0; }
        }
        int r = (q.rgb() >> 16) & 255, gr = (q.rgb() >> 8) & 255, b = q.rgb() & 255;
        float[][] p = {
                {cx - ux - vx, cy - uy - vy, cz - uz - vz},
                {cx + ux - vx, cy + uy - vy, cz + uz - vz},
                {cx + ux + vx, cy + uy + vy, cz + uz + vz},
                {cx - ux + vx, cy - uy + vy, cz - uz + vz}};
        // обе стороны, чтобы не зависеть от порядка обхода вершин
        for (int i = 0; i < 4; i++) vc.vertex(en, p[i][0], p[i][1], p[i][2]).color(r, gr, b, al);
        for (int i = 3; i >= 0; i--) vc.vertex(en, p[i][0], p[i][1], p[i][2]).color(r, gr, b, al);
    }

    /** Ореол: несколько вложенных квадратов, смотрящих на камеру; при сложении получается мягкий градиент. */
    private static void drawHalo(VertexConsumer vc, MatrixStack.Entry en, Emitter e, Vec3d cp, Vector3f right, Vector3f up, double k, int soft) {
        int steps = Math.max(4, soft + 3);
        double R = 0.35 + e.level() * 0.1;
        int r = (e.rgb() >> 16) & 255, gr = (e.rgb() >> 8) & 255, b = e.rgb() & 255;
        float cx = (float) (e.pos().x - cp.x), cy = (float) (e.pos().y - cp.y), cz = (float) (e.pos().z - cp.z);
        int al = (int) Math.max(2, Math.min(40, 70.0 * k / steps * (0.4 + e.level() / 15.0)));
        for (int i = 1; i <= steps; i++) {
            float s = (float) (R * i / steps);
            float rx = right.x * s, ry = right.y * s, rz = right.z * s;
            float ux = up.x * s, uy = up.y * s, uz = up.z * s;
            vc.vertex(en, cx - rx - ux, cy - ry - uy, cz - rz - uz).color(r, gr, b, al);
            vc.vertex(en, cx + rx - ux, cy + ry - uy, cz + rz - uz).color(r, gr, b, al);
            vc.vertex(en, cx + rx + ux, cy + ry + uy, cz + rz + uz).color(r, gr, b, al);
            vc.vertex(en, cx - rx + ux, cy - ry + uy, cz - rz + uz).color(r, gr, b, al);
            vc.vertex(en, cx - rx + ux, cy - ry + uy, cz - rz + uz).color(r, gr, b, al);
            vc.vertex(en, cx + rx + ux, cy + ry + uy, cz + rz + uz).color(r, gr, b, al);
            vc.vertex(en, cx + rx - ux, cy + ry - uy, cz + rz - uz).color(r, gr, b, al);
            vc.vertex(en, cx - rx - ux, cy - ry - uy, cz - rz - uz).color(r, gr, b, al);
        }
    }
}
