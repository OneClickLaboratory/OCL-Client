package dev.ocl.client.maker;

import dev.ocl.client.module.render.CustomCursorModule;
import dev.ocl.client.util.DataStore;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;

/**
 * Системный курсор GLFW из проекта Maker. Картинка и точка клика передаются в GLFW,
 * поэтому курсор работает и в меню, и в инвентаре, и за пределами игрового экрана.
 * Когда функция выключена (или выбран «Системный»), возвращается обычная стрелка.
 */
public final class CursorEngine {
    private static final class State {
        String name = "";
    }

    private static State state;
    private static long cursor;
    private static long window;
    private static String appliedKey = "";
    private static int revision;

    private CursorEngine() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load("maker_cursor.json", State.class, new State());
            if (state.name == null) state.name = "";
        }
        return state;
    }

    /** Имя активного проекта (пусто — системный курсор). */
    public static String activeName() { return st().name; }

    public static void setActive(String name) {
        st().name = name == null ? "" : name;
        DataStore.save("maker_cursor.json", st());
        reload();
    }

    /** Версия проекта: меняется после сохранения/применения, чтобы движок перечитал курсор. */
    public static int revision() { return revision; }

    /** Перечитать активный курсор (после сохранения проекта или смены настроек). */
    public static void reload() {
        revision++;
        appliedKey = "";
    }

    /** Активный проект или null, если он не выбран/не читается. */
    public static CursorDef activeDef() {
        String n = st().name;
        if (n == null || n.isEmpty()) return null;
        CursorDef d = MakerStore.loadJson(MakerStore.CURSORS, MakerStore.safe(n) + ".json", CursorDef.class);
        return d == null ? null : d.normalize();
    }

    /** Вызывается каждый клиентский тик: применяет курсор только при изменениях. */
    public static void tick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        long win = mc.getWindow().getHandle();
        if (win == 0 || GLFW.glfwGetCurrentContext() == 0) return;

        CustomCursorModule m = CustomCursorModule.INSTANCE;
        boolean on = m != null && m.isEnabled();
        String key = on ? m.cursorKey() : "off";
        if (win == window && key.equals(appliedKey)) return;

        CursorDef def = on ? m.cursorDef() : null;
        apply(win, key, def, on ? m.scaleFactor() : 1);
    }

    private static void apply(long win, String key, CursorDef def, int userScale) {
        destroy();
        window = win;
        appliedKey = key;
        if (def == null) {
            GLFW.glfwSetCursor(win, 0);
            return;
        }

        int factor = Math.max(1, Math.min(8, userScale));
        try {
            float[] sx = new float[1], sy = new float[1];
            GLFW.glfwGetWindowContentScale(win, sx, sy);
            factor = Math.max(1, Math.round(factor * Math.max(sx[0], sy[0])));
        } catch (Throwable ignored) {}
        while (def.size * factor > 256 && factor > 1) factor--;

        long created = create(def, factor);
        if (created == 0) {
            // GLFW не принял картинку — не спамим попытками каждый тик.
            GLFW.glfwSetCursor(win, 0);
            return;
        }
        GLFW.glfwSetCursor(win, created);
        cursor = created;
    }

    private static long create(CursorDef def, int factor) {
        int w = def.size * factor;
        if (w <= 0 || w > 256) return 0;
        ByteBuffer data = BufferUtils.createByteBuffer(w * w * 4);
        for (int y = 0; y < w; y++) {
            int sy = Math.min(def.size - 1, y / factor);
            for (int x = 0; x < w; x++) {
                int sx = Math.min(def.size - 1, x / factor);
                int argb = def.px[sy * def.size + sx];
                data.put((byte) (argb >> 16));
                data.put((byte) (argb >> 8));
                data.put((byte) argb);
                data.put((byte) (argb >>> 24));
            }
        }
        data.flip();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GLFWImage img = GLFWImage.malloc(stack).width(w).height(w).pixels(data);
            int hx = Math.max(0, Math.min(w - 1, def.hotX * factor));
            int hy = Math.max(0, Math.min(w - 1, def.hotY * factor));
            return GLFW.glfwCreateCursor(img, hx, hy);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void destroy() {
        if (cursor == 0) return;
        try {
            if (window != 0 && GLFW.glfwGetCurrentContext() != 0) GLFW.glfwSetCursor(window, 0);
            GLFW.glfwDestroyCursor(cursor);
        } catch (Throwable ignored) {
            // окно уже могло закрыться
        }
        cursor = 0;
        window = 0;
        appliedKey = "";
    }

    /** Вернуть системный курсор при выходе из игры. */
    public static void shutdown() {
        destroy();
        window = 0;
        appliedKey = "";
    }
}
