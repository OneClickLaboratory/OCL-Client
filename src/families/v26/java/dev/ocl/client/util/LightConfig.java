package dev.ocl.client.util;

import dev.ocl.client.module.render.GlowItemsModule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Настройки меню Game engine → Light (config/oclclient/light.json).
 * Источник света = предмет с ненулевой яркостью. У каждого — свои параметры; есть общие настройки, эффекты, пресеты и профили.
 * Всё, что здесь выставлено, применяет LightRuntime (через GlowItemsModule).
 */
public final class LightConfig {
    private static final String FILE = "light.json";

    /** Где предмет светит. */
    public static final int HAND = 0, OFF = 1, GROUND = 2, FRAME = 3, INV = 4;

    /** Настройки одного источника. */
    public static final class Src {
        public boolean enabled = true;
        // поведение
        public boolean smooth = true;
        public boolean flicker = false;
        public boolean pulse = false;
        public boolean fade = false;
        // где светит
        public boolean inHand = true;
        public boolean offHand = true;
        public boolean onGround = true;     // выброшен, лежит или падает
        public boolean inFrame = true;
        public boolean inInventory = false;
        // эффекты
        public boolean particles = false;
        // интенсивность
        public int brightness = 100;        // % от силы света предмета
        public int radius = 15;             // потолок силы света (≈ радиус в блоках)
        public int color = 0xFFFFE5A0;      // цвет подсветки экрана, частиц и превью

        Src copy() {
            Src s = new Src();
            s.enabled = enabled; s.smooth = smooth; s.flicker = flicker; s.pulse = pulse; s.fade = fade;
            s.inHand = inHand; s.offHand = offHand; s.onGround = onGround; s.inFrame = inFrame; s.inInventory = inInventory;
            s.particles = particles; s.brightness = brightness; s.radius = radius; s.color = color;
            return s;
        }
    }

    /** Общие настройки всей системы. */
    public static final class Global {
        public boolean master = true;
        public boolean autoDetect = true;       // предметы без своих настроек светят по умолчанию
        public boolean dynamicUpdates = true;   // свет следует за игроком; выкл — переставляется реже
        public boolean performance = false;     // режим производительности: без частиц и bloom, редкие пересчёты
        public boolean ignoreOcclusion = false; // можно ставить свет в траву, снег, воду
        public int brightness = 100;
        public int maxLevel = 15;
        public int updateEvery = 2;             // раз в сколько тиков пересчитывать
        public int maxSources = 8;              // максимум одновременных источников в мире (без учёта руки)
        public int quality = 2;                 // 1..3: радиус и частота поиска источников в мире
        public int ambient = 0;                 // 0..3: добавка к силе света
        public String preset = "Balanced";
        // эффекты
        public boolean tint = false;
        public int tintStrength = 40;
        public boolean bloom = false;
        public int bloomStrength = 50;
        public int bloomSoft = 5;
        public int particleRate = 2;            // 1..5 всплесков в секунду
        // собственный движок цветного света и теней (ColoredLight)
        public boolean worldColor = false;      // цветная подсветка поверхностей в мире
        public int worldStrength = 60;
        public boolean shadows = false;         // лучи теней от блоков
        public int shadowSoft = 4;              // 0..10: мягкость полутени (число лучей и их разброс)
    }

    private static final class State {
        Global global = new Global();
        Map<String, Src> src = new LinkedHashMap<>();
        Map<String, Map<String, Src>> profiles = new LinkedHashMap<>();
        String profile = "";
    }

    private static State st;
    private static List<Item> sources;

    private LightConfig() {}

    private static State st() {
        if (st == null) {
            st = DataStore.load(FILE, State.class, new State());
            if (st.global == null) st.global = new Global();
            if (st.src == null) st.src = new LinkedHashMap<>();
            if (st.profiles == null) st.profiles = new LinkedHashMap<>();
            if (st.profile == null) st.profile = "";
        }
        return st;
    }

    public static void save() { DataStore.save(FILE, st()); }

    public static Global global() { return st().global; }

