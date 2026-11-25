package dev.ocl.client.module.misc;

import dev.ocl.client.gui.NotesScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import org.lwjgl.glfw.GLFW;

/** Окно с заметками и калькулятором поверх игры. */
public class NotesModule extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_GRAVE_ACCENT));

    public NotesModule() {
        super("Заметки и калькулятор", "Окно заметок и калькулятора прямо в игре", Category.UTIL);
        setEnabled(true);
        add(new ButtonSetting("Открыть окно", () -> mc.setScreen(new NotesScreen())));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        if (key.consumePress(mc.getWindow().getHandle(), mc.currentScreen == null)) mc.setScreen(new NotesScreen());
    }
}
