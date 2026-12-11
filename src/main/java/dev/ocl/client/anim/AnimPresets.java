package dev.ocl.client.anim;

import java.util.ArrayList;
import java.util.List;

/** Готовые шаблоны анимаций: берёшь, подгоняешь под себя. Чистая Java. */
public final class AnimPresets {
    private AnimPresets() {}

    public record Preset(String title, String note, AnimDef.Anim anim, String[] events) {}

    private static AnimDef.Anim a(String name, String trigger, int ms, AnimDef.Track... tracks) {
        AnimDef.Anim x = new AnimDef.Anim();
        x.name = name;
        x.trigger = trigger;
        x.duration = ms;
        for (AnimDef.Track t : tracks) x.tracks.add(t);
        return x;
    }

    private static AnimDef.Track t(String ch, String ease, double... tv) { return new AnimDef.Track(ch, ease, tv); }

    public static List<Preset> all() {
        List<Preset> r = new ArrayList<>();

        r.add(new Preset("Отдача при ударе", "Рука с размаху вперёд, камера чуть вверх",
                a("Отдача при ударе", "attack", 240,
                        t("hand.rx", "out", 0, 0, 0.2, -18, 1, 0),
                        t("hand.z", "out", 0, 0, 0.2, 6, 1, 0),
                        t("cam.pitch", "out", 0, 0, 0.15, -1.2, 1, 0)), new String[0]));

        r.add(new Preset("Вспышка при уроне", "Красная вспышка по экрану",
                tint(a("Вспышка при уроне", "hurt", 380, t("flash", "out", 0, 38, 1, 0)), 0xFF2020), new String[0]));

        r.add(new Preset("Установка блока: толчок", "Рука подаётся вперёд и вниз",
                a("Установка блока: толчок", "block_place", 220,
                        t("hand.z", "out", 0, 0, 0.3, 5, 1, 0),
                        t("hand.y", "out", 0, 0, 0.3, -3, 1, 0)), new String[0]));

        r.add(new Preset("Ломание блока: дрожь камеры", "Короткая тряска при разрушении блока",
                a("Ломание блока: дрожь камеры", "block_break", 220,
                        t("cam.yaw", "linear", 0, 0, 0.2, 0.8, 0.4, -0.8, 0.6, 0.5, 1, 0),
                        t("cam.pitch", "out", 0, 0, 0.2, 0.7, 1, 0)), new String[0]));

        r.add(new Preset("Смена слота: подъём предмета", "Предмет выезжает снизу",
                a("Смена слота: подъём предмета", "hotbar", 260,
                        t("hand.y", "back", 0, -14, 1, 0),
                        t("hand.rx", "out", 0, 25, 1, 0)), new String[0]));

        r.add(new Preset("Окно: плавное появление", "Любое окно чуть увеличивается и подъезжает",
                a("Окно: плавное появление", "gui_open", 200,
                        t("screen.s", "out", 0, -12, 1, 0),
                        t("screen.y", "out", 0, 16, 1, 0)), new String[0]));

        r.add(new Preset("Инвентарь: выезд сбоку", "Только инвентарь игрока",
                a("Инвентарь: выезд сбоку", "inv_open", 220,
                        t("screen.x", "out", 0, -80, 1, 0)), new String[0]));

        r.add(new Preset("Прыжок: покачивание камеры", "Небольшой наклон вверх",
                a("Прыжок: покачивание камеры", "jump", 280,
                        t("cam.pitch", "sine", 0, 0, 0.35, -1.6, 1, 0)), new String[0]));

        r.add(new Preset("Приземление: удар", "Камера проседает, поле зрения сжимается",
                a("Приземление: удар", "land", 260,
                        t("cam.pitch", "out", 0, 0, 0.2, 2.5, 1, 0),
                        t("cam.fov", "out", 0, 0, 0.2, -4, 1, 0)), new String[0]));

        r.add(new Preset("Своё событие: пульс руки", "Запускается из Graphs: anim.fire(\"my_event\")",
                a("Пульс руки", "my_event", 400,
                        t("hand.s", "smooth", 0, 0, 0.5, 25, 1, 0),
                        t("hand.rz", "smooth", 0, 0, 0.5, -12, 1, 0)), new String[]{"my_event"}));
        return r;
    }

    private static AnimDef.Anim tint(AnimDef.Anim x, int rgb) {
        x.color = rgb;
        return x;
    }
}
