package dev.ocl.client.cosmetics;

import dev.ocl.client.util.DataStore;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;

/** Косметика: каталог плащей, бандан и щитов и то, что сейчас надето (config/oclclient/cosmetics.json). Видна только у тебя. */
public final class Cosmetics {
    /** texture — текстура на модель; icon — картинка для меню (iconW×iconH пикселей); tier — Tier Ⅰ–Ⅲ. */
    public record Item(String id, String title, Identifier texture, Identifier icon, int iconW, int iconH, int tier) {}

    private static Identifier tex(String path) { return Identifier.fromNamespaceAndPath("oclclient", "textures/cosmetics/" + path); }

    public static final List<Item> CAPES = List.of(
            new Item("usa", "Флаг США", tex("cape_usa.png"), tex("icons/cape_usa.png"), 80, 128, 1),
            new Item("white", "Белый", tex("cape_white.png"), tex("icons/cape_white.png"), 80, 128, 1),
            new Item("cape_gold", "Золотой", tex("cape_gold.png"), tex("icons/cape_gold.png"), 80, 128, 1),
            new Item("cape_aurora", "Северное сияние", tex("anim/cape_aurora_0.png"), tex("icons/cape_aurora.png"), 80, 128, 3));

    // Банданы вырезаны из каталога (PNG и рендерер оставлены).
    public static final List<Item> BANDANAS = List.of(
            // new Item("bandana_usa", "Флаг США", tex("bandana_usa.png"), tex("icons/bandana_usa.png"), 128, 64, 1),
            // new Item("bandana_white", "Белая", tex("bandana_white.png"), tex("icons/bandana_white.png"), 128, 64, 1),
            // new Item("bandana_diamond", "Алмазная", tex("bandana_diamond.png"), tex("icons/bandana_diamond.png"), 128, 64, 2)
    );

    public static final List<Item> SHIELDS = List.of(
            new Item("white", "Белый", tex("shield_white.png"), tex("icons/shield_white.png"), 80, 128, 1),
            new Item("usa", "Флаг США", tex("shield_usa.png"), tex("icons/shield_usa.png"), 80, 128, 1),
            new Item("shield_amethyst", "Аметистовый", tex("shield_amethyst.png"), tex("icons/shield_amethyst.png"), 80, 128, 3),
            new Item("shield_aurora", "Сияние Авроры", tex("anim/shield_aurora_0.png"), tex("icons/shield_aurora.png"), 80, 128, 3));

    private static final class State {
        String cape = "";
        String bandana = "";
        String shield = "";
    }

    private static State state;

    private Cosmetics() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load("cosmetics.json", State.class, new State());
            if (state.cape == null) state.cape = "";
            if (state.bandana == null) state.bandana = "";
            if (state.shield == null) state.shield = "";
        }
        return state;
    }

    private static Item find(List<Item> list, String id) {
        for (Item i : list) if (i.id().equals(id)) return i;
        return null;
    }

    public static Item cape() { return find(CAPES, st().cape); }
    public static Item bandana() { return find(BANDANAS, st().bandana); }
    public static Item shield() { return find(SHIELDS, st().shield); }

    public static void setCape(String id) { st().cape = id == null ? "" : id; DataStore.save("cosmetics.json", st()); }
    public static void setShield(String id) { st().shield = id == null ? "" : id; DataStore.save("cosmetics.json", st()); }
    public static void setBandana(String id) { st().bandana = id == null ? "" : id; DataStore.save("cosmetics.json", st()); }

    private static final java.util.Set<String> ANIMATED = java.util.Set.of("cape_aurora", "shield_aurora");
    private static final java.util.Map<String, Identifier> FRAME_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean isAnimated(String id) {
        return id != null && ANIMATED.contains(id);
    }

    /** Текущая текстура предмета с учётом покадровой анимации (8 кадров по 140 мс). */
    public static Identifier textureFor(Item it) {
        if (it == null) return null;
        if (!isAnimated(it.id())) return it.texture();
        int frame = (int) ((System.currentTimeMillis() / 140L) % 8);
        return FRAME_IDS.computeIfAbsent(it.id() + "_" + frame, k -> tex("anim/" + k + ".png"));
    }

    /** Плащ для подмены в SkinTextures: только для своего игрока. */
    public static Identifier capeTextureFor(AbstractClientPlayer p) {
        if (p == null || p != Minecraft.getInstance().player) return null;
        Item c = cape();
        return c == null ? null : textureFor(c);
    }
}
