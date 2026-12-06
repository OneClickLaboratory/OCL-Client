package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.gui.PotionHelperScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Lines;
import dev.ocl.client.util.PotionData;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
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
        final List<Vec3> points = new ArrayList<>();
        Vec3 landing;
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
        Mc26.setScreen(new PotionHelperScreen(Mc26.screen()));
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
        ItemStack m = mc.player.getMainHandItem();
        if (m.is(Items.SPLASH_POTION) || m.is(Items.LINGERING_POTION)) return m;
        ItemStack o = mc.player.getOffhandItem();
        if (o.is(Items.SPLASH_POTION) || o.is(Items.LINGERING_POTION)) return o;
        return ItemStack.EMPTY;
    }

    private static List<Eff> effectsOf(ItemStack s) {
        List<Eff> r = new ArrayList<>();
        PotionContents pc = s.get(DataComponents.POTION_CONTENTS);
        if (pc == null) return r;
        for (MobEffectInstance e : pc.getAllEffects()) {
            MobEffect se = e.getEffect().value();
            String id = e.getEffect().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
            r.add(new Eff(se.getDisplayName().getString(), id, e.getDuration(), se.isInstantaneous(), e.getAmplifier()));
        }
        return r;
    }

    private Eff mainEffect() {
        for (Eff e : effects) if (!e.instant()) return e;
        return effects.isEmpty() ? null : effects.get(0);
    }

    // ---------- расчёт броска ----------
    private Vec3 launchVelocity(float yawDeg, float pitchDeg) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg), up = Math.toRadians(pitchDeg - 20.0);
        Vec3 dir = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(up), Math.cos(yaw) * Math.cos(pitch)).normalize().scale(0.5);
        Vec3 pv = mc.player.getDeltaMovement();
        return dir.add(pv.x, mc.player.onGround() ? 0.0 : pv.y, pv.z);
    }

    private Vec3 launchPos() {
        return new Vec3(mc.player.getX(), mc.player.getEyeY() - 0.1, mc.player.getZ());
    }

    private Shot simulate(Vec3 pos, Vec3 vel, List<Entity> ents) {
        Shot r = new Shot();
        r.points.add(pos);
        for (int t = 1; t <= 200; t++) {
            Vec3 next = pos.add(vel);
            BlockHitResult bh = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, mc.player));
            Vec3 end = next;
            boolean hit = false;
            double bestD = pos.distanceToSqr(next) + 1e-6;
            if (bh.getType() != HitResult.Type.MISS) {
                end = bh.getLocation();
                bestD = pos.distanceToSqr(end);
                hit = true;
            }
            if (ents != null) {
                for (Entity e : ents) {
                    AABB b = e.getBoundingBox().inflate(0.3);
                    var o = b.clip(pos, next);
                    if (o.isPresent()) {
                        double d = pos.distanceToSqr(o.get());
                        if (d < bestD) { bestD = d; end = o.get(); hit = true; r.hit = e; }
                    }
                }
            }
            r.points.add(end);
            if (hit) { r.landing = end; return r; }
            pos = next;
            double drag = 0.99;
            FluidState fs = mc.level.getFluidState(BlockPos.containing(pos));
            if (!fs.isEmpty()) drag = 0.8;
            vel = vel.scale(drag).add(0, -0.05, 0);
            if (pos.y < mc.level.getMinY() - 64) break;
        }
        return r;
    }

    /** Сила взрывного зелья для существа (0 — вне радиуса). */
    private static double power(Vec3 landing, Entity e, boolean direct) {
        AABB b = e.getBoundingBox();
        if (b.minY > landing.y + 2.125 || b.maxY < landing.y - 2.125) return 0;
        if (direct) return 1.0;
        return PotionData.power(Math.sqrt(landing.distanceToSqr(Compat.pos(e))));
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
        float yaw = mc.player.getYRot();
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
        if (mc.level == null || mc.player == null) { clear(); return; }
        if (key.consumePress(mc.getWindow().handle(), Mc26.screen() == null)) openRecipes();
        ItemStack s = findPotion();
        if (s.isEmpty()) { clear(); return; }
        held = s;
        lingering = s.is(Items.LINGERING_POTION);
        effects = effectsOf(s);
        if (!table.get() || lingering) { rows = List.of(); best = null; return; }
        computeRows();
    }

    // ---------- рендер в мире ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.level == null || mc.player == null || held.isEmpty()) { cur = null; return; }
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3 cp = Compat.cameraPos(WorldCompat.camera(c));
        float td = Compat.tickDelta(mc);

        List<Entity> ents = new ArrayList<>(mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(64),
                e -> e.isPickable() && e instanceof LivingEntity));
        cur = simulate(launchPos(), launchVelocity(mc.player.getViewYRot(td), mc.player.getViewXRot(td)), ents);

        VertexConsumer vc = vcp.getBuffer(WorldCompat.lines());
        int rgb = color.get();
        if (line.get()) {
            for (int i = 0; i + 1 < cur.points.size(); i++) {
                Vec3 a = cur.points.get(i), b = cur.points.get(i + 1);
                Lines.line(m, vc, a.x - cp.x, a.y - cp.y, a.z - cp.z, b.x - cp.x, b.y - cp.y, b.z - cp.z, rgb, 255);
            }
        }
        if (cur.landing != null) {
            Vec3 l = cur.landing;
            if (lingering) {
                ring(m, vc, cp, l, 3.0, rgb);
            } else if (rings.get()) {
                for (int r = 1; r <= 4; r++) ring(m, vc, cp, l, r, Hud.ratioColor((float) PotionData.power(r)) & 0xFFFFFF);
            } else {
                ring(m, vc, cp, l, 4.0, rgb);
            }
        }
    }

    private void ring(PoseStack m, VertexConsumer vc, Vec3 cp, Vec3 center, double radius, int rgb) {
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
        r.add(new Line("Potion Helper · " + held.getHoverName().getString(), Theme.ACCENT));

        if (lingering) {
            r.add(new Line("Облако радиусом 3 блока, держится ~30 с", Theme.TEXT_DIM));
            r.add(new Line("Эффект на каждого в облаке: 1/4 длительности", Theme.TEXT_DIM));
            if (cur != null && cur.landing != null) {
                double d = Math.sqrt(cur.landing.distanceToSqr(Compat.pos(mc.player)));
                boolean in = d <= 3.0;
                r.add(new Line(String.format(Locale.ROOT, "Бросок сейчас: %.1f м от тебя · %s", d, in ? "ты в облаке" : "ты вне облака"), in ? 0xFF6BE675 : Theme.TEXT));
            }
            return r;
        }

        r.add(new Line("Радиус 4 бл. (по высоте ±2) · сила = 1 − расстояние/4", Theme.TEXT_DIM));
        if (cur == null || cur.landing == null) {
            r.add(new Line("Бросок сейчас: не приземлится", Theme.TEXT));
        } else {
            Vec3 l = cur.landing;
            double d = l.distanceTo(Compat.pos(mc.player));
            double mine = power(l, mc.player, false);
            r.add(new Line(String.format(Locale.ROOT, "Бросок сейчас: %.1f м от тебя (сила %d%%)", d, Math.round(mine * 100)), Theme.TEXT));
            r.add(new Line("Ты: " + effectText(mine), mine > 0 ? 0xFF6BE675 : 0xFFFF6B6B));
            if (others.get() && mc.level != null) {
                int shown = 0;
                for (Player p : mc.level.players()) {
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
        for (Line s : lines) w = Math.max(w, mc.font.width(s.text()));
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

    @Override
    public int[] hudBounds() {
        List<Line> sample = new ArrayList<>();
        for (String s : new String[]{"Potion Helper · Взрывное зелье скорости", "Радиус 4 бл. (по высоте ±2) · сила = 1 − расстояние/4",
                "Бросок сейчас: 2.3 м от тебя (сила 43%)", "Ты: Скорость 1:17", "Угол → до точки → ты получишь:",
                "90°  0.2 м  →  2:50", "85°  0.9 м  →  2:19", "80°  1.8 м  →  1:38", "Лучший угол: 90° → 2:50"}) sample.add(new Line(s, Theme.TEXT));
        return box(sample);
    }

    @Override
    public void renderHud(GuiGraphicsExtractor ctx) {
        if (!hudOn.get() || mc.player == null || held.isEmpty()) return;
        List<Line> lines = lines();
        if (lines.isEmpty()) return;
        int[] b = box(lines);
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        for (int i = 0; i < lines.size(); i++) {
            ctx.text(mc.font, lines.get(i).text(), b[0] + 8, b[1] + 4 + i * 11, lines.get(i).color(), true);
        }
    }
}
