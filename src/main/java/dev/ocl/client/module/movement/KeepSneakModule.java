package dev.ocl.client.module.movement;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/** Сохраняет присед при открытии инвентаря, сундука и других экранов с предметами. */
public class KeepSneakModule extends Module {
    public static KeepSneakModule INSTANCE;

    private boolean active;
    private boolean toggleMode;
    private int pendingAfter;

    public KeepSneakModule() {
        super("KeepSneak", "Сохраняет присед при открытии инвентаря и сундука", Category.MOVEMENT);
        INSTANCE = this;
        setEnabled(true);
    }

    /** Вызывается из миксина до и после MinecraftClient.setScreen. */
    public static void beforeScreen(MinecraftClient client, Screen oldScreen, Screen newScreen) {
        KeepSneakModule m = INSTANCE;
        if (m != null) m.handleBefore(client, oldScreen, newScreen);
    }

    public static void afterScreen(MinecraftClient client, Screen newScreen) {
        KeepSneakModule m = INSTANCE;
        if (m != null) m.handleAfter(client, newScreen);
    }

    private void handleBefore(MinecraftClient client, Screen oldScreen, Screen newScreen) {
        pendingAfter = 0;
        if (!isEnabled() || client.player == null) {
            active = false;
            toggleMode = false;
            return;
        }
        boolean handled = newScreen instanceof HandledScreen<?>;
        if (active) {
            if (handled) {
                pendingAfter = 1;
            } else if (newScreen == null) {
                pendingAfter = 2;
            } else {
                // Перешли на не-инвентарный экран (например, ClickGUI) — перестаём удерживать.
                active = false;
                toggleMode = false;
            }
            return;
        }
        if (handled && oldScreen == null && client.options.sneakKey.isPressed()) {
            active = true;
            toggleMode = client.options.getSneakToggled().getValue();
            pendingAfter = 1;
        }
    }

    private void handleAfter(MinecraftClient client, Screen newScreen) {
        int mode = pendingAfter;
        pendingAfter = 0;
        if (mode == 0) return;
        if (!isEnabled()) {
            active = false;
            toggleMode = false;
            return;
        }
        KeyBinding sneak = client.options.sneakKey;
        if (mode == 1) {
            if (active && newScreen instanceof HandledScreen<?> && client.player != null) {
                if (!sneak.isPressed()) sneak.setPressed(true);
            } else {
                active = false;
                toggleMode = false;
            }
            return;
        }
        // mode == 2: закрытие инвентарного экрана.
        if (active) {
            if (client.player != null) {
                if (toggleMode) {
                    // Ваниль могла снять режим переключателя при закрытии — возвращаем присед.
                    if (!sneak.isPressed()) sneak.setPressed(true);
                } else if (physicallyDown(client, sneak)) {
                    if (!sneak.isPressed()) sneak.setPressed(true);
                } else {
                    sneak.setPressed(false);
                }
            } else if (sneak.isPressed()) {
                sneak.setPressed(false);
            }
        }
        active = false;
        toggleMode = false;
    }

    @Override
    public void onPreTick() {
        if (!active) return;
        if (!isEnabled() || mc.player == null || !(mc.currentScreen instanceof HandledScreen<?>)) {
            active = false;
            toggleMode = false;
            return;
        }
        KeyBinding sneak = mc.options.sneakKey;
        if (!sneak.isPressed()) sneak.setPressed(true);
    }

    @Override
    public void onDisable() {
        if (!active) return;
        active = false;
        boolean toggle = toggleMode;
        toggleMode = false;
        pendingAfter = 0;
        if (mc == null || mc.options == null) return;
        KeyBinding sneak = mc.options.sneakKey;
        if (mc.player != null && mc.currentScreen instanceof HandledScreen<?>) {
            if (toggle) {
                // Снимаем наше удержание; ваниль сама вернёт переключённый присед при закрытии экрана.
                if (sneak.isPressed()) sneak.setPressed(true);
            } else if (sneak.isPressed()) {
                sneak.setPressed(false);
            }
        } else if (sneak.isPressed() && !physicallyDown(mc, sneak)) {
            sneak.setPressed(false);
        }
    }

    /** Зажата ли клавиша приседания физически (чтобы не отпустить то, что держит игрок). */
    private static boolean physicallyDown(MinecraftClient client, KeyBinding kb) {
        try {
            InputUtil.Key key = InputUtil.fromTranslationKey(kb.getBoundKeyTranslationKey());
            long w = client.getWindow().getHandle();
            if (key.getCategory() == InputUtil.Type.MOUSE) return GLFW.glfwGetMouseButton(w, key.getCode()) == GLFW.GLFW_PRESS;
            if (key.getCategory() == InputUtil.Type.KEYSYM) return GLFW.glfwGetKey(w, key.getCode()) == GLFW.GLFW_PRESS;
        } catch (Throwable ignored) {}
        return false;
    }
}
