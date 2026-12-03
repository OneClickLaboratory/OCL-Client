package dev.ocl.client.module.misc;

import dev.ocl.client.gui.HotbarDragScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import org.lwjgl.glfw.GLFW;

/** Перестановка хотбара: по клавише появляется курсор, предметы хотбара перетаскиваются мышью (меняются через левую руку). */
public class HotbarDragModule extends Module {
    public static HotbarDragModule INSTANCE;

    public final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_G));

    public HotbarDragModule() {
        super("Перестановка хотбара", "Клавиша открывает курсор: перетаскивай предметы хотбара, они меняются местами через левую руку — даже на бегу", Category.PLAYER);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        long win = mc.getWindow().getHandle();
        if (key.consumePress(win, mc.currentScreen == null)) mc.setScreen(new HotbarDragScreen());
    }
}
