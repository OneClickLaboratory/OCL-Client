package dev.ocl.client.module.misc;

import dev.ocl.client.gui.menu.MenuSounds;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.ThreadLocalRandom;

/** Звуки нажатия клавиш и кнопок мыши: отдельный звук для обычных клавиш, пробела, Enter, Backspace/Delete, Shift/Ctrl/Alt, отпускания и мыши. */
public class KeySoundsModule extends Module {
    public static KeySoundsModule INSTANCE;

    private final ModeSetting where = add(new ModeSetting("Когда играть", "Везде", "Везде", "Только в меню и чате", "Только в игре"));
    private final NumberSetting volume = add(new NumberSetting("Громкость (%)", 60, 0, 200, 5));
    private final BoolSetting random = add(new BoolSetting("Лёгкая случайность высоты тона", true));
    private final BoolSetting repeat = add(new BoolSetting("Звук при удержании клавиши (повтор)", false));
    private final ModeSetting normal;
    private final ModeSetting space;
    private final ModeSetting enter;
    private final ModeSetting back;
    private final ModeSetting mods;
    private final ModeSetting release;
    private final ModeSetting mouse;
    private long last;

    public KeySoundsModule() {
        super("Звуки клавиш", "Звук при нажатии клавиш и кнопок мыши: свой на обычные клавиши, пробел, Enter, Backspace, Shift/Ctrl/Alt, отпускание и клики", Category.UTIL);
        INSTANCE = this;
        String[] l = MenuSounds.choices();
        normal = add(new ModeSetting("Обычные клавиши", "Хэт", l));
        space = add(new ModeSetting("Пробел", "Выкл", l));
        enter = add(new ModeSetting("Enter", "Выкл", l));
        back = add(new ModeSetting("Backspace / Delete", "Выкл", l));
        mods = add(new ModeSetting("Shift / Ctrl / Alt", "Выкл", l));
        release = add(new ModeSetting("Отпускание клавиши", "Выкл", l));
        mouse = add(new ModeSetting("Клик мыши", "Выкл", l));
        add(new ButtonSetting("Обновить список файлов", () -> {
            String[] n = MenuSounds.choices();
            for (ModeSetting m : new ModeSetting[]{normal, space, enter, back, mods, release, mouse}) m.setModes(n);
        }));
        add(new ButtonSetting("Открыть папку со звуками", () -> {
            try { Util.getOperatingSystem().open(MenuSounds.dir().toURI()); } catch (Throwable ignored) {}
        }));
    }

    private boolean allowed() {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean screen = mc.currentScreen != null;
        if (where.is("Только в меню и чате")) return screen;
        if (where.is("Только в игре")) return !screen;
        return true;
    }

    private void play(ModeSetting choice, float pitch) {
        long now = System.currentTimeMillis();
        if (now - last < 18) return;
        last = now;
        float p = random.get() ? pitch * (0.94f + ThreadLocalRandom.current().nextFloat() * 0.12f) : pitch;
        MenuSounds.play(choice.get(), p, (float) (volume.get() / 100.0));
    }

    /** Из Keyboard.onKey (action: 0 отпущена, 1 нажата, 2 повтор). */
    public static void onKey(long window, int key, int action) {
        KeySoundsModule m = INSTANCE;
        if (m == null || !m.isEnabled() || key < 0) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getWindow() == null || window != mc.getWindow().getHandle() || !m.allowed()) return;
        if (action == GLFW.GLFW_RELEASE) { m.play(m.release, 0.9f); return; }
        if (action == GLFW.GLFW_REPEAT && !m.repeat.get()) return;
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> m.play(m.space, 0.9f);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> m.play(m.enter, 1.0f);
            case GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_DELETE -> m.play(m.back, 0.8f);
            case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT, GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL,
                 GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> m.play(m.mods, 0.85f);
            default -> m.play(m.normal, 1.0f);
        }
    }

    /** Из Mouse.onMouseButton. */
    public static void onMouse(long window, int action) {
        KeySoundsModule m = INSTANCE;
        if (m == null || !m.isEnabled() || action != GLFW.GLFW_PRESS) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getWindow() == null || window != mc.getWindow().getHandle() || !m.allowed()) return;
        m.play(m.mouse, 1.1f);
    }

    // ---- для страницы Sounds ----
    public java.util.LinkedHashMap<String, ModeSetting> slotMap() {
        java.util.LinkedHashMap<String, ModeSetting> m = new java.util.LinkedHashMap<>();
        m.put("Обычные клавиши", normal);
        m.put("Пробел", space);
        m.put("Enter", enter);
        m.put("Backspace / Delete", back);
        m.put("Shift / Ctrl / Alt", mods);
        m.put("Отпускание клавиши", release);
        m.put("Клик мыши", mouse);
        return m;
    }
    public ModeSetting whereSetting() { return where; }
    public NumberSetting volumeSetting() { return volume; }
    public BoolSetting randomSetting() { return random; }
    public BoolSetting repeatSetting() { return repeat; }
}
