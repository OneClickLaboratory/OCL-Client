package dev.ocl.client.script;

import dev.ocl.client.gui.ScriptEditorScreen;
import dev.ocl.client.gui.NodeEditorScreen;
import dev.ocl.client.gui.menu.MenuLayout;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;

import java.util.List;

/** Песочница: точка входа — редакторы, папка скриптов, перезагрузка. Сам по себе ничего не делает. */
public final class SandboxModule extends Module {
    public static SandboxModule INSTANCE;

    private final BoolSetting autoReload = add(new BoolSetting("Автоперезагрузка при сохранении файла", true));

    public SandboxModule() {
        super("Песочница", "Свои функции на JavaScript или из блоков: редактор кода, редактор нод, папка со скриптами", Category.SCRIPTS);
        INSTANCE = this;
        add(new ButtonSetting("Редактор кода", () -> MinecraftClient.getInstance().setScreen(new ScriptEditorScreen(MinecraftClient.getInstance().currentScreen, null))));
        add(new ButtonSetting("Редактор нод", () -> MinecraftClient.getInstance().setScreen(new NodeEditorScreen(MinecraftClient.getInstance().currentScreen, null))));
        add(new ButtonSetting("Перезагрузить все скрипты", ScriptManager::reloadAll));
        add(new ButtonSetting("Открыть папку скриптов", () -> {
            try { Util.getOperatingSystem().open(ScriptManager.dir().toFile()); } catch (Throwable ignored) {}
        }));
        setEnabled(true);
    }

    @Override public void onTick() { ScriptManager.setAutoReload(autoReload.get()); }

    /** Обновляет список функций в категории «Песочница» меню Graphs. */
    public static void refreshMenu() {
        var cat = MenuLayout.scriptsCat();
        if (cat == null) return;
        cat.direct.clear();
        if (INSTANCE != null) cat.direct.add(INSTANCE);
        for (Module m : ModuleManager.byCategory(Category.SCRIPTS)) if (m != INSTANCE) cat.direct.add(m);
    }

    @SuppressWarnings("unused")
    private static List<Module> unused() { return List.of(); }
}
