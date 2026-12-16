package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.NumFmt;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Здоровье над головой игрока/цели: полоска, текст (20/20 или 10/10) или иконки сердец.
 * Большие значения сокращаются (1.2K), иконки не растут бесконечно, невидимых игроков не показывает.
 * Значения берутся из клиентских данных сущности каждый кадр, поэтому урон виден сразу.
 */
public class HealthBarModule extends Module {
    private static final String HEART = "\u2665";
    private static final int RED = 0xFFFF4545, DARK_RED = 0xFF9E2B2B, EMPTY = 0xFF3C3C46, GOLD = 0xFFFFD83A;
    private static final int LIGHT = 0xF000F0;
    private static final float BAR_W = 46f, BAR_H = 5f;

    private final ModeSetting who = add(new ModeSetting("Показывать у", "Игроки", "Игроки", "Игроки и мобы", "Только цель"));
    private final ModeSetting style = add(new ModeSetting("Вид", "Полоска + текст", "Полоска", "Текст", "Полоска + текст", "Сердца"));
    private final ModeSetting unit = add(new ModeSetting("Единицы", "Сердца", "Сердца", "Здоровье"));
    private final ModeSetting format = add(new ModeSetting("Формат", "Текущее/макс", "Текущее/макс", "Только текущее"));
    private final NumberSetting maxIcons = add(new NumberSetting("Макс. иконок сердец", 10, 5, 20, 1));
    private final BoolSetting absorb = add(new BoolSetting("Золотые сердца (поглощение)", true));
    private final BoolSetting through = add(new BoolSetting("Видно сквозь стены", false));
    private final BoolSetting self = add(new BoolSetting("Свой (в 3-м лице)", false));
    private final NumberSetting hold = add(new NumberSetting("Цель после удара (с)", 5, 1, 15, 1));
    private final NumberSetting range = add(new NumberSetting("Дистанция", 48, 8, 128, 2));
    private final NumberSetting size = add(new NumberSetting("Размер", 1.0, 0.5, 2.5, 0.1));

    private static final class Vis { LivingEntity entity; boolean visible; long until; }

    private final Map<Integer, Float> trail = new HashMap<>();
    private final Map<Integer, Vis> visibility = new HashMap<>();
    private Object visWorld;
    private long last = System.nanoTime();

    public HealthBarModule() {
        super("HealthBar", "Здоровье над игроками и целью: полоска, текст или сердца", Category.PVP);
        setEnabled(true);
    }

    @Override public void onDisable() { trail.clear(); visibility.clear(); }

    /** canSee делает рейкаст по блокам, поэтому проверяем видимость не чаще 4 раз в секунду. */
    private boolean canSeeCached(LivingEntity le) {
        long now = System.nanoTime();
        int id = le.getId();
        Vis v = visibility.get(id);
        if (v != null && v.entity == le && now < v.until) return v.visible;
        boolean visible = mc.player.canSee(le);
        if (v == null) {
            if (visibility.size() > 256) visibility.clear();
            v = new Vis();
            visibility.put(id, v);
        }
        v.entity = le;
        v.visible = visible;
        v.until = now + 250_000_000L;
        return visible;
    }

    // ---------- кого показывать ----------
    private boolean accept(LivingEntity le, double r2) {
        if (le instanceof ArmorStandEntity || le.isRemoved() || !le.isAlive() || le.isSpectator()) return false;
        float hp = le.getHealth();
        if (Float.isNaN(hp) || hp <= 0f) return false;
        if (le == mc.player) {
            if (!self.get() || mc.options.getPerspective().isFirstPerson()) return false;
        } else if (!through.get() && !canSeeCached(le)) {
            return false;
        }
        if (le.isInvisibleTo(mc.player)) return false;        // невидимых не показываем
        return le.squaredDistanceTo(mc.player) <= r2;
    }

    private List<LivingEntity> candidates(double r2) {
        List<LivingEntity> out = new ArrayList<>();
        if (who.is("Только цель")) {
            LivingEntity t = CombatTracker.target;
            if (t != null && System.currentTimeMillis() - CombatTracker.targetTime < hold.get() * 1000) {
                if (accept(t, r2)) out.add(t);
            }
            if (mc.targetedEntity instanceof LivingEntity look && look != t && accept(look, r2)) out.add(look);
            return out;
        }
        boolean mobs = who.is("Игроки и мобы");
        for (Entity e : mc.world.getEntities()) {
            if (!(e instanceof LivingEntity le)) continue;
            if (!mobs && !(le instanceof PlayerEntity)) continue;
            if (accept(le, r2)) out.add(le);
        }
        return out;
    }

    // ---------- отрисовка ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null) return;
        if (visWorld != mc.world) {
            visWorld = mc.world;
            visibility.clear();
            trail.clear();
        }
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;

        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        float td = Compat.tickDelta(mc);
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;

