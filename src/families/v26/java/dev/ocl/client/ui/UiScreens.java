package dev.ocl.client.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractFurnaceScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;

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
        if (s instanceof CreativeModeInventoryScreen) return null;
        if (s instanceof InventoryScreen) return "inventory";
        if (s instanceof CraftingScreen) return "crafting";
        if (s instanceof AbstractFurnaceScreen<?>) return "furnace";
        if (s instanceof ContainerScreen || s instanceof ShulkerBoxScreen) return "container";
        if (s instanceof AbstractContainerScreen<?>) return "other";
        if (s instanceof PauseScreen) return "pause";
        if (s instanceof TitleScreen) return "title";
        if (s instanceof DeathScreen) return "death";
        return null;
    }

    /** К какой группе относится слот. */
    public static String groupOf(Slot slot) {
        if (slot.container instanceof Inventory) {
            int i = slot.getContainerSlot();
            if (i < 9) return "hotbar";
            if (i < 36) return "main";
            if (i < 40) return "armor";
            return "offhand";
        }
        if (slot.container instanceof ResultContainer) return "output";
        if (slot.container instanceof CraftingContainer) return "craft";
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