    // ------------------------------------------------------------------ источники

    /** Все предметы, которые умеют светить (яркость > 0). Список строится один раз, новые предметы подхватываются сами. */
    public static List<Item> sources() {
        if (sources == null) {
            List<Item> r = new ArrayList<>();
            for (Item it : BuiltInRegistries.ITEM) {
                if (GlowItemsModule.luminance(it) > 0) r.add(it);
            }
            r.sort((a, b) -> Integer.compare(GlowItemsModule.luminance(b), GlowItemsModule.luminance(a)));
            sources = r;
        }
        return sources;
    }

    public static String id(Item it) { return BuiltInRegistries.ITEM.getKey(it).toString(); }

    public static Src get(Item it) { return st().src.computeIfAbsent(id(it), k -> new Src()); }

    /** Настройки без создания записи (для рантайма). */
    public static Src peek(Item it) {
        Src s = st().src.get(id(it));
        return s != null ? s : DEFAULT;
    }

    public static boolean enabled(Item it) {
        Src s = st().src.get(id(it));
        return s == null ? global().autoDetect : s.enabled;
    }

    public static void reset(Item it) { st().src.remove(id(it)); save(); }

    public static void copy(Item from, Item to) {
        st().src.put(id(to), get(from).copy());
        save();
    }

    /** Категория для фильтра: 1 огонь, 2 блоки, 3 другое. */
    public static int category(Item it) {
        String p = BuiltInRegistries.ITEM.getKey(it).getPath();
        if (p.contains("torch") || p.contains("lantern") || p.contains("campfire") || p.contains("candle")
                || p.contains("fire") || p.contains("lava") || p.contains("blaze") || p.contains("magma")) return 1;
        if (it instanceof net.minecraft.world.item.BlockItem) return 2;
        return 3;
    }

    // ------------------------------------------------------------------ пресеты и профили

    public static final String[] PRESETS = {"Performance", "Balanced", "Quality", "Cinematic"};

    public static void applyPreset(String name) {
        Global g = global();
        g.preset = name;
        switch (name) {
            case "Performance" -> {
                g.updateEvery = 4; g.maxLevel = 12; g.brightness = 90; g.quality = 1; g.maxSources = 4;
                g.performance = true; g.bloom = false; g.tint = false; g.ambient = 0;
                g.worldColor = false; g.shadows = false;
            }
            case "Quality" -> {
                g.updateEvery = 1; g.maxLevel = 15; g.brightness = 100; g.quality = 3; g.maxSources = 16;
                g.performance = false; g.bloom = false; g.tint = false; g.ambient = 0;
                g.worldColor = true; g.worldStrength = 55; g.shadows = true; g.shadowSoft = 3;
            }
            case "Cinematic" -> {
                g.updateEvery = 1; g.maxLevel = 15; g.brightness = 115; g.quality = 3; g.maxSources = 16;
                g.performance = false; g.bloom = true; g.bloomStrength = 60; g.bloomSoft = 8;
                g.tint = true; g.tintStrength = 40; g.ambient = 1;
                g.worldColor = true; g.worldStrength = 75; g.shadows = true; g.shadowSoft = 7;
            }
            default -> {
                g.updateEvery = 2; g.maxLevel = 15; g.brightness = 100; g.quality = 2; g.maxSources = 8;
                g.performance = false; g.bloom = false; g.tint = false; g.ambient = 0;
                g.worldColor = true; g.worldStrength = 50; g.shadows = false;
            }
        }
        save();
    }

    public static List<String> profiles() { return new ArrayList<>(st().profiles.keySet()); }

    public static String currentProfile() { return st().profile; }

    public static void saveProfile(String name) {
        Map<String, Src> snap = new HashMap<>();
        for (Map.Entry<String, Src> e : st().src.entrySet()) snap.put(e.getKey(), e.getValue().copy());
        st().profiles.put(name, snap);
        st().profile = name;
        save();
    }

