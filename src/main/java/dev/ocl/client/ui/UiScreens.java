package dev.ocl.client.ui;

import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.AbstractFurnaceScreen;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.inventory.CraftingResultInventory;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.Slot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Реестр интерфейсов, которые можно переделать. */
public final class UiScreens {
    private UiScreens() {}

    public record Def(String id, String title, String desc, boolean handled, boolean host) {}

    public static final List<Def> ALL = List.of(
            new Def("inventory", "Инвентарь", "Окно инвентаря игрока (E): броня, крафт 2×2, хотбар.", true, false),
            new Def("crafting", "Верстак", "Крафт 3×3.", true, false),
            new Def("furnace", "Печи", "Печь, плавильная печь, коптильня.", true, false),
            new Def("container", "Сундуки и контейнеры", "Сундук, бочка, шалкер, эндер-сундук.", true, false),
            new Def("other", "Остальные окна с предметами", "Наковальня, зачарование, торговля и т.п.: слоты попадают в группу «container».", true, false),
            new Def("pause", "Меню паузы", "Игровое меню (Esc). Кнопки игры можно переставить и переоформить.", false, false),
            new Def("title", "Главное меню", "Экран заголовка игры.", false, false),
            new Def("death", "Экран смерти", "Кнопки «Возродиться» и «В главное меню».", false, false),
            new Def("clickgui", "GUI клиента (OCL)", "Своё меню клиента из блоков «Список функций»; открывается по обычной клавише.", false, true)
    );

    public static Def def(String id) {
        for (Def d : ALL) if (d.id().equals(id)) return d;
        return null;
    }

    /** Какому интерфейсу соответствует экран; null — не поддерживается. */
    public static String idFor(Screen s) {
        if (s == null) return null;
        if (s instanceof CreativeInventoryScreen) return null;
        if (s instanceof InventoryScreen) return "inventory";
        if (s instanceof CraftingScreen) return "crafting";
        if (s instanceof AbstractFurnaceScreen<?>) return "furnace";
        if (s instanceof GenericContainerScreen || s instanceof ShulkerBoxScreen) return "container";
        if (s instanceof HandledScreen<?>) return "other";
        if (s instanceof GameMenuScreen) return "pause";
        if (s instanceof TitleScreen) return "title";
        if (s instanceof DeathScreen) return "death";
        return null;
    }

    /** К какой группе относится слот. */
    public static String groupOf(Slot slot) {
        if (slot.inventory instanceof PlayerInventory) {
            int i = slot.getIndex();
            if (i < 9) return "hotbar";
            if (i < 36) return "main";
            if (i < 40) return "armor";
            return "offhand";
        }
        if (slot.inventory instanceof CraftingResultInventory) return "output";
        if (slot.inventory instanceof RecipeInputInventory) return "craft";
        return "container";
    }

    /** Слоты окна по группам (в порядке обработчика). */
    public static Map<String, List<Slot>> groups(List<Slot> slots) {
        Map<String, List<Slot>> m = new LinkedHashMap<>();
        for (String g : UiNodeTypes.GROUPS) m.put(g, new ArrayList<>());
        for (Slot s : slots) m.get(groupOf(s)).add(s);
        return m;
    }

    /** Примерное число слотов в каждой группе для превью в редакторе. */
    public static Map<String, Integer> mockCounts(String id) {
        Map<String, Integer> c = new LinkedHashMap<>();
        c.put("hotbar", 9);
        c.put("main", 27);
        switch (id) {
            case "inventory" -> { c.put("armor", 4); c.put("offhand", 1); c.put("craft", 4); c.put("output", 1); c.put("container", 0); }
            case "crafting" -> { c.put("armor", 0); c.put("offhand", 0); c.put("craft", 9); c.put("output", 1); c.put("container", 0); }
            case "furnace" -> { c.put("armor", 0); c.put("offhand", 0); c.put("craft", 0); c.put("output", 0); c.put("container", 3); }
            case "container", "other" -> { c.put("armor", 0); c.put("offhand", 0); c.put("craft", 0); c.put("output", 0); c.put("container", 27); }
            default -> { c.put("hotbar", 0); c.put("main", 0); c.put("armor", 0); c.put("offhand", 0); c.put("craft", 0); c.put("output", 0); c.put("container", 0); }
        }
        return c;
    }
}
