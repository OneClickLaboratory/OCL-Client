package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Lines;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.Items;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pearl Helper: траектория и точка приземления эндер-жемчуга.
 * Показывает линию в мире (для жемчуга в руке и уже летящих), метку приземления и блок в углу экрана:
 * координаты, расстояние, время полёта и направление.
 */
public class PearlHelperModule extends Module {
    private static final class Result {
        final List<Vec3d> points = new ArrayList<>();
        Vec3d landing;       // null — не приземлится
        BlockPos block;
        int ticks;
        boolean entityHit;
    }

    private final BoolSetting line = add(new BoolSetting("Траектория в мире", true));
    private final BoolSetting marker = add(new BoolSetting("Метка приземления", true));
    private final BoolSetting hudOn = add(new BoolSetting("Информация в углу", true));
    private final ModeSetting corner = add(new ModeSetting("Угол", "Правый низ", "Правый низ", "Правый верх", "Левый верх", "Левый низ"));
    private final BoolSetting thrown = add(new BoolSetting("Уже брошенные жемчужины", true));
    private final BoolSetting foreign = add(new BoolSetting("Чужие жемчужины", false));
    private final BoolSetting onlyHeld = add(new BoolSetting("Прицел только с жемчугом в руке", true));
    private final ColorSetting color = add(new ColorSetting("Цвет траектории", 0xB06CFF));
    private final ColorSetting colorThrown = add(new ColorSetting("Цвет брошенных", 0xFFC040));

    private Result held;      // расчёт для жемчуга в руке
    private Result mineFlying; // ближайший мой летящий

    public PearlHelperModule() {
        super("Pearl Helper", "Показывает, куда приземлится эндер-жемчуг", Category.PVP);
        enableHudMove();
    }

    @Override public void onDisable() { held = null; mineFlying = null; }

