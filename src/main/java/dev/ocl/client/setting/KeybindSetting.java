package dev.ocl.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/** Клавиша или кнопка мыши. Коды >= 1000 — кнопки мыши (1000 + номер). */
public class KeybindSetting extends Setting {
    public static final int NONE = -1;
    public static final int MOUSE_BASE = 1000;

    public boolean listening;
    private boolean wasDown;
    private int key;

    public KeybindSetting(String name, int defaultKey) { super(name); this.key = defaultKey; }

    public int get() { return key; }
    public void set(int key) { this.key = key; }

    public boolean isDown(long window) { return key < 0 ? false : isKeyDown(window, key); }

    public static boolean isKeyDown(long window, int key) {
        if (key < 0) return false;
        if (key >= MOUSE_BASE) return GLFW.glfwGetMouseButton(window, key - MOUSE_BASE) == GLFW.GLFW_PRESS;
        return GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS;
    }

    public static String keyName(int key) {
        if (key < 0) return "Нет";
        if (key >= MOUSE_BASE) return "Мышь " + (key - MOUSE_BASE + 1);
        try {
            return InputUtil.fromKeyCode(key, 0).getLocalizedText().getString();
        } catch (Exception e) {
            return "Key " + key;
        }
    }

    /** true один раз в момент нажатия (не повторяется при удержании). */
    public boolean consumePress(long window, boolean allowed) {
        boolean down = allowed && isDown(window);
        boolean r = down && !wasDown;
        wasDown = down;
        return r;
    }

    public String displayName() {
        if (listening) return "...";
        if (key < 0) return "Нет";
        if (key >= MOUSE_BASE) return "Мышь " + (key - MOUSE_BASE + 1);
        try {
            return InputUtil.fromKeyCode(key, 0).getLocalizedText().getString();
        } catch (Exception e) {
            return "Key " + key;
        }
    }

    @Override public JsonElement save() { return new JsonPrimitive(key); }
    @Override public void load(JsonElement e) { if (e != null && e.isJsonPrimitive()) key = e.getAsInt(); }
}
