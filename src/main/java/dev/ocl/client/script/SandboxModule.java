package dev.ocl.client.script;

import dev.ocl.client.gui.menu.MenuLayout;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.setting.BoolSetting;

/**
 * Служебный модуль песочницы: хранит настройку автоперезагрузки скриптов (она сохраняется в конфиге).
 * В меню его нет: редакторы, папка и перезагрузка живут в категории «Создание модулей» меню Graphs.
 */
public final class SandboxModule extends Module {
    public static SandboxModule INSTANCE;

    private final BoolSetting autoReload = add(new BoolSetting("Автоперезагрузка при сохранении файла", true));

    public SandboxModule() {
        super("Песочница", "Служебный модуль песочницы скриптов", Category.SCRIPTS);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override public void onTick() { ScriptManager.setAutoReload(autoReload.get()); }

    public static boolean autoReloadEnabled() { return INSTANCE == null ? ScriptManager.autoReload() : INSTANCE.autoReload.get(); }

    public static void toggleAutoReload() {
        if (INSTANCE == null) { ScriptManager.setAutoReload(!ScriptManager.autoReload()); return; }
        INSTANCE.autoReload.toggle();
        ScriptManager.setAutoReload(INSTANCE.autoReload.get());
    }

    /** Обновляет список модулей в категории «Модули» меню Graphs (только созданные пользователем). */
    public static void refreshMenu() {
        var cat = MenuLayout.scriptsCat();
        if (cat == null) return;
        cat.direct.clear();
        for (Module m : ModuleManager.byCategory(Category.SCRIPTS)) if (m != INSTANCE) cat.direct.add(m);
    }
}