    // ---------- расчёт ----------
    private Result simulate(Vec3d pos, Vec3d vel, Entity ignore, List<Entity> ents) {
        Result r = new Result();
        r.points.add(pos);
        for (int t = 1; t <= 240; t++) {
            Vec3d next = pos.add(vel);
            BlockHitResult bh = mc.world.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, mc.player));
            Vec3d end = next;
            boolean hit = false;
            double best = pos.squaredDistanceTo(next) + 1e-6;
            if (bh.getType() != HitResult.Type.MISS) {
                end = bh.getPos();
                best = pos.squaredDistanceTo(end);
                r.block = bh.getBlockPos();
                hit = true;
            }
            for (Entity e : ents) {
                if (e == ignore) continue;
                Box b = e.getBoundingBox().expand(0.3);
                var o = b.raycast(pos, next);
                if (o.isPresent()) {
                    double d = pos.squaredDistanceTo(o.get());
                    if (d < best) { best = d; end = o.get(); hit = true; r.entityHit = true; r.block = null; }
                }
            }
            r.points.add(end);
            r.ticks = t;
            if (hit) { r.landing = end; return r; }
            pos = next;
            double drag = 0.99;
            FluidState fs = mc.world.getFluidState(BlockPos.ofFloored(pos));
            if (!fs.isEmpty()) drag = 0.8;
            vel = vel.multiply(drag).add(0, -0.03, 0);
            if (pos.y < mc.world.getBottomY() - 64) break;
        }
        return r;
    }

    private List<Entity> candidates() {
        return new ArrayList<>(mc.world.getOtherEntities(mc.player, mc.player.getBoundingBox().expand(96),
                e -> e.canHit() && !(e instanceof EnderPearlEntity)));
    }

    @Override
    public void onTick() {
        if (mc.world == null || mc.player == null) { held = null; mineFlying = null; return; }
        mineFlying = null;
        double best = Double.MAX_VALUE;
        Entity bestE = null;
        for (EnderPearlEntity p : mc.world.getEntitiesByClass(EnderPearlEntity.class, mc.player.getBoundingBox().expand(160), e -> true)) {
            if (p.getOwner() == mc.player) {
                double d = p.squaredDistanceTo(mc.player);
                if (d < best) { best = d; bestE = p; }
            }
        }
        if (bestE != null) mineFlying = simulate(Compat.pos(bestE), bestE.getVelocity(), bestE, candidates());
    }

    private boolean holdingPearl() {
        return mc.player.getMainHandStack().isOf(Items.ENDER_PEARL) || mc.player.getOffHandStack().isOf(Items.ENDER_PEARL);
    }

    private Result computeHeld(float td) {
        var p = mc.player;
        double yaw = Math.toRadians(p.getYaw(td)), pitch = Math.toRadians(p.getPitch(td));
        Vec3d dir = new Vec3d(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)).normalize().multiply(1.5);
        Vec3d pv = p.getVelocity();
        Vec3d vel = dir.add(pv.x, p.isOnGround() ? 0.0 : pv.y, pv.z);
        Vec3d start = new Vec3d(p.getX(), p.getEyeY() - 0.1, p.getZ());
        return simulate(start, vel, p, candidates());
    }

    // ---------- рендер в мире ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3d cp = Compat.cameraPos(WorldCompat.camera(c));
        float td = Compat.tickDelta(mc);

        held = holdingPearl() ? computeHeld(td) : null;
        VertexConsumer vc = vcp.getBuffer(WorldCompat.lines());

        if (held != null) draw(m, vc, cp, held, color.get());
        if (thrown.get()) {
            for (EnderPearlEntity p : mc.world.getEntitiesByClass(EnderPearlEntity.class, mc.player.getBoundingBox().expand(160), e -> true)) {
                boolean mine = p.getOwner() == mc.player;
                if (!mine && !foreign.get()) continue;
                draw(m, vc, cp, simulate(Compat.pos(p), p.getVelocity(), p, candidates()), colorThrown.get());
            }
        }
    }

    private void draw(MatrixStack m, VertexConsumer vc, Vec3d cp, Result r, int rgb) {
        if (line.get()) {
            for (int i = 0; i + 1 < r.points.size(); i++) {
                Vec3d a = r.points.get(i), b = r.points.get(i + 1);
                Lines.line(m, vc, a.x - cp.x, a.y - cp.y, a.z - cp.z, b.x - cp.x, b.y - cp.y, b.z - cp.z, rgb, 255);
            }
        }
        if (marker.get() && r.landing != null) {
            Vec3d l = r.landing;
            double s = 0.25;
            Box b = new Box(l.x - s - cp.x, l.y - 0.02 - cp.y, l.z - s - cp.z, l.x + s - cp.x, l.y + 0.3 - cp.y, l.z + s - cp.z);
            WorldCompat.drawBox(m, vc, b, ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, 1f);
        }
    }

    // ---------- HUD в углу ----------
    private Result hudResult() {
        if (held != null) return held;
        return mineFlying;
    }

    private String[] hudLines(Result r) {
        if (r == null) return new String[0];
        if (r.landing == null) return new String[]{"Pearl Helper", "Не приземлится"};
        Vec3d l = r.landing;
        double dist = Compat.pos(mc.player).distanceTo(l);
        double dx = l.x - mc.player.getX(), dz = l.z - mc.player.getZ();
        // направление относительно взгляда
        double ang = Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYaw();
        ang = ((ang % 360) + 540) % 360 - 180;
        String[] arrows = {"↓", "↙", "←", "↖", "↑", "↗", "→", "↘"};
        String arrow = arrows[Math.floorMod((int) Math.round((ang + 180) / 45.0), 8)];
        String what = r.entityHit ? "в существо" : "на блок";
        return new String[]{
                (held != null ? "Pearl: бросок" : "Pearl: летит") + "  " + arrow,
                String.format(Locale.ROOT, "XYZ: %d %d %d", (int) Math.floor(l.x), (int) Math.floor(l.y), (int) Math.floor(l.z)),
                String.format(Locale.ROOT, "%.1f м · %.1f с · %s", dist, r.ticks / 20.0, what)
        };
    }

    private int[] box(String[] lines) {
        int w = 0;
        for (String s : lines) w = Math.max(w, mc.textRenderer.getWidth(s));
        w += 14;
        int h = lines.length * 11 + 6;
        int sw = Hud.sw(), sh = Hud.sh();
        int x, y;
        switch (corner.get()) {
            case "Левый верх" -> { x = 6; y = 6; }
            case "Левый низ" -> { x = 6; y = sh - h - 30; }
            case "Правый верх" -> { x = sw - w - 6; y = 6; }
            default -> { x = sw - w - 6; y = sh - h - 30; }
        }
        return new int[]{x, y, w, h};
    }

    private static final String[] PREVIEW_LINES = {"Pearl: бросок  ↑", "XYZ: -552 111 51", "12.3 м · 1.6 с · на блок"};

    @Override
    public int[] hudBounds() {
        return box(PREVIEW_LINES);
    }

    @Override
    public void renderHud(DrawContext ctx) {
        // renderHud вызывается менеджером внутри translate(hudOff), поэтому рисуем без своего смещения
        if (HudStyleRuntime.editorPreview()) {
            drawLines(ctx, PREVIEW_LINES);
            return;
        }
        if (!hudOn.get() || mc.player == null) return;
        String[] lines = hudLines(hudResult());
        if (lines.length == 0) return;
        drawLines(ctx, lines);
    }

    private void drawLines(DrawContext ctx, String[] lines) {
        int[] b = box(lines);
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        for (int i = 0; i < lines.length; i++) {
            ctx.drawText(mc.textRenderer, lines[i], b[0] + 8, b[1] + 4 + i * 11, i == 0 ? Theme.ACCENT : Theme.TEXT, true);
        }
    }
}
