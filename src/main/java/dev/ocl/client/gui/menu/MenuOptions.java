package dev.ocl.client.gui.menu;

import dev.ocl.client.util.DataStore;

/** Настройки самого меню (сохраняются в config/oclclient/menu_options.json). */
public final class MenuOptions {
    private static final String FILE = "menu_options.json";

    private static final class State {
        boolean classic;
        String guiType;
        Boolean counts;
        Boolean googleIcons;
        Boolean navCollapsed;
        Boolean smoothScroll;
    }

    /** Названия типов GUI для меню настроек. */
    public static final String GUI_CLASSIC = "OCL-Classic v1";
    public static final String GUI_DROPDOWN = "OCL-Dropdown v1";
    private static final String GUI_CLASSIC_ID = "classic";
    private static final String GUI_DROPDOWN_ID = "dropdown";

    private static State state;

    private MenuOptions() {}

    private static State st() {
        if (state == null) state = DataStore.load(FILE, State.class, new State());
        return state;
    }

    /** Тип GUI: обычное меню (Classic) или колоночное меню (Dropdown). */
    public static boolean dropdownGui() { return GUI_DROPDOWN_ID.equals(st().guiType); }

    public static String guiTypeLabel() { return dropdownGui() ? GUI_DROPDOWN : GUI_CLASSIC; }

    public static void setDropdownGui(boolean dropdown) {
        st().guiType = dropdown ? GUI_DROPDOWN_ID : GUI_CLASSIC_ID;
        DataStore.save(FILE, st());
    }

    /** Показывать количество функций у групп в меню (по умолчанию включено). */
    public static boolean counts() { return st().counts == null || st().counts; }

    public static void setCounts(boolean v) {
        st().counts = v;
        DataStore.save(FILE, st());
    }

    /** Иконки Google Material вместо стандартных иконок OCL (по умолчанию включено). */
    public static boolean googleIcons() { return st().googleIcons == null || st().googleIcons; }

    public static void setGoogleIcons(boolean v) {
        st().googleIcons = v;
        DataStore.save(FILE, st());
    }

    /** Свёрнут ли список групп и вкладок в полосу из одних иконок. */
    public static boolean navCollapsed() { return st().navCollapsed != null && st().navCollapsed; }

    public static void setNavCollapsed(boolean v) {
        st().navCollapsed = v;
        DataStore.save(FILE, st());
    }

    /** Плавная прокрутка списков и меню (по умолчанию включена). */
    public static boolean smoothScroll() { return st().smoothScroll == null || st().smoothScroll; }

    public static void setSmoothScroll(boolean v) {
        st().smoothScroll = v;
        DataStore.save(FILE, st());
    }

    /** Старое меню: только категории и вкладки с функциями, без групп, подвкладок и выбора меню. */
    public static boolean classic() { return st().classic; }

    public static void setClassic(boolean v) {
        st().classic = v;
        DataStore.save(FILE, st());
    }
}