        Set<Integer> seen = new HashSet<>();
        double r = range.get();
        for (LivingEntity le : candidates(r * r)) {
            Vec3d pos = le.getLerpedPos(td);
            double dx = pos.x - cp.x, dy = pos.y + le.getHeight() + 0.85 - cp.y, dz = pos.z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            float hp = le.getHealth();
            float max = le.getMaxHealth();
            if (Float.isNaN(max) || max < 0.01f) max = Math.max(hp, 1f);
            float abs = Math.max(0f, le.getAbsorptionAmount());

            int id = le.getId();
            seen.add(id);
            float t = trail.getOrDefault(id, hp);
            if (hp >= t) t = hp;
            else t = Math.max(hp, t - (float) (Math.max(max, 1f) * 0.5 * dt));
            trail.put(id, t);

            m.push();
            m.translate(dx, dy, dz);
            m.multiply(cam.getRotation());
            float k = (float) (Math.max(1.0, dist / 10.0) * 0.02 * size.get());
            m.scale(k, -k, k);
            drawWidget(vcp, m.peek().getPositionMatrix(), hp, max, abs, t);
            m.pop();
        }
        trail.keySet().retainAll(seen);
    }

    private void drawWidget(VertexConsumerProvider vcp, Matrix4f mat, float hp, float max, float abs, float trailHp) {
        TextRenderer tr = mc.textRenderer;
        String st = style.get();

        if (st.equals("Полоска")) {
            bar(vcp, mat, -BAR_H, hp, max, abs, trailHp);
        } else if (st.equals("Текст")) {
            textRow(vcp, mat, tr, -9f, hp, max, abs);
        } else if (st.equals("Полоска + текст")) {
            bar(vcp, mat, -BAR_H, hp, max, abs, trailHp);
            textRow(vcp, mat, tr, -15f, hp, max, abs);
        } else { // Сердца
            int n = (int) Math.ceil(max / 2f);
            if (n <= maxIcons.get()) hearts(vcp, mat, tr, hp, abs, n);
            else textRow(vcp, mat, tr, -9f, hp, max, abs); // слишком много сердец — сжимаем в текст
        }
    }

    private void bar(VertexConsumerProvider vcp, Matrix4f mat, float y, float hp, float max, float abs, float trailHp) {
        float x = -BAR_W / 2f;
        float ratio = clamp01(hp / max);
        float trailRatio = clamp01(trailHp / max);
        float absRatio = clamp01(abs / max);

        VertexConsumer vc = vcp.getBuffer(WorldCompat.textBgSeeThrough());
        quad(vc, mat, x - 1, y - 1, x + BAR_W + 1, y + BAR_H + 1, 0xC0000000);
        quad(vc, mat, x, y, x + BAR_W, y + BAR_H, 0xFF22222A);
        if (trailRatio > ratio) quad(vc, mat, x, y, x + BAR_W * trailRatio, y + BAR_H, 0xFFE0A030);
        if (ratio > 0f) quad(vc, mat, x, y, x + BAR_W * ratio, y + BAR_H, Hud.ratioColor(ratio));
        if (absorb.get() && absRatio > 0f) quad(vc, mat, x, y, x + BAR_W * absRatio, y + 1.6f, GOLD);
    }

    private void textRow(VertexConsumerProvider vcp, Matrix4f mat, TextRenderer tr, float y, float hp, float max, float abs) {
        double u = unit.is("Сердца") ? 0.5 : 1.0;
        String cur = NumFmt.compact(hp * u);
        String mx = format.is("Текущее/макс") ? "/" + NumFmt.compact(max * u) : "";
        String ab = absorb.get() && abs > 0f ? " +" + NumFmt.compact(abs * u) : "";

        String icon = HEART + " ";
        float total = tr.getWidth(icon) + tr.getWidth(cur) + tr.getWidth(mx) + tr.getWidth(ab);
        float x = -total / 2f;
        x = put(vcp, mat, tr, icon, x, y, RED);
        x = put(vcp, mat, tr, cur, x, y, 0xFFFFFFFF);
        x = put(vcp, mat, tr, mx, x, y, 0xFFB5B5BD);
        put(vcp, mat, tr, ab, x, y, GOLD);
    }

    private void hearts(VertexConsumerProvider vcp, Matrix4f mat, TextRenderer tr, float hp, float abs, int n) {
        int step = tr.getWidth(HEART) + 1;
        float x0 = -(n * step - 1) / 2f;
        int full = (int) Math.floor(hp / 2f);
        boolean half = hp - full * 2f >= 1f;
        for (int i = 0; i < n; i++) {
            int col = i < full ? RED : (i == full && half ? DARK_RED : EMPTY);
            put(vcp, mat, tr, HEART, x0 + i * step, -9f, col);
        }
        int gold = absorb.get() ? Math.min(n, (int) Math.ceil(abs / 2f)) : 0;
        for (int i = 0; i < gold; i++) put(vcp, mat, tr, HEART, x0 + i * step, -18f, GOLD);
    }

    private float put(VertexConsumerProvider vcp, Matrix4f mat, TextRenderer tr, String s, float x, float y, int color) {
        if (s.isEmpty()) return x;
        tr.draw(s, x, y, color, false, mat, vcp, TextRenderer.TextLayerType.SEE_THROUGH, 0x40000000, LIGHT);
        return x + tr.getWidth(s);
    }

    private static void quad(VertexConsumer vc, Matrix4f mat, float x1, float y1, float x2, float y2, int argb) {
        vc.vertex(mat, x1, y1, 0f).color(argb).light(LIGHT);
        vc.vertex(mat, x1, y2, 0f).color(argb).light(LIGHT);
        vc.vertex(mat, x2, y2, 0f).color(argb).light(LIGHT);
        vc.vertex(mat, x2, y1, 0f).color(argb).light(LIGHT);
    }

    private static float clamp01(float v) {
        return Float.isNaN(v) ? 0f : Math.max(0f, Math.min(1f, v));
    }
}
