package dev.ocl.client.gui.menu;

import dev.ocl.client.gui.menu.MenuModel.Cat;
import dev.ocl.client.gui.menu.MenuModel.Group;
import dev.ocl.client.gui.menu.MenuModel.Tab;
import dev.ocl.client.module.Module;
import dev.ocl.client.util.DataStore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Какие категории, группы, вкладки, подвкладки и функции вырезаны из меню (config/oclclient/menu_hidden.json).
 * Вырезанная функция только пропадает из меню: включённая остаётся работать, а её клавиша — действовать.
 */
public final class MenuVisibility {
    private static final String FILE = "menu_hidden.json";

    private static final class State {
        Set<String> hidden = new HashSet<>();
    }

    private static State state;

    private MenuVisibility() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state.hidden == null) state.hidden = new HashSet<>();
        }
        return state;
    }

    // ---- ключи ----
    public static String catKey(Cat c) { return "c:" + c.id; }
    public static String groupKey(Cat c, Group g) { return "g:" + c.id + "/" + g.title; }
    public static String tabKey(Cat c, Group g, Tab t) { return "t:" + c.id + "/" + g.title + "/" + t.title; }
    public static String subKey(Cat c, Group g, Tab t, Tab s) { return "s:" + c.id + "/" + g.title + "/" + t.title + "/" + s.title; }
    public static String funcKey(Module m) { return "f:" + m.name; }

    public static boolean isHidden(String key) { return st().hidden.contains(key); }

    public static void toggle(String key) {
        if (!st().hidden.remove(key)) st().hidden.add(key);
        DataStore.save(FILE, st());
    }

    public static void showAll() {
        st().hidden.clear();
        DataStore.save(FILE, st());
    }

    public static int hiddenCount() { return st().hidden.size(); }

    /** Категории, которые нельзя вырезать, чтобы не остаться без доступа к редактору и настройкам. */
    public static boolean locked(Cat c) { return c.id.equals("layout") || c.id.equals("settings") || c.id.equals("scripts") || c.id.equals("creator") || c.id.equals("assets"); }

    // ---- видимость с учётом содержимого ----
    public static List<Module> modules(List<Module> list) {
        List<Module> r = new ArrayList<>(list.size());
        for (Module m : list) if (!isHidden(funcKey(m))) r.add(m);
        return r;
    }

    public static boolean catVisible(Cat c) {
        return locked(c) || !isHidden(catKey(c));
    }

    public static boolean subVisible(Cat c, Group g, Tab t, Tab s) {
        if (isHidden(subKey(c, g, t, s))) return false;
        return s.modules.isEmpty() || anyVisible(s.modules);
    }

    public static boolean tabVisible(Cat c, Group g, Tab t) {
        if (isHidden(tabKey(c, g, t))) return false;
        if (t.modules.isEmpty() && t.subs.isEmpty()) return true;
        if (anyVisible(t.modules)) return true;
        for (Tab s : t.subs) if (subVisible(c, g, t, s)) return true;
        return false;
    }

    public static boolean groupVisible(Cat c, Group g) {
        if (isHidden(groupKey(c, g))) return false;
        if (g.tabs.isEmpty()) return true;
        for (Tab t : g.tabs) if (tabVisible(c, g, t)) return true;
        return false;
    }

    private static boolean anyVisible(List<Module> list) {
        for (Module m : list) if (!isHidden(funcKey(m))) return true;
        return false;
    }
}
