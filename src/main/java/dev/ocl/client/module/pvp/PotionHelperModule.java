package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.gui.PotionHelperScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Lines;
import dev.ocl.client.util.PotionData;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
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
 * Potion Helper: рецепты зелий (меню по клавише), радиус действия взрывных и туманных зелий
 * и сколько секунд эффекта ты получишь, если бросишь зелье под тем или иным углом.
 *
 * Формулы ванильного взрывного зелья: цели в радиусе 4 блока (по высоте ±2) от точки падения, сила = 1 − расстояние/4,
 * прямое попадание — 100%, длительность = (int)(сила × база + 0.5), эффект короче 1 секунды не накладывается.
 * Бросок: скорость 0.5, направление на 20° выше взгляда, гравитация 0.05, сопротивление воздуха 0.99.
 */
public class PotionHelperModule extends Module {
    public static PotionHelperModule INSTANCE;

    private static final int[] TABLE_PITCHES = {90, 85, 80, 70, 60, 45, 30};

    private record Eff(String name, String id, int ticks, boolean instant, int amp) {}
    private record Row(int pitch, double dist, double power, int ticks) {}
    private record Line(String text, int color) {}

    private static final class Shot {
        final List<Vec3d> points = new ArrayList<>();
        Vec3d landing;
        Entity hit;
    }

    public final KeybindSetting key = add(new KeybindSetting("Клавиша: рецепты зелий", KeybindSetting.NONE));
    private final BoolSetting line = add(new BoolSetting("Траектория в мире", true));
    private final BoolSetting rings = add(new BoolSetting("Кольца радиуса (каждый блок)", true));
    private final BoolSetting hudOn = add(new BoolSetting("Информация в углу", true));
    private final BoolSetting table = add(new BoolSetting("Таблица углов", true));
    private final BoolSetting others = add(new BoolSetting("Показывать других игроков в радиусе", true));
    private final ModeSetting corner = add(new ModeSetting("Угол", "Левый низ", "Правый низ", "Правый верх", "Левый верх", "Левый низ"));
    private final ColorSetting color = add(new ColorSetting("Цвет траектории", 0x5CCFE6));

    private ItemStack held = ItemStack.EMPTY;
    private boolean lingering;
    private List<Eff> effects = List.of();
    private Shot cur;
    private List<Row> rows = List.of();
    private Row best;

    public PotionHelperModule() {
        super("Potion Helper", "Рецепты зелий, радиус действия и сколько секунд эффекта даст бросок под разными углами", Category.PVP);
        INSTANCE = this;
        enableHudMove();
        add(new ButtonSetting("Открыть рецепты зелий", this::openRecipes));
    }

    public void openRecipes() {
        if (mc.player == null) return;
        mc.setScreen(new PotionHelperScreen(mc.currentScreen));
    }

    @Override public void onDisable() { clear(); }

    private void clear() {
        held = ItemStack.EMPTY;
        effects = List.of();
        cur = null;
        rows = List.of();
        best = null;
    }

    // ---------- данные о зелье ----------
    private ItemStack findPotion() {
        ItemStack m = mc.player.getMainHandStack();
        if (m.isOf(Items.SPLASH_POTION) || m.isOf(Items.LINGERING_POTION)) return m;
        ItemStack o = mc.player.getOffHandStack();
        if (o.isOf(Items.SPLASH_POTION) || o.isOf(Items.LINGERING_POTION)) return o;
        return ItemStack.EMPTY;
    }

    private static List<Eff> effectsOf(ItemStack s) {
        List<Eff> r = new ArrayList<>();
        PotionContentsComponent pc = s.get(DataComponentTypes.POTION_CONTENTS);
        if (pc == null) return r;
        for (StatusEffectInstance e : pc.getEffects()) {
            StatusEffect se = e.getEffectType().value();
            String id = e.getEffectType().getKey().map(k -> k.getValue().getPath()).orElse("");
            r.add(new Eff(se.getName().getString(), id, e.getDuration(), se.isInstant(), e.getAmplifier()));
        }
        return r;
    }

    private Eff mainEffect() {
        for (Eff e : effects) if (!e.instant()) return e;
        return effects.isEmpty() ? null : effects.get(0);
    }

