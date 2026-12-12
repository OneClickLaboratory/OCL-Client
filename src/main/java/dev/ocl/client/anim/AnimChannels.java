package dev.ocl.client.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * Каналы — то, что анимация может двигать. Значения всегда прибавляются к обычному положению, поэтому 0 = «как обычно».
 * Ванильные каналы (vanilla.*) — это проценты: 0 — как в игре, −100 — выключить штатную анимацию, +100 — вдвое сильнее.
 * Чистая Java: сами каналы применяют AnimHooks (рука, окна, вспышка) и миксины (камера, взмах, подъём предмета).
 */
public final class AnimChannels {
    private AnimChannels() {}

    public record Ch(String id, String group, String title, String unit, double min, double max, double step) {}

    public static final String G_HAND = "Основная рука", G_OFF = "Вторая рука", G_CAM = "Камера", G_SCREEN = "Окно игры", G_FLASH = "Вспышка", G_VANILLA = "Ванильные анимации", G_UI = "Блок интерфейса";
    public static final String[] GROUPS = {G_HAND, G_OFF, G_CAM, G_SCREEN, G_FLASH, G_VANILLA, G_UI};

    public static final List<Ch> ALL = new ArrayList<>();

    private static void hand(String p, String g) {
        ALL.add(new Ch(p + ".x", g, "Сдвиг вправо", "см", -60, 60, 0.5));
        ALL.add(new Ch(p + ".y", g, "Сдвиг вверх", "см", -60, 60, 0.5));
        ALL.add(new Ch(p + ".z", g, "Сдвиг вперёд", "см", -60, 60, 0.5));
        ALL.add(new Ch(p + ".rx", g, "Поворот вверх/вниз", "°", -720, 720, 1));
        ALL.add(new Ch(p + ".ry", g, "Поворот вправо/влево", "°", -720, 720, 1));
        ALL.add(new Ch(p + ".rz", g, "Наклон набок", "°", -720, 720, 1));
        ALL.add(new Ch(p + ".s", g, "Размер", "%", -90, 300, 1));
        ALL.add(new Ch(p + ".sx", g, "Растяжение вширь", "%", -90, 300, 1));
        ALL.add(new Ch(p + ".sy", g, "Растяжение ввысь", "%", -90, 300, 1));
        ALL.add(new Ch(p + ".sz", g, "Растяжение вглубь", "%", -90, 300, 1));
        ALL.add(new Ch(p + ".px", g, "Центр вращения: вправо", "см", -60, 60, 0.5));
        ALL.add(new Ch(p + ".py", g, "Центр вращения: вверх", "см", -60, 60, 0.5));
        ALL.add(new Ch(p + ".pz", g, "Центр вращения: вперёд", "см", -60, 60, 0.5));
    }

    static {
        hand("hand", G_HAND);
        hand("off", G_OFF);
        ALL.add(new Ch("cam.yaw", G_CAM, "Поворот вправо/влево", "°", -90, 90, 0.5));
        ALL.add(new Ch("cam.pitch", G_CAM, "Наклон вверх/вниз", "°", -90, 90, 0.5));
        ALL.add(new Ch("cam.fov", G_CAM, "Поле зрения", "°", -80, 80, 1));
        ALL.add(new Ch("screen.x", G_SCREEN, "Сдвиг вправо", "px", -800, 800, 1));
        ALL.add(new Ch("screen.y", G_SCREEN, "Сдвиг вниз", "px", -800, 800, 1));
        ALL.add(new Ch("screen.s", G_SCREEN, "Масштаб", "%", -90, 200, 1));
        ALL.add(new Ch("flash", G_FLASH, "Вспышка цветом (прозрачность)", "%", 0, 100, 1));
        // Блок интерфейса: двигает/увеличивает/гасит блок, у которого в редакторе интерфейса выбрана эта анимация
        ALL.add(new Ch("ui.x", G_UI, "Сдвиг вправо", "px", -400, 400, 1));
        ALL.add(new Ch("ui.y", G_UI, "Сдвиг вниз", "px", -400, 400, 1));
        ALL.add(new Ch("ui.s", G_UI, "Размер", "%", -90, 300, 1));
        ALL.add(new Ch("ui.a", G_UI, "Прозрачность (минус — гаснет)", "%", -100, 100, 1));
        ALL.add(new Ch("vanilla.swing", G_VANILLA, "Взмах руки (−100 = выключить)", "%", -100, 400, 1));
        ALL.add(new Ch("vanilla.equip", G_VANILLA, "Подъём предмета при смене (−100 = выключить)", "%", -100, 400, 1));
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

    /** Короткое имя канала для узких списков. */
    public static String shortTitle(String id) {
        Ch c = get(id);
        if (c == null) return id;
        String g = c.group();
        String p = g.equals(G_HAND) ? "Рука" : g.equals(G_OFF) ? "Вторая" : g.equals(G_CAM) ? "Камера" : g.equals(G_SCREEN) ? "Окно" : g.equals(G_VANILLA) ? "Ваниль" : "";
        return p.isEmpty() ? c.title() : p + " · " + c.title();
    }

    public static String unit(String id) {
        Ch c = get(id);
        return c == null ? "" : c.unit();
    }

    /** Типичная амплитуда для нового канала (чтобы значения сразу были заметными). */
    public static double sample(String id) {
        Ch c = get(id);
        if (c == null) return 10;
        if (c.id().startsWith("vanilla.")) return -60;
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
