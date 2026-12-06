package dev.ocl.client.util;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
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
            Minecraft mc = Minecraft.getInstance();
            if (world.isClientSide() && player == mc.player && entity instanceof LivingEntity le) onAttack(mc, le);
            return InteractionResult.PASS;
        });
    }

    private static void onAttack(Minecraft mc, LivingEntity le) {
        CombatStats.onAttack(le);
        long now = System.currentTimeMillis();
        if (target != le) combo = 0;
        target = le;
        targetTime = now;

        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getViewVector(1f).scale(8.0));
        Optional<Vec3> hit = le.getBoundingBox().clip(eye, end);
        lastReach = hit.map(eye::distanceTo).orElse(eye.distanceTo(le.getBoundingBox().getCenter()));

        // удар в период неуязвимости цели реально не засчитывается
        if (le.hurtTime == 0) {
            combo++;
            bestCombo = Math.max(bestCombo, combo);
            lastHit = now;
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        FightLog.tick();
        if (lastWorld != mc.level) {
            CombatStats.reset();
            lastWorld = mc.level;
            POPS.clear();
            NAMES.clear();
            combo = 0;
            target = null;
        }
        int h = mc.player.hurtTime;
        if (h > 0 && prevHurt == 0) combo = 0; // нас ударили — комбо сорвано
        prevHurt = h;
        if (combo > 0 && System.currentTimeMillis() - lastHit > 3000) combo = 0;

        for (Player p : mc.level.players()) {
            if (p.deathTime > 0 || p.isDeadOrDying()) POPS.remove(p.getUUID());
        }
    }

    /** Вызывается из миксина на статус сущности 35 (сработал тотем бессмертия). */
    public static void onTotemPop(Entity e) {
        if (!(e instanceof Player p)) return;
        int n = POPS.merge(p.getUUID(), 1, Integer::sum);
        String name = p.getName().getString();
        NAMES.put(p.getUUID(), name);
        if (popListener != null) popListener.onPop(name, n, p == Minecraft.getInstance().player);
    }
}
