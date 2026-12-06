package dev.ocl.client.module.render;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import net.minecraft.client.CameraType;
import dev.ocl.client.util.GLFW;

/** FreeLook: вид от 3-го лица, камера крутится вокруг персонажа, сам персонаж не поворачивается. */
public class FreeLookModule extends Module {
    public static FreeLookModule INSTANCE;

    private final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_LEFT_ALT));
    private final ModeSetting mode = add(new ModeSetting("Режим", "Удержание", "Удержание", "Переключение"));

    public float yaw, pitch;
    private boolean active, wasDown;
    private CameraType previous = CameraType.FIRST_PERSON;

    public FreeLookModule() {
        super("FreeLook", "Обзор вокруг персонажа без поворота самого персонажа", Category.RENDER);
        INSTANCE = this;
        setEnabled(true);
    }

    public boolean isActive() { return isEnabled() && active; }

    @Override public void onDisable() { if (active) stop(); }

    @Override
    public void onFrame() {
        if (mc.player == null || mc.options == null) {
            if (active) stop();
            return;
        }
        boolean down = Mc26.screen() == null && key.isDown(mc.getWindow().handle());
        if (mode.is("Удержание")) {
            if (down && !active) start();
            else if (!down && active) stop();
        } else {
            if (down && !wasDown) { if (active) stop(); else start(); }
            if (active && Mc26.screen() != null) stop();
        }
        wasDown = down;
    }

    private void start() {
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        previous = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        active = true;
    }

    private void stop() {
        active = false;
        if (mc.options != null) mc.options.setCameraType(previous);
    }

    /** Вызывается из миксина вместо поворота игрока. */
    public void rotate(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Math.max(-90f, Math.min(90f, pitch + (float) dy * 0.15f));
    }
}
