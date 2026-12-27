package dev.ocl.client.cosmetics;

import dev.ocl.client.cloud.OclCloud;
import dev.ocl.client.util.DataStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Косметика: каталог плащей, бандан и щитов и то, что сейчас надето.
 * Локальный выбор хранится в config/oclclient/cosmetics.json, а при входе в OCL-аккаунт
 * синхронизируется с облаком (облачные предметы приходят из каталога).
 */
public final class Cosmetics {
    /** texture — текстура на модель; icon — картинка для меню (iconW×iconH пикселей); tier — Tier Ⅰ–Ⅲ; premiumOnly — по подписке/покупке. */
    public record Item(String id, String title, Identifier texture, Identifier icon, int iconW, int iconH, int tier, boolean premiumOnly) {}

    /** Набор косметики другого игрока (id предметов по слотам; "" — пусто). */
    public static final class Equipped {
        public final String cape, bandana, shield;
        public Equipped(String cape, String bandana, String shield) {
            this.cape = cape == null ? "" : cape;
            this.bandana = bandana == null ? "" : bandana;
            this.shield = shield == null ? "" : shield;
        }
    }

    private static Identifier tex(String path) { return Identifier.of("oclclient", "textures/cosmetics/" + path); }

    private static final List<Item> BUNDLED_CAPES = List.of(
            new Item("cape_usa", "Флаг США", tex("cape_usa.png"), tex("icons/cape_usa.png"), 80, 128, 1, true),
            new Item("cape_white", "Белый", tex("cape_white.png"), tex("icons/cape_white.png"), 80, 128, 1, true),
            new Item("cape_gold", "Золотой", tex("cape_gold.png"), tex("icons/cape_gold.png"), 80, 128, 1, true),
            new Item("cape_aurora", "Северное сияние", tex("anim/cape_aurora_0.png"), tex("icons/cape_aurora.png"), 80, 128, 3, true));

    // Банданы вырезаны из каталога (PNG и рендерер оставлены, при необходимости вернуть — раскомментировать).
    private static final List<Item> BUNDLED_BANDANAS = List.of(
            // new Item("bandana_usa", "Флаг США", tex("bandana_usa.png"), tex("icons/bandana_usa.png"), 128, 64, 1, true),
            // new Item("bandana_white", "Белая", tex("bandana_white.png"), tex("icons/bandana_white.png"), 128, 64, 1, true),
            // new Item("bandana_diamond", "Алмазная", tex("bandana_diamond.png"), tex("icons/bandana_diamond.png"), 128, 64, 2, true)
    );

    private static final List<Item> BUNDLED_SHIELDS = List.of(
            new Item("shield_white", "Белый", tex("shield_white.png"), tex("icons/shield_white.png"), 80, 128, 1, true),
            new Item("shield_usa", "Флаг США", tex("shield_usa.png"), tex("icons/shield_usa.png"), 80, 128, 1, true),
            new Item("shield_amethyst", "Аметистовый", tex("shield_amethyst.png"), tex("icons/shield_amethyst.png"), 80, 128, 3, true),
            new Item("shield_aurora", "Сияние Авроры", tex("anim/shield_aurora_0.png"), tex("icons/shield_aurora.png"), 80, 128, 3, true));

    /** Актуальные списки предметов (встроенные + загруженные из облака). Меняются только в главном потоке. */
    public static List<Item> CAPES = new ArrayList<>(BUNDLED_CAPES);
    public static List<Item> BANDANAS = new ArrayList<>(BUNDLED_BANDANAS);
    public static List<Item> SHIELDS = new ArrayList<>(BUNDLED_SHIELDS);

    private static final class State {
        String cape = "";
        String bandana = "";
        String shield = "";
    }

    private static State state;
    private static Runnable changeListener;
    private static volatile Map<String, Equipped> remote = Map.of();
    private static final ThreadLocal<Deque<String>> SHIELD_CTX = ThreadLocal.withInitial(ArrayDeque::new);

    private Cosmetics() {}

    public static synchronized void setChangeListener(Runnable listener) {
        changeListener = listener;
    }

    private static State st() {
        if (state == null) {
            state = DataStore.load("cosmetics.json", State.class, new State());
            if (state == null) state = new State();
            if (state.cape == null) state.cape = "";
            if (state.bandana == null) state.bandana = "";
            if (state.shield == null) state.shield = "";
            String c = normalizeId("cape", state.cape);
            String b = normalizeId("bandana", state.bandana);
            String s = normalizeId("shield", state.shield);
            if (!c.equals(state.cape) || !b.equals(state.bandana) || !s.equals(state.shield)) {
                state.cape = c;
                state.bandana = b;
                state.shield = s;
                DataStore.save("cosmetics.json", state);
            }
        }
        return state;
    }

