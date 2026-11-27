package dev.ocl.client.gui.menu;

import dev.ocl.client.util.DataStore;

/** Настройки самого меню (сохраняются в config/oclclient/menu_options.json). */
public final class MenuOptions {
    private static final String FILE = "menu_options.json";

    private static final class State {
        boolean classic;
    }

    private static State state;

    private MenuOptions() {}

    private static State st() {
        if (state == null) state = DataStore.load(FILE, State.class, new State());
        return state;
    }

    /** Старое меню: только категории и вкладки с функциями, без групп, подвкладок и выбора меню. */
    public static boolean classic() { return st().classic; }

    public static void setClassic(boolean v) {
        st().classic = v;
        DataStore.save(FILE, st());
    }
}
