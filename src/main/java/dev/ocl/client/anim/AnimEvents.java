package dev.ocl.client.anim;

import java.util.ArrayList;
import java.util.List;

/** Встроенные события-запуски анимаций. Чистая Java; определяет их AnimTriggers по состоянию игрока и событиям Fabric. */
public final class AnimEvents {
    private AnimEvents() {}

    public record Ev(String id, String group, String title, String filterHint) {}

    public static final List<Ev> ALL = new ArrayList<>();

    private static void e(String id, String group, String title, String hint) { ALL.add(new Ev(id, group, title, hint)); }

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
        e("sneak", "Движение", "Приседание", "");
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
    }

    public static final String[] GROUPS = {"Бой", "Блоки", "Движение", "Предметы", "Окна", "Состояние"};

    public static Ev get(String id) {
        for (Ev e : ALL) if (e.id().equals(id)) return e;
        return null;
    }

    public static boolean isBuiltin(String id) { return get(id) != null; }

    /** Название для показа: встроенное или «свое: имя». */
    public static String title(String id) {
        Ev e = get(id);
        return e != null ? e.title() : "Своё: " + id;
    }

    public static String hint(String id) {
        Ev e = get(id);
        return e == null ? "условие по тексту, который передал вызов (необязательно)" : e.filterHint();
    }

    /** Имя своего события: буквы, цифры, «_», «-», «.»; не совпадает со встроенным. */
    public static String cleanName(String raw) {
        if (raw == null) return "";
        String s = raw.strip().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-zа-я0-9_.\\-]", "_");
        if (s.length() > 32) s = s.substring(0, 32);
        return s;
    }
}
