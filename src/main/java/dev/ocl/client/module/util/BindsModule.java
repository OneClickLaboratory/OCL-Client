package dev.ocl.client.module.util;

import dev.ocl.client.bind.BindManager;
import dev.ocl.client.gui.BindScreen;
import dev.ocl.client.gui.RadialWheelScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import org.lwjgl.glfw.GLFW;

/** Бинды по хотбару: клавиша -> команда или предмет, плюс колесо для выбора мышью. */
public class BindsModule extends Module {
    public static BindsModule INSTANCE;

    private final KeybindSetting wheelKey;
    private final ModeSetting wheelMode;

    public BindsModule() {
        super("Бинды", "Клавиши для команд и предметов из хотбара, колесо биндов", Category.UTIL);
        INSTANCE = this;
        add(new ButtonSetting("Настроить бинды", () -> mc.setScreen(new BindScreen())));
        wheelKey = add(new KeybindSetting("Клавиша: колесо", GLFW.GLFW_KEY_R));
        wheelMode = add(new ModeSetting("Режим колеса", "Зажатие", "Зажатие", "Нажатие"));
        setEnabled(true);
    }

    public boolean holdMode() { return wheelMode.is("Зажатие"); }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        BindManager.tick();
        long win = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;
        if (wheelKey.consumePress(win, free) && !BindManager.all().isEmpty()) {
            mc.setScreen(new RadialWheelScreen(holdMode(), () -> wheelKey.isDown(win), wheelKey.get()));
        }
    }
}
