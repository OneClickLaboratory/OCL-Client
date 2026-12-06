package dev.ocl.client.util;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Журнал полученного урона и здоровья игрока. Основа для Death Recap и Combat Analytics.
 * Источник и оружие берутся из пакета урона (EntityDamageS2CPacket), величина — из изменения здоровья.
 */
public final class FightLog {
    public static final class Hit {
        public long time;
        public float amount, hpAfter;
        public String type = "unknown", typeRu = "Урон", attacker = "";
        public ItemStack weapon = ItemStack.EMPTY;
        public double dist = -1;
        public int armor, ping;
    }

    public static final class Report {
        public long deathTime;
        public String killer = "", cause = "";
        public List<Hit> hits = new ArrayList<>();
        public long[] ts = new long[0];
        public float[] hp = new float[0];
        public float total;
        public long fightMs;
        public int ping, popped, hitsDealt;
        public int gapples, egapples, totems, pearls, potions;
        public boolean totemInHand;
        /** Остаток прочности (в процентах) по слотам: шлем, нагрудник, поножи, ботинки; -1 — нет брони. */
        public int[] armorPct = {-1, -1, -1, -1};
        public int armorPoints;
    }

    private record Sample(long t, float hp) {}

    public static final ArrayDeque<Hit> RECEIVED = new ArrayDeque<>();
    private static final ArrayDeque<Sample> SAMPLES = new ArrayDeque<>();
    public static Report last;

    private static float prevHp = -1;
    private static boolean dead;
    private static DamageSource pendingSrc;
    private static long pendingTime;
    private static Object lastWorld;

    private FightLog() {}

    /** Из миксина на ClientPlayNetworkHandler.onEntityDamage (главный поток). */
    public static void onDamagePacket(ClientboundDamageEventPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Entity e = mc.level.getEntity(p.entityId());
        if (e == null) return;
        DamageSource src;
        try {
            src = p.getSource(mc.level);
        } catch (Exception ex) {
            return;
        }
        if (e == mc.player) {
            pendingSrc = src;
            pendingTime = System.currentTimeMillis();
        } else if (src.getEntity() == mc.player && e instanceof LivingEntity le) {
            CombatStats.onHitConfirmed(le);
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null) return;
        long now = System.currentTimeMillis();
        if (lastWorld != mc.level) {
            lastWorld = mc.level;
            RECEIVED.clear();
            SAMPLES.clear();
            prevHp = -1;
            dead = false;
        }
        float cur = p.getHealth() + p.getAbsorptionAmount();
        SAMPLES.addLast(new Sample(now, cur));
        while (!SAMPLES.isEmpty() && now - SAMPLES.peekFirst().t > 20000) SAMPLES.pollFirst();

        if (prevHp >= 0 && cur < prevHp - 0.01f) record(p, prevHp - cur, cur, now);
        prevHp = cur;

        boolean isDead = p.isDeadOrDying() || p.getHealth() <= 0f;
        if (isDead && !dead) {
            dead = true;
            buildReport(p, now);
        } else if (!isDead) {
            dead = false;
        }
    }

    private static void record(Player p, float amount, float hpAfter, long now) {
        Hit h = new Hit();
        h.time = now;
        h.amount = amount;
        h.hpAfter = Math.max(0f, hpAfter);
        DamageSource s = (pendingSrc != null && now - pendingTime < 600) ? pendingSrc : null;
        if (s != null) {
            h.type = s.type().msgId();
            h.typeRu = ruType(h.type);
            Entity a = s.getEntity();
            Entity d = s.getDirectEntity();
            if (a != null) {
                h.attacker = a.getName().getString();
                h.dist = a.distanceTo(p);
                if (a instanceof LivingEntity la) h.weapon = la.getMainHandItem().copy();
            } else if (d != null) {
                h.attacker = d.getName().getString();
            }
            pendingSrc = null;
        }
        h.armor = p.getArmorValue();
        h.ping = ping(p);
        RECEIVED.addLast(h);
        while (RECEIVED.size() > 60) RECEIVED.pollFirst();
        CombatStats.onTaken(h, s != null ? s.getEntity() : null);
    }