    // ---------- расчёт броска ----------
    private Vec3d launchVelocity(float yawDeg, float pitchDeg) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg), up = Math.toRadians(pitchDeg - 20.0);
        Vec3d dir = new Vec3d(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(up), Math.cos(yaw) * Math.cos(pitch)).normalize().multiply(0.5);
        Vec3d pv = mc.player.getVelocity();
        return dir.add(pv.x, mc.player.isOnGround() ? 0.0 : pv.y, pv.z);
    }

    private Vec3d launchPos() {
        return new Vec3d(mc.player.getX(), mc.player.getEyeY() - 0.1, mc.player.getZ());
    }

    private Shot simulate(Vec3d pos, Vec3d vel, List<Entity> ents) {
        Shot r = new Shot();
        r.points.add(pos);
        for (int t = 1; t <= 200; t++) {
            Vec3d next = pos.add(vel);
            BlockHitResult bh = mc.world.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, mc.player));
            Vec3d end = next;
            boolean hit = false;
            double bestD = pos.squaredDistanceTo(next) + 1e-6;
            if (bh.getType() != HitResult.Type.MISS) {
                end = bh.getPos();
                bestD = pos.squaredDistanceTo(end);
                hit = true;
            }
            if (ents != null) {
                for (Entity e : ents) {
                    Box b = e.getBoundingBox().expand(0.3);
                    var o = b.raycast(pos, next);
                    if (o.isPresent()) {
                        double d = pos.squaredDistanceTo(o.get());
                        if (d < bestD) { bestD = d; end = o.get(); hit = true; r.hit = e; }
                    }
                }
            }
            r.points.add(end);
            if (hit) { r.landing = end; return r; }
            pos = next;
            double drag = 0.99;
            FluidState fs = mc.world.getFluidState(BlockPos.ofFloored(pos));
            if (!fs.isEmpty()) drag = 0.8;
            vel = vel.multiply(drag).add(0, -0.05, 0);
            if (pos.y < mc.world.getBottomY() - 64) break;
        }
        return r;
    }

    /** Сила взрывного зелья для существа (0 — вне радиуса). */
    private static double power(Vec3d landing, Entity e, boolean direct) {
        Box b = e.getBoundingBox();
        if (b.minY > landing.y + 2.125 || b.maxY < landing.y - 2.125) return 0;
        if (direct) return 1.0;
        return PotionData.power(Math.sqrt(landing.squaredDistanceTo(Compat.pos(e))));
    }

    private static int ticksFor(Eff e, double power) {
        return e.instant() ? 0 : PotionData.ticks(e.ticks(), power);
    }

    private Row rowFor(float yaw, int pitch) {
        Shot s = simulate(launchPos(), launchVelocity(yaw, pitch), null);
        if (s.landing == null) return new Row(pitch, -1, 0, 0);
        double dist = s.landing.distanceTo(Compat.pos(mc.player));
        double p = power(s.landing, mc.player, false);
        Eff m = mainEffect();
        return new Row(pitch, dist, p, m == null ? 0 : ticksFor(m, p));
    }

    private void computeRows() {
        float yaw = mc.player.getYaw();
        List<Row> r = new ArrayList<>();
        for (int p : TABLE_PITCHES) r.add(rowFor(yaw, p));
        rows = r;
        // лучший угол: грубо через 5°, потом уточняем до 1°
        Row b = null;
        for (int p = 90; p >= 0; p -= 5) {
            Row x = rowFor(yaw, p);
            if (b == null || x.power() > b.power()) b = x;
        }
        if (b != null) {
            int c = b.pitch();
            for (int p = Math.min(90, c + 4); p >= Math.max(0, c - 4); p--) {
                Row x = rowFor(yaw, p);
                if (x.power() > b.power()) b = x;
            }
        }
        best = b;
    }

    @Override
    public void onTick() {
        if (mc.world == null || mc.player == null) { clear(); return; }
        if (key.consumePress(mc.getWindow().getHandle(), mc.currentScreen == null)) openRecipes();
        ItemStack s = findPotion();
        if (s.isEmpty()) { clear(); return; }
        held = s;
        lingering = s.isOf(Items.LINGERING_POTION);
        effects = effectsOf(s);
        if (!table.get() || lingering) { rows = List.of(); best = null; return; }
        computeRows();
    }

    // ---------- рендер в мире ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null || held.isEmpty()) { cur = null; return; }
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3d cp = Compat.cameraPos(WorldCompat.camera(c));
        float td = Compat.tickDelta(mc);

        List<Entity> ents = new ArrayList<>(mc.world.getOtherEntities(mc.player, mc.player.getBoundingBox().expand(64),
                e -> e.canHit() && e instanceof LivingEntity));
        cur = simulate(launchPos(), launchVelocity(mc.player.getYaw(td), mc.player.getPitch(td)), ents);

        VertexConsumer vc = vcp.getBuffer(WorldCompat.lines());
        int rgb = color.get();
        if (line.get()) {
            for (int i = 0; i + 1 < cur.points.size(); i++) {
                Vec3d a = cur.points.get(i), b = cur.points.get(i + 1);
                Lines.line(m, vc, a.x - cp.x, a.y - cp.y, a.z - cp.z, b.x - cp.x, b.y - cp.y, b.z - cp.z, rgb, 255);
            }
        }
        if (cur.landing != null) {
            Vec3d l = cur.landing;
            if (lingering) {
                ring(m, vc, cp, l, 3.0, rgb);
            } else if (rings.get()) {
                for (int r = 1; r <= 4; r++) ring(m, vc, cp, l, r, Hud.ratioColor((float) PotionData.power(r)) & 0xFFFFFF);
            } else {
                ring(m, vc, cp, l, 4.0, rgb);
            }
        }
    }

    private void ring(MatrixStack m, VertexConsumer vc, Vec3d cp, Vec3d center, double radius, int rgb) {
        int n = 48;
        double y = center.y + 0.05;
        for (int i = 0; i < n; i++) {
            double a1 = Math.PI * 2 * i / n, a2 = Math.PI * 2 * (i + 1) / n;
            Lines.line(m, vc,
                    center.x + Math.cos(a1) * radius - cp.x, y - cp.y, center.z + Math.sin(a1) * radius - cp.z,
                    center.x + Math.cos(a2) * radius - cp.x, y - cp.y, center.z + Math.sin(a2) * radius - cp.z, rgb, 255);
        }
    }

    // ---------- текст в углу ----------
    private String effectText(double p) {
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (Eff e : effects) {
            if (shown == 2) break;
            if (shown > 0) sb.append(" · ");
            if (e.instant()) {
                int amt = e.id().equals("instant_health") ? (int) (p * (4 << e.amp()) + 0.5)
                        : e.id().equals("instant_damage") ? (int) (p * (6 << e.amp()) + 0.5) : -1;
                sb.append(e.name()).append(amt >= 0 ? " " + amt + " HP" : String.format(Locale.ROOT, " %d%%", Math.round(p * 100)));
            } else {
                int t = ticksFor(e, p);
                sb.append(e.name()).append(' ').append(t > 0 ? PotionData.time(t) : "—");
            }
            shown++;
        }
        return sb.length() == 0 ? "—" : sb.toString();
    }

    private List<Line> lines() {
        List<Line> r = new ArrayList<>();
        if (held.isEmpty() || mc.player == null) return r;
        r.add(new Line("Potion Helper · " + held.getName().getString(), Theme.ACCENT));

        if (lingering) {
            r.add(new Line("Облако радиусом 3 блока, держится ~30 с", Theme.TEXT_DIM));
            r.add(new Line("Эффект на каждого в облаке: 1/4 длительности", Theme.TEXT_DIM));
            if (cur != null && cur.landing != null) {
                double d = Math.sqrt(cur.landing.squaredDistanceTo(Compat.pos(mc.player)));
                boolean in = d <= 3.0;
                r.add(new Line(String.format(Locale.ROOT, "Бросок сейчас: %.1f м от тебя · %s", d, in ? "ты в облаке" : "ты вне облака"), in ? 0xFF6BE675 : Theme.TEXT));
            }
            return r;
        }

        r.add(new Line("Радиус 4 бл. (по высоте ±2) · сила = 1 − расстояние/4", Theme.TEXT_DIM));
        if (cur == null || cur.landing == null) {
            r.add(new Line("Бросок сейчас: не приземлится", Theme.TEXT));
        } else {
            Vec3d l = cur.landing;
            double d = l.distanceTo(Compat.pos(mc.player));
            double mine = power(l, mc.player, false);
            r.add(new Line(String.format(Locale.ROOT, "Бросок сейчас: %.1f м от тебя (сила %d%%)", d, Math.round(mine * 100)), Theme.TEXT));
            r.add(new Line("Ты: " + effectText(mine), mine > 0 ? 0xFF6BE675 : 0xFFFF6B6B));
            if (others.get() && mc.world != null) {
                int shown = 0;
                for (PlayerEntity p : mc.world.getPlayers()) {
                    if (p == mc.player || shown >= 3) continue;
                    double pw = power(l, p, cur.hit == p);
                    if (pw <= 0) continue;
                    r.add(new Line(p.getName().getString() + ": " + effectText(pw), 0xFFFFC840));
                    shown++;
                }
            }
        }

        if (table.get() && !rows.isEmpty()) {
            r.add(new Line("Угол → до точки → ты получишь:", Theme.TEXT_DIM));
            Eff m = mainEffect();
            for (Row row : rows) {
                String what;
                if (row.dist() < 0) what = "мимо";
                else if (m != null && m.instant()) what = Math.round(row.power() * 100) + "%";
                else what = row.ticks() > 0 ? PotionData.time(row.ticks()) : "—";
                int col = row.dist() < 0 || row.power() <= 0 ? 0xFFFF6B6B : Hud.ratioColor((float) row.power());
                String dist = row.dist() < 0 ? "  —  " : String.format(Locale.ROOT, "%.1f м", row.dist());
                r.add(new Line(String.format(Locale.ROOT, "%2d°  %s  →  %s", row.pitch(), dist, what), col));
            }
            if (best != null && best.dist() >= 0) {
                String what = m != null && m.instant() ? Math.round(best.power() * 100) + "%" : (best.ticks() > 0 ? PotionData.time(best.ticks()) : "—");
                r.add(new Line("Лучший угол: " + best.pitch() + "° → " + what, 0xFF6BE675));
            }
        }
        return r;
    }

    private int[] box(List<Line> lines) {
        int w = 0;
        for (Line s : lines) w = Math.max(w, mc.textRenderer.getWidth(s.text()));
        w += 14;
        int h = lines.size() * 11 + 6;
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

    private List<Line> previewLines() {
        List<Line> sample = new ArrayList<>();
        String[] texts = {"Potion Helper · Взрывное зелье скорости", "Радиус 4 бл. (по высоте ±2) · сила = 1 − расстояние/4",
                "Бросок сейчас: 2.3 м от тебя (сила 43%)", "Ты: Скорость 1:17", "Угол → до точки → ты получишь:",
                "90°  0.2 м  →  2:50", "85°  0.9 м  →  2:19", "80°  1.8 м  →  1:38", "Лучший угол: 90° → 2:50"};
        for (int i = 0; i < texts.length; i++) {
            int color = i == 0 ? Theme.ACCENT : (i == 1 || i == 4 ? Theme.TEXT_DIM : Theme.TEXT);
            sample.add(new Line(texts[i], color));
        }
        return sample;
    }

    @Override
    public int[] hudBounds() {
        return box(previewLines());
    }

    @Override
    public void renderHud(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            drawLines(ctx, previewLines());
            return;
        }
        if (!hudOn.get() || mc.player == null || held.isEmpty()) return;
        List<Line> lines = lines();
        if (lines.isEmpty()) return;
        drawLines(ctx, lines);
    }

    private void drawLines(DrawContext ctx, List<Line> lines) {
        int[] b = box(lines);
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        for (int i = 0; i < lines.size(); i++) {
            ctx.drawText(mc.textRenderer, lines.get(i).text(), b[0] + 8, b[1] + 4 + i * 11, lines.get(i).color(), true);
        }
    }
}
