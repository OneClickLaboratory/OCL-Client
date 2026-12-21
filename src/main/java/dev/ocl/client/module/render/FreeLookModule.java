package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import net.minecraft.client.option.Perspective;
import org.lwjgl.glfw.GLFW;

/** FreeLook: вид от 3-го лица, камера крутится вокруг персонажа, сам персонаж не поворачивается. */
public class FreeLookModule extends Module {
    public static FreeLookModule INSTANCE;

    private static final double DEFAULT_DISTANCE = 4.0;
    private static final double MIN_DISTANCE = 1.5;
    private static final double MAX_DISTANCE = 24.0;

    private final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_LEFT_ALT));
    private final ModeSetting mode = add(new ModeSetting("Режим", "Удержание", "Удержание", "Переключение"));
    private final BoolSetting scrollDistance = add(new BoolSetting("Колесо мыши меняет дальность", false));

    public float yaw, pitch;
    private double cameraDistance = DEFAULT_DISTANCE;
    private boolean active, wasDown;
    private Perspective previous = Perspective.FIRST_PERSON;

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
        boolean down = mc.currentScreen == null && key.isDown(mc.getWindow().getHandle());
        if (mode.is("Удержание")) {
            if (down && !active) start();
            else if (!down && active) stop();
        } else {
            if (down && !wasDown) { if (active) stop(); else start(); }
            if (active && mc.currentScreen != null) stop();
        }
        wasDown = down;
    }

    private void start() {
        yaw = mc.player.getYaw();
        pitch = mc.player.getPitch();
        cameraDistance = DEFAULT_DISTANCE;
        previous = mc.options.getPerspective();
        mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        active = true;
    }

    private void stop() {
        active = false;
        cameraDistance = DEFAULT_DISTANCE;
        if (mc.options != null) mc.options.setPerspective(previous);
    }

    /** Вызывается из миксина вместо поворота игрока. */
    public void rotate(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Math.max(-90f, Math.min(90f, pitch + (float) dy * 0.15f));
    }

    /** Колесо мыши при активном FreeLook меняет дальность камеры. true — событие поглощено. */
    public boolean onScroll(double vertical) {
        if (!isActive() || !scrollDistance.get() || mc.currentScreen != null) return false;
        cameraDistance = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, cameraDistance / Math.pow(1.18, vertical)));
        return true;
    }

    /** Вызывается из миксина камеры: умножает штатную дистанцию (4 блока) на выбранную. */
    public float modifyCameraDistance(float distance) {
        if (!isActive() || !scrollDistance.get()) return distance;
        return (float) (distance * (cameraDistance / DEFAULT_DISTANCE));
    }
}