    private static int ping(Player p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) return 0;
        PlayerInfo e = mc.getConnection().getPlayerInfo(p.getUUID());
        return e == null ? 0 : e.getLatency();
    }

    private static void buildReport(Player p, long now) {
        Report r = new Report();
        r.deathTime = now;
        for (Hit h : RECEIVED) if (now - h.time <= 10000) r.hits.add(h);
        if (!r.hits.isEmpty()) {
            Hit lastHit = r.hits.get(r.hits.size() - 1);
            r.killer = lastHit.attacker.isEmpty() ? lastHit.typeRu : lastHit.attacker;
            r.cause = lastHit.typeRu;
            for (Hit h : r.hits) r.total += h.amount;
            r.fightMs = lastHit.time - r.hits.get(0).time;
        }
        List<Sample> ss = new ArrayList<>();
        for (Sample s : SAMPLES) if (now - s.t <= 15000) ss.add(s);
        r.ts = new long[ss.size()];
        r.hp = new float[ss.size()];
        for (int i = 0; i < ss.size(); i++) { r.ts[i] = ss.get(i).t; r.hp[i] = ss.get(i).hp; }

        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty() || i >= 36 && i <= 39) continue;
            int n = s.getCount();
            if (s.is(Items.GOLDEN_APPLE)) r.gapples += n;
            else if (s.is(Items.ENCHANTED_GOLDEN_APPLE)) r.egapples += n;
            else if (s.is(Items.TOTEM_OF_UNDYING)) r.totems += n;
            else if (s.is(Items.ENDER_PEARL)) r.pearls += n;
            else if (s.is(Items.POTION) || s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION)) r.potions += n;
        }
        r.totemInHand = p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || p.getMainHandItem().is(Items.TOTEM_OF_UNDYING);
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            ItemStack s = p.getItemBySlot(slots[i]);
            if (!s.isEmpty() && s.isDamageableItem() && s.getMaxDamage() > 0) {
                r.armorPct[i] = Math.round(100f * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage());
            }
        }
        r.armorPoints = p.getArmorValue();
        r.ping = ping(p);
        r.popped = CombatTracker.POPS.getOrDefault(p.getUUID(), 0);
        r.hitsDealt = CombatStats.hitsDealtSince(now - 10000);
        last = r;
        CombatStats.onDeath();
        dev.ocl.client.module.pvp.DeathRecapModule.onReport(r);
        dev.ocl.client.module.misc.QuickReportModule.onReport(r);
    }

    public static String ruType(String id) {
        if (id == null) return "Урон";
        return switch (id) {
            case "player", "mob", "mob_attack_no_aggro" -> "Удар";
            case "arrow" -> "Стрела";
            case "trident" -> "Трезубец";
            case "thrown" -> "Бросок";
            case "explosion", "explosion.player", "badRespawnPoint" -> "Взрыв";
            case "fall" -> "Падение";
            case "flyIntoWall" -> "Удар об стену";
            case "lava" -> "Лава";
            case "inFire", "onFire", "hotFloor" -> "Огонь";
            case "drown" -> "Утопление";
            case "magic", "indirectMagic" -> "Магия / зелье";
            case "wither" -> "Иссушение";
            case "starve" -> "Голод";
            case "thorns" -> "Шипы";
            case "outOfWorld" -> "Пустота";
            case "fireball", "onFire.player" -> "Огненный шар";
            case "cactus", "sweetBerryBush", "stalagmite" -> "Колючки";
            case "anvil", "fallingBlock" -> "Падающий блок";
            case "lightningBolt" -> "Молния";
            case "inWall" -> "Удушье";
            default -> id;
        };
    }
}