    /** Старые id без слота (usa/white) превращаются в cape_usa, bandana_white и т.п. */
    public static String normalizeId(String slot, String id) {
        String v = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) return "";
        if ("usa".equals(v) || "white".equals(v)) return slot + "_" + v;
        return v;
    }

    private static Item find(List<Item> list, String id) {
        if (id == null || id.isEmpty()) return null;
        for (Item i : list) if (i.id().equals(id)) return i;
        return null;
    }

    public static String equippedCapeId() { return st().cape; }
    public static String equippedBandanaId() { return st().bandana; }
    public static String equippedShieldId() { return st().shield; }

    /** Косметика на своём скине действует только при входе в OCL-аккаунт; без входа она снята. */
    public static boolean activeInAccount() {
        return OclCloud.loggedIn();
    }

    public static Item cape() { return activeInAccount() ? find(CAPES, st().cape) : null; }
    public static Item bandana() { return activeInAccount() ? find(BANDANAS, st().bandana) : null; }
    public static Item shield() { return activeInAccount() ? find(SHIELDS, st().shield) : null; }

    public static Item capeById(String id) { return find(CAPES, normalizeId("cape", id)); }
    public static Item bandanaById(String id) { return find(BANDANAS, normalizeId("bandana", id)); }
    public static Item shieldById(String id) { return find(SHIELDS, normalizeId("shield", id)); }

    /** Найти предмет каталога по точному id в любом слоте. */
    public static Item byId(String id) {
        if (id == null || id.isEmpty()) return null;
        Item it = find(CAPES, id);
        if (it == null) it = find(BANDANAS, id);
        if (it == null) it = find(SHIELDS, id);
        return it;
    }

    /** Встроенный (локальный) предмет мода — его ресурсы лежат в jar, а не скачиваются из облака. */
    public static boolean isBundled(String id) {
        if (id == null || id.isEmpty()) return false;
        return find(BUNDLED_CAPES, id) != null
                || find(BUNDLED_BANDANAS, id) != null
                || find(BUNDLED_SHIELDS, id) != null;
    }

    /** Покадровая анимация новых предметов Tier 3: 8 кадров PNG с шагом 140 мс (textures/cosmetics/anim/{id}_{0..7}.png). */
    public static final int ANIM_FRAMES = 8;
    public static final long ANIM_FRAME_MS = 140L;
    private static final Set<String> ANIMATED = Set.of("cape_aurora", "shield_aurora");
    private static final Map<String, Identifier> FRAME_IDS = new ConcurrentHashMap<>();

    public static boolean isAnimated(String id) {
        return id != null && ANIMATED.contains(id);
    }

    /** Текущая текстура предмета с учётом анимации (для обычных предметов — его постоянная текстура). */
    public static Identifier textureFor(Item it) {
        return textureFor(it, System.currentTimeMillis());
    }

    public static Identifier textureFor(Item it, long timeMs) {
        if (it == null) return null;
        if (!isAnimated(it.id())) return it.texture();
        int frame = (int) ((timeMs / ANIM_FRAME_MS) % ANIM_FRAMES);
        if (frame < 0) frame += ANIM_FRAMES;
        String key = it.id() + "_" + frame;
        Identifier cached = FRAME_IDS.get(key);
        if (cached != null) return cached;
        Identifier id = tex("anim/" + key + ".png");
        FRAME_IDS.putIfAbsent(key, id);
        return id;
    }

    private static void changed() {
        Runnable l = changeListener;
        if (l != null) {
            try { l.run(); } catch (Throwable ignored) {}
        }
    }

    public static void setCape(String id) {
        String v = normalizeId("cape", id);
        if (v.equals(st().cape)) return;
        st().cape = v;
        DataStore.save("cosmetics.json", st());
        changed();
    }

    public static void setBandana(String id) {
        String v = normalizeId("bandana", id);
        if (v.equals(st().bandana)) return;
        st().bandana = v;
        DataStore.save("cosmetics.json", st());
        changed();
    }

    public static void setShield(String id) {
        String v = normalizeId("shield", id);
        if (v.equals(st().shield)) return;
        st().shield = v;
        DataStore.save("cosmetics.json", st());
        changed();
    }

    /** Применить набор с сервера без обратной отправки в облако. */
    public static void applyCloudEquipped(String cape, String bandana, String shield) {
        State s = st();
        String c = normalizeId("cape", cape);
        String b = normalizeId("bandana", bandana);
        String sh = normalizeId("shield", shield);
        if (c.equals(s.cape) && b.equals(s.bandana) && sh.equals(s.shield)) return;
        s.cape = c;
        s.bandana = b;
        s.shield = sh;
        DataStore.save("cosmetics.json", s);
    }

    /** Обновить облачные (не встроенные) предметы каталога. Вызывается в главном потоке. */
    public static void setCloudItems(List<Item> capes, List<Item> bandanas, List<Item> shields) {
        CAPES = mergeItems(BUNDLED_CAPES, capes);
        BANDANAS = mergeItems(BUNDLED_BANDANAS, bandanas);
        SHIELDS = mergeItems(BUNDLED_SHIELDS, shields);
    }

    /** Банданы вырезаны из каталога, меню и облачной выдачи (ресурсы и рендерер оставлены). */
    public static boolean isCutId(String id) {
        return id != null && (id.startsWith("bandana_") || "bandana".equals(id));
    }

    /** Встроенные предметы идут первыми и не дублируются облачными записями с тем же id. */
    private static List<Item> mergeItems(List<Item> bundled, List<Item> cloud) {
        List<Item> out = new ArrayList<>(bundled);
        if (cloud != null) {
            for (Item it : cloud) {
                if (it == null || it.id() == null || it.id().isEmpty()) continue;
                if (isCutId(it.id())) continue;
                if (find(out, it.id()) != null) continue;
                out.add(it);
            }
        }
        return out;
    }

    public static List<Item> itemsForSlot(String slot) {
        if ("cape".equals(slot)) return CAPES;
        if ("bandana".equals(slot)) return BANDANAS;
        if ("shield".equals(slot)) return SHIELDS;
        return List.of();
    }

    /** Плащ для подмены в SkinTextures: свой — локальный выбор, чужой — из облака. */
    public static Identifier capeTextureFor(AbstractClientPlayerEntity p) {
        if (p == null) return null;
        MinecraftClient mc = MinecraftClient.getInstance();
        Item c = p == mc.player ? cape() : remoteCape(p.getUuid().toString());
        return c == null ? null : textureFor(c);
    }

    // ------------------------------------------------------------ облачная косметика других игроков

    public static void setRemotePlayers(Map<String, Equipped> map) {
        if (map == null || map.isEmpty()) {
            remote = Map.of();
            return;
        }
        Map<String, Equipped> copy = new HashMap<>();
        for (Map.Entry<String, Equipped> e : map.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            copy.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
        }
        remote = Map.copyOf(copy);
    }

    public static void clearRemotePlayers() {
        remote = Map.of();
    }

    private static Equipped remoteFor(String uuid) {
        if (uuid == null || uuid.isEmpty()) return null;
        return remote.get(uuid.toLowerCase(Locale.ROOT));
    }

    public static Item remoteCape(String uuid) {
        Equipped e = remoteFor(uuid);
        return e == null ? null : capeById(e.cape);
    }

    public static Item remoteBandana(String uuid) {
        Equipped e = remoteFor(uuid);
        return e == null ? null : bandanaById(e.bandana);
    }

    public static Item remoteShield(String uuid) {
        Equipped e = remoteFor(uuid);
        return e == null ? null : shieldById(e.shield);
    }

    // ------------------------------------------------------------ контекст щита во время рендера игрока

    /** Сентинел: сейчас рисуется не игрок (моб, стойка и т.п.) — косметический щит не подменяем. */
    public static final String NO_COSMETIC = "\u0000ocl_none";

    /** key: "" — локальный игрок, uuid — другой игрок, NO_COSMETIC — не игрок. */
    public static void enterShieldContext(String key) {
        SHIELD_CTX.get().push(key == null ? "" : key);
    }

    public static void exitShieldContext() {
        Deque<String> d = SHIELD_CTX.get();
        if (!d.isEmpty()) d.pop();
        if (d.isEmpty()) SHIELD_CTX.remove();
    }

    /** Щит для текущего рендера: вне контекста игрока (первое лицо) — свой, в контексте другого — его облачный. */
    public static Item shieldForContext() {
        Deque<String> d = SHIELD_CTX.get();
        if (d.isEmpty()) return shield();
        String ctx = d.peek();
        if (NO_COSMETIC.equals(ctx)) return null;
        if (ctx.isEmpty()) return shield();
        return remoteShield(ctx);
    }
}
