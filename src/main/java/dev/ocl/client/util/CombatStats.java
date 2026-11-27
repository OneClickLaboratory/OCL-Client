package dev.ocl.client.util;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.module.pvp.CombatAnalyticsModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Статистика боёв: точность, криты, спринт-удары, нанесённый и полученный урон. История хранится в файле. */
public final class CombatStats {
    public static final class Fight {
        public long start, end;
        public int swings, attacks, hits, crits, sprintHits, weakHits, hitsTaken, maxCombo, kills;
        public float dealt, taken;
        public String opponent = "";
        public String result = "—";

        public double seconds() { return Math.max(1.0, (end - start) / 1000.0); }
        public double accuracy() { return swings <= 0 ? 0 : Math.min(1.0, hits / (double) swings); }
        public double cps() { return swings / seconds(); }
    }

    private static final class Pending {
        LivingEntity ent;
        int id;
        float hpBefore;
        long time, confirmTime;
        boolean crit, sprint, weak, confirmed;
    }

    public static final List<Fight> HISTORY = new ArrayList<>();
    public static Fight current;
    private static Fight lastFinished;
    private static long lastActivity;
    private static boolean loaded;
    private static LivingEntity opponentEntity;

    private static final List<Pending> PENDING = new ArrayList<>();
    private static final ArrayDeque<Long> RECENT_SWINGS = new ArrayDeque<>();
    private static final ArrayDeque<Long> HIT_TIMES = new ArrayDeque<>();
    private static boolean lastAttackDown;

    private CombatStats() {}

    private static boolean on() {
        CombatAnalyticsModule m = CombatAnalyticsModule.INSTANCE;
        return m != null && m.isEnabled();
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        List<Fight> l = DataStore.load("combat_history.json", new TypeToken<List<Fight>>() {}.getType(), new ArrayList<Fight>());
        if (l != null) HISTORY.addAll(l);
    }

    public static void ensureLoaded() { load(); }

    private static void save() { DataStore.save("combat_history.json", HISTORY); }

    public static void clearHistory() {
        HISTORY.clear();
        lastFinished = null;
        save();
    }

    /** Фактический бой для показа: текущий или недавно закончившийся. */
    public static Fight view(long keepMs) {
        if (current != null) return current;
        if (lastFinished != null && System.currentTimeMillis() - lastFinished.end < keepMs) return lastFinished;
        return null;
    }

    public static int hitsDealtSince(long since) {
        int n = 0;
        for (long t : HIT_TIMES) if (t >= since) n++;
        return n;
    }

    // ---------- события ----------

