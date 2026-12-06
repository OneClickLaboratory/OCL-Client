package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.menu.MenuSounds;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.util.Util;

import java.util.EnumMap;
import java.util.Map;

/** Звуки меню: на каждое действие — свой звук (встроенный или свой .wav из папки sounds). */
public class MenuSoundsModule extends Module {
    public static MenuSoundsModule INSTANCE;

    private final Map<MenuSounds.Action, ModeSetting> choice = new EnumMap<>(MenuSounds.Action.class);
    private final Map<MenuSounds.Action, NumberSetting> actionVolume = new EnumMap<>(MenuSounds.Action.class);
    private final NumberSetting volume;

    public MenuSoundsModule() {
        super("Звуки меню", "Звуки на открытие, переключение и клики в меню. Свои .wav — в папку sounds", Category.UTIL);
        INSTANCE = this;
        String[] list = MenuSounds.choices();
        volume = add(new NumberSetting("Громкость", 60, 0, 100, 5));
        for (MenuSounds.Action a : MenuSounds.Action.values()) {
            choice.put(a, add(new ModeSetting(a.title, a.defaultChoice, list)));
            actionVolume.put(a, add(new NumberSetting(a.title + ": громкость (%)", 100, 0, 200, 5)));
        }
        add(new ButtonSetting("Обновить список файлов", this::refresh));
        add(new ButtonSetting("Открыть папку со звуками", () -> {
            try { Mc26.openUri(MenuSounds.dir().toURI()); } catch (Throwable ignored) {}
        }));
        setEnabled(true);
    }

    private void refresh() {
        String[] list = MenuSounds.choices();
        for (ModeSetting m : choice.values()) m.setModes(list);
    }

    /** Вызывается из экрана меню. */
    public static void fire(MenuSounds.Action a) {
        MenuSoundsModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return;
        float v = (float) (m.volume.get() / 100.0 * m.actionVolume.get(a).get() / 100.0);
        MenuSounds.play(m.choice.get(a).get(), a.pitch, Math.max(0f, v));
    }

    /** Подгружает список файлов при открытии меню (чтобы новые .wav были видны без кнопки). */
    public static void refreshIfOpened() {
        if (INSTANCE != null) INSTANCE.refresh();
    }

    // ---- для страницы Sounds ----
    public ModeSetting choiceOf(MenuSounds.Action a) { return choice.get(a); }
    public NumberSetting volOf(MenuSounds.Action a) { return actionVolume.get(a); }
    public NumberSetting volumeSetting() { return volume; }
}
