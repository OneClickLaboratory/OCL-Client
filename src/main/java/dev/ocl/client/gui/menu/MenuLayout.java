package dev.ocl.client.gui.menu;

import dev.ocl.client.gui.menu.MenuModel.Cat;
import dev.ocl.client.gui.menu.MenuModel.Group;
import dev.ocl.client.gui.menu.MenuModel.Menu;
import dev.ocl.client.gui.menu.MenuModel.Tab;
import dev.ocl.client.gui.menu.pages.AccountPage;
import dev.ocl.client.gui.menu.pages.BuilderPalettePage;
import dev.ocl.client.gui.menu.pages.ConfigsPage;
import dev.ocl.client.gui.menu.pages.CosmeticsPage;
import dev.ocl.client.gui.menu.pages.CloudPage;
import dev.ocl.client.gui.menu.pages.MultiInstancePage;
import dev.ocl.client.gui.menu.pages.AnimationsPage;
import dev.ocl.client.gui.menu.pages.InterfacePage;
import dev.ocl.client.gui.menu.pages.LightPage;
import dev.ocl.client.gui.menu.pages.SoundsPage;
import dev.ocl.client.gui.menu.pages.LayoutEditorPage;
import dev.ocl.client.gui.menu.pages.MakerPages;
import dev.ocl.client.gui.menu.pages.ModuleCreatorPage;
import dev.ocl.client.gui.menu.pages.SettingsPage;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;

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

    /** Функции про звук: показываются только в меню «Sounds». */
    public static final String[] SOUND_MODULES = {"Звуки меню", "Микшер звуков", "Звуки действий", "Звуки клавиш"};
    /** Настройки анимаций: показываются только в меню «Game engine». */
    public static final String[] ANIM_MODULES = {"Анимации"};
    /** Функции «Builder studio»: показываются только в своём меню. */
    public static final String[] BUILDER_MODULES = {"Несколько хотбаров"};

    /** Относится ли функция к отдельным меню (Sounds / Builder studio) и не должна попадать в обычное. */
    public static boolean isSeparate(Module m) {
        for (String n : SOUND_MODULES) if (n.equals(m.name)) return true;
        for (String n : ANIM_MODULES) if (n.equals(m.name)) return true;
        for (String n : BUILDER_MODULES) if (n.equals(m.name)) return true;
        return false;
    }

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

    private static Menu classic;
    private static Cat scriptsCat;

    /** Категория «Модули» (меню Graphs); её список функций обновляется при перезагрузке скриптов. */
    public static Cat scriptsCat() { return scriptsCat; }

    /** Меню, которое сейчас показывается: обычное или старое (по настройке). */
    public static List<Menu> available() {
        if (!MenuOptions.classic()) return menus();
        if (classic == null) classic = buildClassic();
        return List.of(classic);
    }

    /** Старое меню: категории слева, вкладки по старым категориям функций, без групп и подвкладок. */
    private static Menu buildClassic() {
        Menu m = new Menu("classic", "Классическое");
        Cat home = m.cat("home", "Основное", "home");
        Group g = home.group("");
        for (Category c : Category.values()) {
            if (c == Category.CONFIGS || c == Category.HUD) continue;
            List<Module> list = new ArrayList<>();
            for (Module x : ModuleManager.byCategory(c)) if (!isSeparate(x)) list.add(x);
            if (c == Category.UTIL) {
                // Вкладки HUD в меню больше нет: HUD-элементы живут в редакторе HUD,
                // а не-элементные настройки категории HUD оставляем в «Утилитах».
                for (Module x : ModuleManager.byCategory(Category.HUD)) {
                    if (!isSeparate(x) && !x.isMovable()) list.add(x);
                }
            }
            if (!list.isEmpty()) g.tab(c.title).addAll(list);
        }
        for (Menu src : menus()) for (Cat c : src.cats) if (!c.id.equals("home")) m.cats.add(c);
        return m;
    }

    /** Функция по названию; помечается как размещённая. Нет такой — null (вкладка просто пропустит). */
    private static Module m(String name, Set<Module> placed) {
        for (Module x : ModuleManager.all()) {
            if (x.name.equals(name)) {
                placed.add(x);
                return x;
            }
        }
        return null;
    }

    private static List<Menu> build() {
        Set<Module> placed = new HashSet<>();
        List<Menu> all = new ArrayList<>();

        // ---------------- Меню «Обычное» ----------------
        Menu main = new Menu("main", "Обычное");

        // 1. Основное (домик): группы → вкладки → подвкладки → функции
        Cat home = main.cat("home", "Основное", "home");

        Group combat = home.group("Бой");
        Tab targets = combat.tab("Цели и урон");
        targets.sub("Цель").add(m("Target HUD", placed), m("HealthBar", placed), m("Server Ghost", placed), m("Hit Radius", placed));
        targets.sub("Попадания").add(m("Цифры урона", placed), m("KillEffect", placed), m("HitColor", placed), m("HitBox", placed));
        Tab defence = combat.tab("Защита");
        defence.sub("Броня").add(m("Armor Forecast", placed), m("Броня: предупреждение", placed), m("ArmorDamage", placed));
        defence.sub("Щит и еда").add(m("Щит", placed), m("Счётчик тотемов", placed), m("AppleAlert", placed), m("AppleCounter", placed));
        defence.sub("Команды").add(m("PvpSafe", placed));
        Tab booms = combat.tab("Взрывы и жемчуг");
        booms.add(m("Pearl Helper", placed), m("Potion Helper", placed), m("Explosion Predictor", placed), m("TNT Timer", placed), m("Trap Alert", placed));
        Tab stats = combat.tab("Статистика");
        stats.sub("Бои").add(m("QuickReport", placed));
        stats.sub("Удары").add(m("Комбо / Reach", placed), m("Кулдауны", placed));
        combat.tab("Автоматика").add(m("AutoClicker", placed), m("HitShift", placed));

        Group move = home.group("Движение");
        move.tab("Передвижение").add(m("AutoSprint", placed), m("QuickTurn", placed), m("SnapTap", placed), m("Wind Hop", placed));
        Tab cam = move.tab("Камера");
        cam.sub("Обзор").add(m("FreeLook", placed), m("Zoom", placed));
        cam.sub("Поле зрения").add(m("CustomFOV", placed), m("Растяг", placed));

        Group visual = home.group("Визуал");
        Tab picture = visual.tab("Картинка");
        picture.sub("Свет и цвет").add(m("Fullbright", placed), m("Цветокоррекция", placed), m("Уровень света", placed));
        picture.sub("Эффекты").add(m("MotionBlur", placed), m("NoRender", placed), m("Погода и время", placed), m("Optimization", placed));
        Tab hands = visual.tab("Прицел и руки");
        hands.add(m("Руки (ViewModel)", placed), m("Прицел", placed), m("Курсор", placed));
        visual.tab("Броня").add(m("Броня игроков", placed), m("Цвет брони", placed), m("Fake Trim", placed), m("Пульсирующая отделка", placed));
        visual.tab("Свет и руды").add(m("Свечение источников света", placed), m("Светящиеся руды", placed));
        visual.tab("Мир и небо").add(m("Облачка чата", placed));
        visual.tab("Предметы и анимации").add(m("Инструменты на спине", placed));

        Group player = home.group("Игрок");
        Tab items = player.tab("Предметы");
        items.sub("Инвентарь").add(m("ItemScroller", placed), m("Превью контейнеров", placed), m("Автосортировка", placed), m("Перестановка хотбара", placed), m("Death Sorter", placed), m("Highlighter", placed), m("Auto Refill", placed), m("Auto Tools", placed));
        items.sub("Опыт").add(m("Fast XP", placed));
        items.sub("Выброс").add(m("Защита выброса", placed), m("Мусор", placed));
        items.sub("Прочность и подбор").add(m("Прочность инструмента", placed), m("Лог подбора", placed));
        player.tab("Предупреждения").add(m("Алерты", placed));
        Tab input = player.tab("Управление");
        input.add(m("Биндер", placed), m("Быстрые настройки", placed), m("Мульти-инстанс", placed));
        player.tab("Механики").add(m("AppleSkin", placed));
        player.tab("Друзья").add(m("Друзья", placed));

        Group world = home.group("Мир");
        Tab survival = world.tab("Выживание");
        survival.sub("Карта").add(m("Метки", placed));
        survival.sub("Ресурсы").add(m("Поиск по сундукам", placed));
        survival.sub("Дом").add(m("AutoSethome", placed));
        Tab red = world.tab("Редстоун");
        red.sub("Инспектор").add(m("Redstone Inspector", placed));
        red.addAll(take(Category.REDSTONE, placed));

        Group chat = home.group("Чат и записи");
        Tab chatTab = chat.tab("Чат");
        chatTab.sub("Сообщения").add(m("Чат+", placed));
        chatTab.sub("Приватность").add(m("Streamer mode", placed));
        chatTab.sub("Вход на серверы").add(m("Автовход по паролю", placed));
        chat.tab("Заметки").add(m("Заметки и калькулятор", placed));
        chat.tab("Discord").add(m("Discord RPC", placed));
        Tab media = chat.tab("Медиа");
        media.add(m("Музыка", placed), m("ReplayMod", placed));

        // Вкладки HUD в меню нет: HUD-элементы настраиваются в «Редакторе HUD».
        // «Прозрачность интерфейса» — обычный модуль настроек, оставляем его в меню.
        Module interfaceOpacity = m("Прозрачность интерфейса", placed);

        Module assetEditor = m("Asset Editor", placed);
        List<Module> scriptMods = take(Category.SCRIPTS, placed);

        // функции звука живут только в меню «Sounds» — резервируем их до сбора «Прочее»
        List<Module> soundMods = new ArrayList<>();
        for (String n : SOUND_MODULES) {
            Module sm = m(n, placed);
            if (sm != null) soundMods.add(sm);
        }
        // настройки анимаций живут только в «Game engine»
        List<Module> animMods = new ArrayList<>();
        for (String n : ANIM_MODULES) {
            Module am = m(n, placed);
            if (am != null) animMods.add(am);
        }
        // функции «Builder studio» тоже живут только в своём меню
        List<Module> builderMods = new ArrayList<>();
        for (String n : BUILDER_MODULES) {
            Module bm = m(n, placed);
            if (bm != null) builderMods.add(bm);
        }

        // всё, что не поставили вручную; HUD-элементы в «Остальное» не попадают —
        // они и так доступны в «Редакторе HUD»
        List<Module> rest = new ArrayList<>();
        for (Module m : ModuleManager.all()) {
            if (m.isMovable()) continue;
            if (placed.add(m)) rest.add(m);
        }
        Group other = null;
        if (!rest.isEmpty()) {
            other = home.group("Прочее");
            other.tab("Остальное").addAll(rest);
        }
        if (interfaceOpacity != null) {
            if (other == null) other = home.group("Прочее");
            other.tab("Интерфейс").add(interfaceOpacity);
        }

        // 2. Аккаунт (заглушка)
        main.cat("account", "Аккаунт", "account").page(AccountPage::new);

        // 2a. Косметика: плащи и банданы
        main.cat("cosmetics", "Косметика", "cosmetics").page(CosmeticsPage::new);

        // 3. Клавиатура биндов (открывает свой экран)
        main.cat("binds", "Клавиатура биндов", "gamepad").action(parent -> new dev.ocl.client.gui.BindKeyboardScreen(parent));

        // 4. Конфиги
        main.cat("configs", "Конфиги", "cloud").page(ConfigsPage::new);

        // 4b. Облако: сохранение и загрузка данных через GitHub
        main.cat("cloud", "Облако", "cloud").page(CloudPage::new);

        // 4c. Мульти-инстанс: запущенные инстансы OCL, предпросмотр, запуск через PrismLauncher
        main.cat("multi", "Мульти-инстанс", "gamepad").page(MultiInstancePage::new);

        // 4a. Структура меню: вырезание категорий, групп, вкладок и функций
        main.cat("layout", "Структура меню", "gamepad").page(LayoutEditorPage::new);

        // 5. Настройки (заглушка)
        main.cat("settings", "Настройки", "settings").page(SettingsPage::new);

        all.add(main);

        // ---------------- Меню «Game engine»: Sounds (студия звуков + функции звука), Light (динамический свет) и Интерфейс (скины окон игры и свой GUI) ----------------
        Menu engine = new Menu("engine", "Game engine");
        engine.cat("studio", "Sounds", "sounds").page(SoundsPage::new);
        engine.cat("light", "Light", "light").page(LightPage::new);
        engine.cat("interface", "Интерфейс", "gamepad").page(InterfacePage::new);
        engine.cat("animations", "Анимации", "anim").page(AnimationsPage::new);
        engine.cat("animeditor", "Редактор анимаций", "anim").action(parent -> new dev.ocl.client.gui.AnimEditorScreen(parent, null));
        engine.cat("anim_modules", "Функции анимаций", "settings").add(animMods.toArray(new Module[0]));
        engine.cat("sound_modules", "Функции звука", "settings").add(soundMods.toArray(new Module[0]));
        all.add(engine);

        // ---------------- Меню «Graphs»: песочница и модули, созданные пользователем ----------------
        Menu graphs = new Menu("graphs", "Graphs");
        scriptsCat = graphs.cat("scripts", "Модули", "home");
        scriptsCat.add(scriptMods.toArray(new Module[0]));
        dev.ocl.client.script.SandboxModule.refreshMenu();
        graphs.cat("creator", "Создание модулей", "script").page(ModuleCreatorPage::new);
        all.add(graphs);

        // ---------------- Меню «Assets»: Asset Editor ----------------
        Menu assets = new Menu("assets", "Assets");
        assets.cat("assets", "Asset Editor", "assets").add(assetEditor);
        all.add(assets);

        // ---------------- Меню «Maker»: редакторы скинов, прицелов и ресурспаков ----------------
        Menu maker = new Menu("maker", "Maker");
        maker.cat("skins", "Скины", "cosmetics").page(MakerPages.Skins::new);
        maker.cat("crosshairs", "Прицелы", "gamepad").page(MakerPages.Crosshairs::new);
        maker.cat("cursors", "Курсоры", "pencil").page(MakerPages.Cursors::new);
        maker.cat("packs", "Ресурспаки", "assets").page(MakerPages.Packs::new);
        all.add(maker);

        // ---------------- Меню «Builder studio»: помощники строителя ----------------
        Menu builder = new Menu("builder", "Builder studio");
        builder.cat("palette", "Блоки по цвету", "builder").page(BuilderPalettePage::new);
        builder.cat("builder_modules", "Функции строителя", "settings").add(builderMods.toArray(new Module[0]));
        all.add(builder);

        return all;
    }
}
