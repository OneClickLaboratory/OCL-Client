package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.NotesScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.GLFW;

/** Окно с заметками и калькулятором поверх игры. */
public class NotesModule extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_GRAVE_ACCENT));

    public NotesModule() {
        super("Заметки и калькулятор", "Окно заметок и калькулятора прямо в игре", Category.UTIL);
        setEnabled(true);
        add(new ButtonSetting("Открыть окно", () -> Mc26.setScreen(new NotesScreen())));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        if (key.consumePress(mc.getWindow().handle(), Mc26.screen() == null)) Mc26.setScreen(new NotesScreen());
    }
}
