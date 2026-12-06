package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Lines;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
        final List<Vec3> points = new ArrayList<>();
        Vec3 landing;       // null — не приземлится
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
    private Result simulate(Vec3 pos, Vec3 vel, Entity ignore, List<Entity> ents) {
        Result r = new Result();
        r.points.add(pos);
        for (int t = 1; t <= 240; t++) {
            Vec3 next = pos.add(vel);
            BlockHitResult bh = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, mc.player));
            Vec3 end = next;
            boolean hit = false;
            double best = pos.distanceToSqr(next) + 1e-6;
            if (bh.getType() != HitResult.Type.MISS) {
                end = bh.getLocation();
                best = pos.distanceToSqr(end);
                r.block = bh.getBlockPos();
                hit = true;
            }
            for (Entity e : ents) {
                if (e == ignore) continue;
                AABB b = e.getBoundingBox().inflate(0.3);
                var o = b.clip(pos, next);
                if (o.isPresent()) {
                    double d = pos.distanceToSqr(o.get());
                    if (d < best) { best = d; end = o.get(); hit = true; r.entityHit = true; r.block = null; }
                }
            }
            r.points.add(end);
            r.ticks = t;
            if (hit) { r.landing = end; return r; }
            pos = next;
            double drag = 0.99;
            FluidState fs = mc.level.getFluidState(BlockPos.containing(pos));
            if (!fs.isEmpty()) drag = 0.8;
            vel = vel.scale(drag).add(0, -0.03, 0);
            if (pos.y < mc.level.getMinY() - 64) break;
        }
        return r;
    }

    private List<Entity> candidates() {
        return new ArrayList<>(mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(96),
                e -> e.isPickable() && !(e instanceof ThrownEnderpearl)));
    }

    @Override
    public void onTick() {
        if (mc.level == null || mc.player == null) { held = null; mineFlying = null; return; }
        mineFlying = null;
        double best = Double.MAX_VALUE;
        Entity bestE = null;
        for (ThrownEnderpearl p : mc.level.getEntitiesOfClass(ThrownEnderpearl.class, mc.player.getBoundingBox().inflate(160), e -> true)) {
            if (p.getOwner() == mc.player) {
                double d = p.distanceToSqr(mc.player);
                if (d < best) { best = d; bestE = p; }
            }
        }
        if (bestE != null) mineFlying = simulate(Compat.pos(bestE), bestE.getDeltaMovement(), bestE, candidates());
    }

    private boolean holdingPearl() {
        return mc.player.getMainHandItem().is(Items.ENDER_PEARL) || mc.player.getOffhandItem().is(Items.ENDER_PEARL);
    }

    private Result computeHeld(float td) {
        var p = mc.player;
        double yaw = Math.toRadians(p.getViewYRot(td)), pitch = Math.toRadians(p.getViewXRot(td));
        Vec3 dir = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)).normalize().scale(1.5);
        Vec3 pv = p.getDeltaMovement();
        Vec3 vel = dir.add(pv.x, p.onGround() ? 0.0 : pv.y, pv.z);
        Vec3 start = new Vec3(p.getX(), p.getEyeY() - 0.1, p.getZ());
        return simulate(start, vel, p, candidates());
    }

    // ---------- рендер в мире ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.level == null || mc.player == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3 cp = Compat.cameraPos(WorldCompat.camera(c));
        float td = Compat.tickDelta(mc);

        held = holdingPearl() ? computeHeld(td) : null;
        VertexConsumer vc = vcp.getBuffer(WorldCompat.lines());

        if (held != null) draw(m, vc, cp, held, color.get());
        if (thrown.get()) {
            for (ThrownEnderpearl p : mc.level.getEntitiesOfClass(ThrownEnderpearl.class, mc.player.getBoundingBox().inflate(160), e -> true)) {
                boolean mine = p.getOwner() == mc.player;
                if (!mine && !foreign.get()) continue;
                draw(m, vc, cp, simulate(Compat.pos(p), p.getDeltaMovement(), p, candidates()), colorThrown.get());
            }
        }
    }

    private void draw(PoseStack m, VertexConsumer vc, Vec3 cp, Result r, int rgb) {
        if (line.get()) {
            for (int i = 0; i + 1 < r.points.size(); i++) {
                Vec3 a = r.points.get(i), b = r.points.get(i + 1);
                Lines.line(m, vc, a.x - cp.x, a.y - cp.y, a.z - cp.z, b.x - cp.x, b.y - cp.y, b.z - cp.z, rgb, 255);
            }
        }
        if (marker.get() && r.landing != null) {
            Vec3 l = r.landing;
            double s = 0.25;
            AABB b = new AABB(l.x - s - cp.x, l.y - 0.02 - cp.y, l.z - s - cp.z, l.x + s - cp.x, l.y + 0.3 - cp.y, l.z + s - cp.z);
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
        Vec3 l = r.landing;
        double dist = Compat.pos(mc.player).distanceTo(l);
        double dx = l.x - mc.player.getX(), dz = l.z - mc.player.getZ();
        // направление относительно взгляда
        double ang = Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYRot();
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
        for (String s : lines) w = Math.max(w, mc.font.width(s));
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

    @Override
    public int[] hudBounds() {
        String[] sample = {"Pearl: бросок  ↑", "XYZ: -552 111 51", "12.3 м · 1.6 с · на блок"};
        return box(sample);
    }

    @Override
    public void renderHud(GuiGraphicsExtractor ctx) {
        // renderHud вызывается менеджером внутри translate(hudOff), поэтому рисуем без своего смещения
        if (!hudOn.get() || mc.player == null) return;
        String[] lines = hudLines(hudResult());
        if (lines.length == 0) return;
        int[] b = box(lines);
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        for (int i = 0; i < lines.length; i++) {
            ctx.text(mc.font, lines[i], b[0] + 8, b[1] + 4 + i * 11, i == 0 ? Theme.ACCENT : Theme.TEXT, true);
        }
    }
}