    public static void loadProfile(String name) {
        Map<String, Src> snap = st().profiles.get(name);
        if (snap == null) return;
        st().src.clear();
        for (Map.Entry<String, Src> e : snap.entrySet()) st().src.put(e.getKey(), e.getValue().copy());
        st().profile = name;
        save();
    }

    public static void deleteProfile(String name) {
        st().profiles.remove(name);
        if (name.equals(st().profile)) st().profile = "";
        save();
    }

    // ------------------------------------------------------------------ рантайм

    private static final Src DEFAULT = new Src();
    private static int shown;
    private static long tickNo;
    private static Src lastSrc;
    private static int lastColor = 0xFFFFE5A0;
    private static boolean lastParticles;

    /** Сила света предмета в данном месте с учётом его и общих настроек (без сглаживания); 0 — не светит. */
    public static int target(ItemStack stack, int where) {
        if (stack == null || stack.isEmpty()) return 0;
        Global g = global();
        if (!g.master) return 0;
        Item it = stack.getItem();
        int base = GlowItemsModule.luminance(it);
        if (base <= 0) return 0;
        Src s = st().src.get(id(it));
        if (s == null) {
            if (!g.autoDetect) return 0;
            s = DEFAULT;
        }
        if (!s.enabled) return 0;
        boolean ok = switch (where) {
            case HAND -> s.inHand;
            case OFF -> s.offHand;
            case GROUND -> s.onGround;
            case FRAME -> s.inFrame;
            default -> s.inInventory;
        };
        if (!ok) return 0;
        int lvl = (int) Math.round(base * (s.brightness / 100.0) * (g.brightness / 100.0));
        lvl = Math.min(lvl, s.radius);
        if (lvl > 0) lvl += g.ambient;
        return Math.max(0, Math.min(Math.min(lvl, g.maxLevel), 15));
    }

    /** Мерцание и пульсация для света, который не сглаживается (выброшенные предметы, рамки). */
    public static int shapeSimple(int want, Src s, int salt) {
        if (want <= 0) return 0;
        return Math.max(1, Math.min(15, want + wobble(want, s, salt)));
    }

    private static int wobble(int want, Src s, int salt) {
        int d = 0;
        if (s.flicker && want > 2) {
            long h = (tickNo + salt) * 0x9E3779B97F4A7C15L;
            if (((h >>> 33) & 7) == 0) d -= 1;
        }
        if (s.pulse && want > 2) d += (int) Math.round(2 * Math.sin((tickNo + salt) * Math.PI * 2 / 40.0));
        return d;
    }

    /**
     * Итоговая сила света у игрока на этот тик: лучший из руки, второй руки и инвентаря,
     * затем мерцание, пульсация, плавность и затухание.
     */
    public static int resolve(ItemStack main, ItemStack off, ItemStack inv) {
        tickNo++;
        int tm = target(main, HAND), to = target(off, OFF), ti = target(inv, INV);
        int want = Math.max(tm, Math.max(to, ti));
        ItemStack best = want <= 0 ? null : (tm == want ? main : to == want ? off : inv);
        Global g = global();

        if (best == null) {
            lastParticles = false;
            if (shown > 0 && lastSrc != null && lastSrc.fade) {
                if (tickNo % 2 == 0) shown--;
                return shown;
            }
            shown = 0;
            return 0;
        }
        Src s = peek(best.getItem());
        lastSrc = s;
        lastColor = s.color;
        lastParticles = s.particles && !g.performance;

        if (g.updateEvery > 1 && tickNo % g.updateEvery != 0 && shown > 0) return shown;
        want = Math.max(1, Math.min(15, want + wobble(want, s, 0)));
        if (s.smooth) {
            if (want > shown) shown++;
            else if (want < shown && tickNo % 2 == 0) shown--;
            if (Math.abs(want - shown) > 4) shown = want;
        } else {
            shown = want;
        }
        return shown;
    }

    public static int shown() { return shown; }
    public static int lastColor() { return lastColor; }
    public static boolean lastParticles() { return lastParticles; }
    public static long tickNo() { return tickNo; }

    public static void stop() { shown = 0; lastSrc = null; lastParticles = false; }
}
