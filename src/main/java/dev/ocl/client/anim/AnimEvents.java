package dev.ocl.client.anim;

import java.util.ArrayList;
import java.util.List;

/** Встроенные события-запуски анимаций и состояния игрока. Чистая Java; определяет их AnimationsModule по состоянию игрока и событиям Fabric. */
public final class AnimEvents {
    private AnimEvents() {}

    public record Ev(String id, String group, String title, String filterHint) {}

    /** Состояние игрока для условия «Когда» у анимации. */
    public record State(String id, String title) {}

    public static final List<Ev> ALL = new ArrayList<>();
    public static final List<State> STATES = new ArrayList<>();

    private static void e(String id, String group, String title, String hint) { ALL.add(new Ev(id, group, title, hint)); }

    private static void s(String id, String title) { STATES.add(new State(id, title)); }

    static {
        e("swing", "Бой", "Взмах рукой", "предмет в руке: sword, pickaxe, air…");
        e("attack", "Бой", "Удар по существу", "тип цели: player, zombie, !villager…");
        e("hurt", "Бой", "Получен урон", "");
        e("block_place", "Блоки", "Установка блока", "блок: stone, glass, !dirt…");
        e("block_break", "Блоки", "Ломание блока", "блок: ore, log, obsidian…");
        e("block_use", "Блоки", "ПКМ по блоку (дверь, сундук…)", "блок: chest, door, button…");
        e("jump", "Движение", "Прыжок", "");
        e("land", "Движение", "Приземление", "");
        e("sprint", "Движение", "Начало бега", "");
        e("sprint_end", "Движение", "Конец бега", "");
        e("sneak", "Движение", "Приседание", "");
        e("sneak_end", "Движение", "Конец приседания", "");
        e("water_enter", "Движение", "Вход в воду", "");
        e("water_exit", "Движение", "Выход из воды", "");
        e("hotbar", "Предметы", "Смена слота хотбара", "предмет в новом слоте: sword, totem…");
        e("pickup", "Предметы", "Подбор предмета", "");
        e("use_start", "Предметы", "Начало использования предмета", "предмет: bow, shield, apple…");
        e("use_end", "Предметы", "Конец использования предмета", "предмет: bow, shield, apple…");
        e("gui_open", "Окна", "Открыто любое окно", "окно: chest, furnace, chat, options…");
        e("gui_close", "Окна", "Закрыто окно", "окно: chest, furnace, chat, options…");
        e("inv_open", "Окна", "Открыт инвентарь игрока", "");
        e("container_open", "Окна", "Открыт контейнер (сундук, верстак…)", "окно: chest, furnace, crafting…");
        e("pause_open", "Окна", "Открыто меню паузы", "");
        e("chat_open", "Окна", "Открыт чат", "");
        e("client_menu_open", "Окна", "Открыто меню клиента", "");
        e("death", "Состояние", "Смерть", "");
        e("respawn", "Состояние", "Возрождение", "");
        e("level_up", "Состояние", "Новый уровень опыта", "");
        e("low_health", "Состояние", "Здоровье стало низким (≤ 3 сердец)", "");
        e("low_health_end", "Состояние", "Здоровье восстановилось", "");
        e("heal", "Состояние", "Здоровье прибавилось", "");

        s("ground", "На земле");
        s("air", "В воздухе");
        s("moving", "Двигается");
        s("sprint", "Бежит");
        s("sneak", "Приседает");
        s("water", "В воде");
        s("using", "Использует предмет");
        s("lowhp", "Мало здоровья");
        s("gui", "Открыто окно");
    }

    public static final String[] GROUPS = {"Бой", "Блоки", "Движение", "Предметы", "Окна", "Состояние"};

    public static Ev get(String id) {
        for (Ev e : ALL) if (e.id().equals(id)) return e;
        return null;
    }

    public static boolean isBuiltin(String id) { return get(id) != null; }

    /** Название для показа: встроенное или «свое: имя». */
    public static String title(String id) {
        if (id == null || id.isEmpty()) return "— нет —";
        Ev e = get(id);
        return e != null ? e.title() : "Своё: " + id;
    }

    public static String hint(String id) {
        Ev e = get(id);
        return e == null ? "условие по тексту, который передал вызов (необязательно)" : e.filterHint();
    }

    public static String stateTitle(String id) {
        for (State s : STATES) if (s.id().equals(id)) return s.title();
        return id;
    }

    /** Имя своего события: буквы, цифры, «_», «-», «.»; не совпадает со встроенным. */
    public static String cleanName(String raw) {
        if (raw == null) return "";
        String s = raw.strip().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-zа-я0-9_.\\-]", "_");
        if (s.length() > 32) s = s.substring(0, 32);
        return s;
    }
}