    /** Каждый кадр: считает нажатия кнопки атаки. */
    public static void frame() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!on() || mc.player == null) return;
        boolean down = mc.currentScreen == null && mc.options.attackKey.isPressed();
        if (down && !lastAttackDown) {
            long now = System.currentTimeMillis();
            RECENT_SWINGS.addLast(now);
            while (!RECENT_SWINGS.isEmpty() && now - RECENT_SWINGS.peekFirst() > 3000) RECENT_SWINGS.pollFirst();
            if (current != null) current.swings++;
        }
        lastAttackDown = down;
    }

    /** Удар по существу (AttackEntityCallback), до ответа сервера. */
    public static void onAttack(LivingEntity le) {
        if (!on()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity p = mc.player;
        if (p == null) return;
        if (CombatAnalyticsModule.INSTANCE.playersOnly() && !(le instanceof PlayerEntity)) return;
        long now = System.currentTimeMillis();
        startIfNeeded(le, now);
        current.attacks++;
        opponentEntity = le;
        lastActivity = now;

        Pending pa = new Pending();
        pa.ent = le;
        pa.id = le.getId();
        pa.hpBefore = le.getHealth() + le.getAbsorptionAmount();
        pa.time = now;
        float cd = p.getAttackCooldownProgress(0.5f);
        pa.weak = cd < 0.9f;
        pa.sprint = p.isSprinting();
        pa.crit = !pa.weak && p.fallDistance > 0 && !p.isOnGround() && !p.isClimbing() && !p.isTouchingWater()
                && !p.hasStatusEffect(StatusEffects.BLINDNESS) && !p.hasVehicle() && !p.isSprinting();
        PENDING.add(pa);
    }

    /** Сервер подтвердил урон по цели, нанесённый нами. */
    public static void onHitConfirmed(LivingEntity le) {
        if (!on() || current == null) return;
        long now = System.currentTimeMillis();
        for (int i = PENDING.size() - 1; i >= 0; i--) {
            Pending pa = PENDING.get(i);
            if (pa.id == le.getId() && !pa.confirmed && now - pa.time < 800) {
                pa.confirmed = true;
                pa.confirmTime = now;
                current.hits++;
                if (pa.crit) current.crits++;
                if (pa.sprint) current.sprintHits++;
                if (pa.weak) current.weakHits++;
                HIT_TIMES.addLast(now);
                while (HIT_TIMES.size() > 200) HIT_TIMES.pollFirst();
                lastActivity = now;
                return;
            }
        }
    }

    /** Мы получили урон (из FightLog). */
    public static void onTaken(FightLog.Hit h, Entity attacker) {
        if (!on()) return;
        long now = System.currentTimeMillis();
        boolean fromPlayer = attacker instanceof PlayerEntity;
        boolean fromLiving = attacker instanceof LivingEntity;
        if (current == null) {
            boolean ok = CombatAnalyticsModule.INSTANCE.playersOnly() ? fromPlayer : fromLiving;
            if (!ok) return;
            startIfNeeded(attacker instanceof LivingEntity le ? le : null, now);
        }
        current.taken += h.amount;
        current.hitsTaken++;
        lastActivity = now;
    }

    public static void onDeath() {
        if (current != null) {
            current.result = "Поражение";
            finish(System.currentTimeMillis());
        }
    }

    // ---------- жизненный цикл боя ----------

    private static void startIfNeeded(LivingEntity opp, long now) {
        load();
        if (current != null) return;
        current = new Fight();
        current.start = now;
        current.end = now;
        current.opponent = opp == null ? "?" : opp.getName().getString();
        for (long t : RECENT_SWINGS) if (now - t <= 3000) current.swings++;
        lastActivity = now;
        lastFinished = null;
    }

    private static void finish(long now) {
        Fight f = current;
        current = null;
        PENDING.clear();
        opponentEntity = null;
        if (f == null) return;
        f.end = Math.max(f.start, lastActivity);
        if (f.attacks + f.hitsTaken == 0) return;
        HISTORY.add(f);
        while (HISTORY.size() > 60) HISTORY.remove(0);
        lastFinished = f;
        save();
    }

    public static void tick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!on() || mc.player == null || mc.world == null) return;
        long now = System.currentTimeMillis();

        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending pa = it.next();
            if (pa.confirmed && now - pa.confirmTime >= 150) {
                float hpNow = pa.ent.isRemoved() || pa.ent.isDead() ? 0f : pa.ent.getHealth() + pa.ent.getAbsorptionAmount();
                if (current != null) current.dealt += Math.max(0f, pa.hpBefore - hpNow);
                it.remove();
            } else if (!pa.confirmed && now - pa.time > 900) {
                it.remove();
            }
        }
        if (current == null) return;
        current.maxCombo = Math.max(current.maxCombo, CombatTracker.combo);

        if (opponentEntity != null && (opponentEntity.isDead() || opponentEntity.getHealth() <= 0f)
                && !current.result.equals("Победа")) {
            current.result = "Победа";
            current.kills++;
            lastActivity = now;
            opponentEntity = null;
        }
        long idle = CombatAnalyticsModule.INSTANCE.idleMs();
        if (now - lastActivity > idle) finish(now);
        else current.end = now;
    }

    public static void reset() {
        current = null;
        PENDING.clear();
        opponentEntity = null;
    }
}
