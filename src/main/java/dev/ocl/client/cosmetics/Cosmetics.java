package dev.ocl.client.cosmetics;

import dev.ocl.client.util.DataStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.List;

/** Косметика: каталог плащей, бандан и щитов и то, что сейчас надето (config/oclclient/cosmetics.json). Видна только у тебя. */
public final class Cosmetics {
    /** texture — текстура на модель; icon — картинка для меню (iconW×iconH пикселей). */
    public record Item(String id, String title, Identifier texture, Identifier icon, int iconW, int iconH) {}

    private static Identifier tex(String path) { return Identifier.of("oclclient", "textures/cosmetics/" + path); }

    public static final List<Item> CAPES = List.of(
            new Item("usa", "Флаг США", tex("cape_usa.png"), tex("icons/cape_usa.png"), 80, 128),
            new Item("white", "Белый", tex("cape_white.png"), tex("icons/cape_white.png"), 80, 128));

    public static final List<Item> BANDANAS = List.of(
            new Item("usa", "Флаг США", tex("bandana_usa.png"), tex("icons/bandana_usa.png"), 128, 64),
            new Item("white", "Белая", tex("bandana_white.png"), tex("icons/bandana_white.png"), 128, 64));

    public static final List<Item> SHIELDS = List.of(
            new Item("white", "Белый", tex("shield_white.png"), tex("icons/shield_white.png"), 80, 128),
            new Item("usa", "Флаг США", tex("shield_usa.png"), tex("icons/shield_usa.png"), 80, 128));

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

    /** Плащ для подмены в SkinTextures: только для своего игрока. */
    public static Identifier capeTextureFor(AbstractClientPlayerEntity p) {
        if (p == null || p != MinecraftClient.getInstance().player) return null;
        Item c = cape();
        return c == null ? null : c.texture();
    }
}
