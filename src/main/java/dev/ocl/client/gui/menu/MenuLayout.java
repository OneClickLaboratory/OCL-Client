package dev.ocl.client.gui.menu;

import dev.ocl.client.gui.AssetEditorScreen;
import dev.ocl.client.gui.menu.MenuModel.Cat;
import dev.ocl.client.gui.menu.MenuModel.Group;
import dev.ocl.client.gui.menu.MenuModel.Menu;
import dev.ocl.client.gui.menu.MenuModel.Tab;
import dev.ocl.client.gui.menu.pages.AccountPage;
import dev.ocl.client.gui.menu.pages.ConfigsPage;
import dev.ocl.client.gui.menu.pages.StubPage;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.module.redstone.RedstoneInspectorModule;
import dev.ocl.client.module.util.WaypointsModule;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Где в меню лежит каждая функция. Чтобы добавить новую функцию: зарегистрируй модуль в ModuleManager
 * и поставь его на нужное место здесь (.add(модуль)). Модуль, который забыли поставить, не пропадёт —
 * он автоматически попадёт во вкладку «Прочее».
 */
public final class MenuLayout {
    private static List<Menu> menus;

    private MenuLayout() {}

    public static List<Menu> menus() {
        if (menus == null) menus = build();
        return menus;
    }

    private static List<Module> take(Category c, Set<Module> placed) {
        List<Module> r = new ArrayList<>();
        for (Module m : ModuleManager.byCategory(c)) if (placed.add(m)) r.add(m);
        return r;
    }

    private static List<Menu> build() {
        Set<Module> placed = new HashSet<>();
        List<Menu> all = new ArrayList<>();

        // ---------------- Меню «Обычное» ----------------
        Menu main = new Menu("main", "Обычное");

        // 1. Основное (домик): группа Main → вкладки → подвкладки → функции
        Cat home = main.cat("home", "Основное", "home");
        Group g = home.group("Main");

        Module waypoints = ModuleManager.get(WaypointsModule.class);
        Module redstone = ModuleManager.get(RedstoneInspectorModule.class);
        if (waypoints != null) placed.add(waypoints);
        if (redstone != null) placed.add(redstone);

        g.tab("PvP").addAll(take(Category.PVP, placed));
        g.tab("Движение").addAll(take(Category.MOVEMENT, placed));
        g.tab("Визуал").addAll(take(Category.RENDER, placed));
        g.tab("Игрок").addAll(take(Category.PLAYER, placed));

        Tab survival = g.tab("Выживание");
        survival.sub("Карта").add(waypoints);

        Tab red = g.tab("Редстоун");
        red.add(redstone);
        red.addAll(take(Category.REDSTONE, placed));

        g.tab("Утилиты").addAll(take(Category.UTIL, placed));
        g.tab("HUD").addAll(take(Category.HUD, placed));

        // всё, что не поставили вручную
        List<Module> rest = new ArrayList<>();
        for (Module m : ModuleManager.all()) if (placed.add(m)) rest.add(m);
        if (!rest.isEmpty()) g.tab("Прочее").addAll(rest);

        // 2. Аккаунт (заглушка)
        main.cat("account", "Аккаунт", "account").page(AccountPage::new);

        // 3. Asset Editor — просто открывает свой экран
        main.cat("assets", "Asset Editor", "assets").action(AssetEditorScreen::new);

        // 4. Конфиги
        main.cat("configs", "Конфиги", "cloud").page(ConfigsPage::new);

        // 5. Настройки (заглушка)
        main.cat("settings", "Настройки", "settings").page(() -> new StubPage("Настройки появятся позже."));

        all.add(main);
        return all;
    }
}
