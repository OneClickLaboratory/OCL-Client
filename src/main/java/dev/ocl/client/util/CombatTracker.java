package dev.ocl.client.util;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Клиентская статистика боя: цель, комбо, reach, тотемы. Работает без серверного мода. */
public final class CombatTracker {
    public interface PopListener { void onPop(String name, int count, boolean self); }

    public static LivingEntity target;
    public static long targetTime;
    public static int combo, bestCombo;
    public static long lastHit;
    public static double lastReach = -1;

    public static final Map<UUID, Integer> POPS = new LinkedHashMap<>();
    public static final Map<UUID, String> NAMES = new HashMap<>();
    public static PopListener popListener;

    private static int prevHurt;
    private static Object lastWorld;

    private CombatTracker() {}

    public static void init() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (world.isClient() && player == mc.player && entity instanceof LivingEntity le) onAttack(mc, le);
            return ActionResult.PASS;
        });
    }

    private static void onAttack(MinecraftClient mc, LivingEntity le) {
        CombatStats.onAttack(le);
        long now = System.currentTimeMillis();
        if (target != le) combo = 0;
        target = le;
        targetTime = now;

        Vec3d eye = mc.player.getEyePos();
        Vec3d end = eye.add(mc.player.getRotationVec(1f).multiply(8.0));
        Optional<Vec3d> hit = le.getBoundingBox().raycast(eye, end);
        lastReach = hit.map(eye::distanceTo).orElse(eye.distanceTo(le.getBoundingBox().getCenter()));

        // удар в период неуязвимости цели реально не засчитывается
        if (le.hurtTime == 0) {
            combo++;
            bestCombo = Math.max(bestCombo, combo);
            lastHit = now;
        }
    }

    public static void tick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;
        FightLog.tick();
        if (lastWorld != mc.world) {
            CombatStats.reset();
            lastWorld = mc.world;
            POPS.clear();
            NAMES.clear();
            combo = 0;
            target = null;
        }
        int h = mc.player.hurtTime;
        if (h > 0 && prevHurt == 0) combo = 0; // нас ударили — комбо сорвано
        prevHurt = h;
        if (combo > 0 && System.currentTimeMillis() - lastHit > 3000) combo = 0;

        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p.deathTime > 0 || p.isDead()) POPS.remove(p.getUuid());
        }
    }

    /** Вызывается из миксина на статус сущности 35 (сработал тотем бессмертия). */
    public static void onTotemPop(Entity e) {
        if (!(e instanceof PlayerEntity p)) return;
        int n = POPS.merge(p.getUuid(), 1, Integer::sum);
        String name = p.getName().getString();
        NAMES.put(p.getUuid(), name);
        if (popListener != null) popListener.onPop(name, n, p == MinecraftClient.getInstance().player);
    }
}
