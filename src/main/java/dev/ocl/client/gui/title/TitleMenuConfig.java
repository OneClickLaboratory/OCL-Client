package dev.ocl.client.gui.title;

import dev.ocl.client.util.DataStore;

/**
 * Настройки главного меню: включено ли фирменное меню OCL, какой фон выбран
 * и каким шрифтом подписаны элементы меню.
 * Файл — config/oclclient/title_menu.json.
 */
public final class TitleMenuConfig {
    private static final String FILE = "title_menu.json";

    public static final String LAYOUT_CLASSIC = "classic";
    public static final String LAYOUT_DROPDOWN = "dropdown";

    public static final class State {
        public boolean custom = true;
        public int background = 0;
        public String font = "vanilla";
        public String layout = LAYOUT_DROPDOWN;
    }

    private static State state;

    private TitleMenuConfig() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state == null) state = new State();
        }
        return state;
    }

    public static boolean custom() {
        return st().custom;
    }

    public static int background() {
        int max = TitleBackgrounds.PRESETS.length - 1;
        return Math.max(0, Math.min(max, st().background));
    }

    public static TitleFonts.Choice font() {
        return TitleFonts.byKey(st().font);
    }

    /** Новое меню с верхними вкладками и выпадающими колонками. */
    public static boolean layoutDropdown() {
        return !LAYOUT_CLASSIC.equals(st().layout);
    }

    public static void setLayoutDropdown(boolean dropdown) {
        st().layout = dropdown ? LAYOUT_DROPDOWN : LAYOUT_CLASSIC;
        DataStore.save(FILE, st());
    }

    public static void setCustom(boolean value) {
        st().custom = value;
        DataStore.save(FILE, st());
    }

    public static void setBackground(int index) {
        st().background = Math.max(0, Math.min(TitleBackgrounds.PRESETS.length - 1, index));
        DataStore.save(FILE, st());
    }

    public static void setFont(TitleFonts.Choice choice) {
        st().font = (choice == null ? TitleFonts.Choice.VANILLA : choice).key();
        DataStore.save(FILE, st());
    }
}
