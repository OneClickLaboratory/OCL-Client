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

        // ---- шаблоны на новых возможностях: Безье, шум, формулы, метки, ванильные каналы

        AnimDef.Anim slash = a("Свой взмах (без ванильного)", "swing", 320,
                t("vanilla.swing", "linear", 0, -100, 1, -100),
                t("hand.ry", "inout", 0, 0, 0.25, 28, 0.6, -38, 1, 0),
                t("hand.rz", "out", 0, 0, 0.25, 18, 0.6, -24, 1, 0),
                t("hand.z", "out", 0, 0, 0.3, 7, 1, 0));
        slash.tracks.get(1).keys.get(1).ip = Easing.BEZIER;
        slash.tracks.get(1).keys.get(2).ip = Easing.BEZIER;
        r.add(new Preset("Свой взмах (без ванильного)", "Ванильный взмах выключен, рука рубит по дуге", slash, new String[0]));

        AnimDef.Anim hurt = a("Тряска от урона", "hurt", 450,
                t("cam.yaw", "linear", 0, 0, 1, 0), t("cam.pitch", "linear", 0, 0, 1, 0), t("flash", "out", 0, 30, 1, 0));
        hurt.tracks.get(0).noiseAmp = 3.2; hurt.tracks.get(0).noiseFreq = 14; hurt.tracks.get(0).env = "decay";
        hurt.tracks.get(1).noiseAmp = 2.4; hurt.tracks.get(1).noiseFreq = 11; hurt.tracks.get(1).noiseSeed = 5; hurt.tracks.get(1).env = "decay";
        hurt.color = 0xFF2020;
        r.add(new Preset("Тряска от урона", "Камера дрожит шумом и затухает, красная вспышка", hurt, new String[0]));

        AnimDef.Anim breath = a("Дыхание при беге", "sprint", 900,
                t("hand.y", "sine", 0, 0, 0.5, -1.6, 1, 0), t("cam.pitch", "sine", 0, 0, 0.5, 0.5, 1, 0));
        breath.loops = 0; breath.stopOn = "sprint_end"; breath.fadeIn = 250; breath.fadeOut = 300; breath.when = "ground";
        r.add(new Preset("Дыхание при беге", "Бесконечная качка, пока бежишь; плавно включается и гаснет", breath, new String[0]));

        AnimDef.Anim spring = a("Пружинящая рука", "hotbar", 700,
                t("hand.y", "linear", 0, 0, 1, 0), t("hand.s", "linear", 0, 0, 1, 0));
        spring.tracks.get(0).expr = "(1-t)*(-14)*cos(t*28)*exp(-t*3)*(-1)";
        spring.tracks.get(1).expr = "sin(t*30)*exp(-t*5)*18";
        spring.tracks.add(t("vanilla.equip", "linear", 0, -100, 1, -100));
        r.add(new Preset("Пружинящая рука (формулы)", "Смена слота: рука болтается по формулам, ванильный подъём выключен", spring, new String[0]));

        AnimDef.Anim cine = a("Кинематографичный удар", "attack", 600,
                t("cam.fov", "out", 0, 0, 0.15, -9, 1, 0), t("hand.rx", "out", 0, 0, 0.2, -30, 1, 0));
        cine.marks.add(new AnimDef.Marker(0.15, "fire", "impact"));
        r.add(new Preset("Кинематографичный удар + метка", "На 15% времени вызывается событие impact — на него можно повесить другие анимации", cine, new String[]{"impact"}));

        AnimDef.Anim impact = a("Эхо удара", "impact", 500,
                t("screen.s", "out", 0, -4, 1, 0), t("flash", "out", 0, 22, 1, 0));
        impact.fadeIn = 20;
        r.add(new Preset("Эхо удара (по событию impact)", "Вторая анимация: срабатывает от метки первой", impact, new String[]{"impact"}));

        return r;
    }

    private static AnimDef.Anim tint(AnimDef.Anim x, int rgb) {
        x.color = rgb;
        return x;
    }
}
