package dev.ocl.client.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * Каналы — то, что анимация может двигать. Значения всегда прибавляются к обычному положению, поэтому 0 = «как обычно».
 * Чистая Java: сами каналы применяют AnimHooks (рука, окна, вспышка) и миксины камеры.
 */
public final class AnimChannels {
    private AnimChannels() {}

    public record Ch(String id, String group, String title, String unit, double min, double max, double step) {}

    public static final String G_HAND = "Основная рука", G_OFF = "Вторая рука", G_CAM = "Камера", G_SCREEN = "Окно игры", G_FLASH = "Вспышка";
    public static final String[] GROUPS = {G_HAND, G_OFF, G_CAM, G_SCREEN, G_FLASH};

    public static final List<Ch> ALL = new ArrayList<>();

    private static void hand(String p, String g) {
        ALL.add(new Ch(p + ".x", g, "Сдвиг вправо", "см", -60, 60, 1));
        ALL.add(new Ch(p + ".y", g, "Сдвиг вверх", "см", -60, 60, 1));
        ALL.add(new Ch(p + ".z", g, "Сдвиг вперёд", "см", -60, 60, 1));
        ALL.add(new Ch(p + ".rx", g, "Поворот вверх/вниз", "°", -360, 360, 1));
        ALL.add(new Ch(p + ".ry", g, "Поворот вправо/влево", "°", -360, 360, 1));
        ALL.add(new Ch(p + ".rz", g, "Наклон набок", "°", -360, 360, 1));
        ALL.add(new Ch(p + ".s", g, "Размер", "%", -90, 200, 1));
    }

    static {
        hand("hand", G_HAND);
        hand("off", G_OFF);
        ALL.add(new Ch("cam.yaw", G_CAM, "Поворот вправо/влево", "°", -45, 45, 0.5));
        ALL.add(new Ch("cam.pitch", G_CAM, "Наклон вверх/вниз", "°", -45, 45, 0.5));
        ALL.add(new Ch("cam.fov", G_CAM, "Поле зрения", "°", -60, 60, 1));
        ALL.add(new Ch("screen.x", G_SCREEN, "Сдвиг вправо", "px", -600, 600, 1));
        ALL.add(new Ch("screen.y", G_SCREEN, "Сдвиг вниз", "px", -600, 600, 1));
        ALL.add(new Ch("screen.s", G_SCREEN, "Масштаб", "%", -90, 100, 1));
        ALL.add(new Ch("flash", G_FLASH, "Вспышка цветом (прозрачность)", "%", 0, 100, 1));
    }

    public static Ch get(String id) {
        if (id == null) return null;
        for (Ch c : ALL) if (c.id().equals(id)) return c;
        return null;
    }

    public static boolean known(String id) { return get(id) != null; }

    public static String title(String id) {
        Ch c = get(id);
        return c == null ? id : c.group() + ": " + c.title();
    }

    public static String unit(String id) {
        Ch c = get(id);
        return c == null ? "" : c.unit();
    }

    /** Типичная амплитуда для нового канала (чтобы значения сразу были заметными). */
    public static double sample(String id) {
        Ch c = get(id);
        if (c == null) return 10;
        switch (c.unit()) {
            case "см": return 8;
            case "°": return c.id().startsWith("cam.") ? 3 : 25;
            case "px": return 20;
            default: return c.id().equals("flash") ? 40 : 15;
        }
    }

    /** Варианты «подпись|код» для списка выбора в блоках Graphs (код — строка JS в кавычках). */
    public static String[] enumPairs(boolean withAll) {
        List<String> r = new ArrayList<>();
        if (withAll) r.add("Все каналы|\"\"");
        for (Ch c : ALL) r.add(c.group() + ": " + c.title() + "|\"" + c.id() + "\"");
        return r.toArray(new String[0]);
    }
}
