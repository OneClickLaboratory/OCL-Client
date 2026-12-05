package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** Всплывающие цифры урона над существами. Считаются по изменению здоровья, сервер-мод не нужен. */
public class DamageNumbersModule extends Module {
    private static final class Num {
        double x, y, z; String text; int rgb; long born;
    }

    private final BoolSetting heal = add(new BoolSetting("Показывать лечение", false));
    private final BoolSetting mine = add(new BoolSetting("Урон по мне", false));
    private final NumberSetting size = add(new NumberSetting("Размер", 1.0, 0.5, 3.0, 0.1));
    private final NumberSetting life = add(new NumberSetting("Время жизни (мс)", 900, 400, 2500, 100));
    private final NumberSetting range = add(new NumberSetting("Дистанция", 32, 8, 64, 2));

    private final Map<Integer, Float> hp = new HashMap<>();
    private final List<Num> nums = new ArrayList<>();
    private final Random rnd = new Random();
    private Object lastWorld;

    public DamageNumbersModule() { super("Цифры урона", "Всплывающие цифры урона над целями", Category.PVP); }

    @Override
    public void onDisable() { hp.clear(); nums.clear(); }

    @Override
    public void onTick() {
        if (mc.world == null || mc.player == null) return;
        if (lastWorld != mc.world) { lastWorld = mc.world; hp.clear(); nums.clear(); }
        Map<Integer, Float> next = new HashMap<>();
        double r2 = range.get() * range.get();
        for (Entity e : mc.world.getEntities()) {
            if (!(e instanceof LivingEntity le) || e instanceof ArmorStandEntity) continue;
            if (le.squaredDistanceTo(mc.player) > r2) continue;
            float cur = le.getHealth() + le.getAbsorptionAmount();
            Float prev = hp.get(le.getId());
            next.put(le.getId(), cur);
            if (prev == null) continue;
            float d = cur - prev;
            if (Math.abs(d) < 0.05f) continue;
            if (le == mc.player && !mine.get()) continue;
            if (d > 0 && !heal.get()) continue;
            spawn(le, d);
        }
        hp.clear();
        hp.putAll(next);
        if (nums.size() > 64) nums.subList(0, nums.size() - 64).clear();
    }

    private void spawn(LivingEntity e, float delta) {
        Num n = new Num();
        n.x = e.getX() + (rnd.nextDouble() - 0.5) * 0.6;
        n.y = e.getY() + e.getHeight() + 0.2;
        n.z = e.getZ() + (rnd.nextDouble() - 0.5) * 0.6;
        float a = Math.abs(delta);
        String v = a == Math.rint(a) ? String.valueOf((int) a) : String.format(Locale.ROOT, "%.1f", a);
        n.text = (delta > 0 ? "+" : "-") + v;
        n.rgb = delta > 0 ? 0x55FF55 : (a >= 6 ? 0xFF5555 : 0xFFAA33);
        n.born = System.currentTimeMillis();
        nums.add(n);
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (nums.isEmpty() || mc.world == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        TextRenderer tr = mc.textRenderer;
        long now = System.currentTimeMillis();
        double lifeMs = life.get();
        nums.removeIf(n -> now - n.born > lifeMs);
        for (Num n : nums) {
            double t = (now - n.born) / lifeMs;
            int alpha = (int) (255 * (1 - t * t));
            if (alpha < 8) continue;
            double dx = n.x - cp.x, dy = n.y + t * 0.9 - cp.y, dz = n.z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            m.push();
            m.translate(dx, dy, dz);
            m.multiply(cam.getRotation());
            float k = (float) (Math.max(1.0, dist / 8.0) * 0.022 * size.get());
            m.scale(k, -k, k);
            Matrix4f mat = m.peek().getPositionMatrix();
            tr.draw(n.text, -tr.getWidth(n.text) / 2f, 0, (alpha << 24) | n.rgb, false, mat, vcp,
                    TextRenderer.TextLayerType.SEE_THROUGH, 0, 0xF000F0);
            m.pop();
        }
    }
}
