package dev.ocl.client.util;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/** Списки предметов пользователя: мусор и «защищённые» (config/oclclient/item_lists.json). Хранятся как id, например minecraft:dirt. */
public final class ItemLists {
    private static final String FILE = "item_lists.json";

    private static final String[] DEFAULT_JUNK = {
            "minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:dirt", "minecraft:gravel", "minecraft:andesite",
            "minecraft:diorite", "minecraft:granite", "minecraft:tuff", "minecraft:netherrack", "minecraft:rotten_flesh",
            "minecraft:spider_eye", "minecraft:poisonous_potato", "minecraft:bone", "minecraft:flint", "minecraft:wheat_seeds",
            "minecraft:beetroot_seeds", "minecraft:pumpkin_seeds", "minecraft:melon_seeds", "minecraft:kelp", "minecraft:seagrass"
    };

    private static final class State {
        Set<String> junk = new LinkedHashSet<>(Arrays.asList(DEFAULT_JUNK));
        Set<String> protect = new LinkedHashSet<>();
    }

    private static State state;

    private ItemLists() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state.junk == null) state.junk = new LinkedHashSet<>();
            if (state.protect == null) state.protect = new LinkedHashSet<>();
        }
        return state;
    }

    public static Set<String> junk() { return st().junk; }
    public static Set<String> protect() { return st().protect; }

    public static void resetJunk() {
        st().junk.clear();
        st().junk.addAll(Arrays.asList(DEFAULT_JUNK));
        save();
    }

    public static void save() { DataStore.save(FILE, st()); }
}
