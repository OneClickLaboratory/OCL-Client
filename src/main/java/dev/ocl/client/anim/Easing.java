package dev.ocl.client.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * Функции плавности для анимаций: t 0..1 → 0..1 (у «back», «elastic» и «bounce» значение может выходить за границы).
 * Первые девять идентификаторов — старые (файлы анимаций с ними продолжают работать), дальше идут семейства
 * «sine/quad/cubic/quart/quint/expo/circ/back/elastic/bounce» с вариантами _in, _out, _inout. Чистая Java.
 */
public final class Easing {
    private Easing() {}

    /** Служебные режимы ключа (не плавности): ступенька и кривая Безье с ручками. */
    public static final String HOLD = "hold", BEZIER = "bezier";

    public static final String[] FAMILIES = {"sine", "quad", "cubic", "quart", "quint", "expo", "circ", "back", "elastic", "bounce"};
    public static final String[] FAMILY_TITLES = {"Синус", "Квадрат", "Куб", "4-я степень", "5-я степень", "Экспонента", "Окружность", "Заброс (back)", "Пружина", "Подпрыгивание"};
    private static final String[] MODES = {"in", "out", "inout"};
    private static final String[] MODE_TITLES = {"разгон", "торможение", "разгон и торможение"};

    public static final String[] IDS;
    public static final String[] TITLES;

    static {
        List<String> ids = new ArrayList<>(), titles = new ArrayList<>();
        String[] oldIds = {"linear", "smooth", "in", "out", "inout", "back", "elastic", "bounce", "sine"};
        String[] oldTitles = {"Линейно", "Плавно", "Разгон", "Торможение", "Разгон и торможение", "С отскоком", "Пружина", "Подпрыгивание", "Синус"};
        for (int i = 0; i < oldIds.length; i++) { ids.add(oldIds[i]); titles.add(oldTitles[i]); }
        for (int f = 0; f < FAMILIES.length; f++)
            for (int m = 0; m < MODES.length; m++) {
                ids.add(FAMILIES[f] + "_" + MODES[m]);
                titles.add(FAMILY_TITLES[f] + ": " + MODE_TITLES[m]);
            }
        IDS = ids.toArray(new String[0]);
        TITLES = titles.toArray(new String[0]);
    }

    public static String title(String id) {
        if (HOLD.equals(id)) return "Ступенька";
        if (BEZIER.equals(id)) return "Кривая Безье";
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return TITLES[i];
        return TITLES[1];
    }

    /** Следующая плавность по кругу (для кнопки-переключателя). */
    public static String next(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return IDS[(i + 1) % IDS.length];
        return IDS[0];
    }

    /** Варианты «подпись|код» для списка плавностей в блоках Graphs. */
    public static String[] enumPairs() {
        String[] r = new String[IDS.length];
        for (int i = 0; i < IDS.length; i++) r[i] = TITLES[i] + "|\"" + IDS[i] + "\"";
        return r;
    }

    /** Плавность, ступенька или Безье — всё, что допустимо как режим ключа. */
    public static boolean knownMode(String id) {
        return id != null && (id.isEmpty() || HOLD.equals(id) || BEZIER.equals(id) || known(id));
    }

    public static boolean known(String id) {
        if (id == null) return false;
        for (String s : IDS) if (s.equals(id)) return true;
        return false;
    }

    // ------------------------------------------------------------------ вычисление

    private static double inFn(int fam, double t) {
        switch (fam) {
            case 0: return 1 - Math.cos(t * Math.PI / 2);
            case 1: return t * t;
            case 2: return t * t * t;
            case 3: return t * t * t * t;
            case 4: return t * t * t * t * t;
            case 5: return t <= 0 ? 0 : Math.pow(2, 10 * t - 10);
            case 6: return 1 - Math.sqrt(Math.max(0, 1 - t * t));
            case 7: { double c1 = 1.70158, c3 = c1 + 1; return c3 * t * t * t - c1 * t * t; }
            case 8: return -Math.pow(2, 10 * t - 10) * Math.sin((t * 10 - 10.75) * (2 * Math.PI / 3));
            default: return 1 - bounceOut(1 - t);
        }
    }

    private static double bounceOut(double t) {
        double n1 = 7.5625, d1 = 2.75;
        if (t < 1 / d1) return n1 * t * t;
        if (t < 2 / d1) { t -= 1.5 / d1; return n1 * t * t + 0.75; }
        if (t < 2.5 / d1) { t -= 2.25 / d1; return n1 * t * t + 0.9375; }
        t -= 2.625 / d1;
        return n1 * t * t + 0.984375;
    }

    private static double family(int fam, int mode, double t) {
        switch (mode) {
            case 0: return inFn(fam, t);
            case 1: return 1 - inFn(fam, 1 - t);
            default: return t < 0.5 ? inFn(fam, 2 * t) / 2 : 1 - inFn(fam, 2 - 2 * t) / 2;
        }
    }

    public static double apply(String id, double t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        if (id == null) return t * t * (3 - 2 * t);
        switch (id) {
            case "linear": return t;
            case "smooth": return t * t * (3 - 2 * t);
            case "in": return t * t * t;
            case "out": { double u = 1 - t; return 1 - u * u * u; }
            case "inout": return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
            case "back": {
                double c1 = 1.70158, c3 = c1 + 1, u = t - 1;
                return 1 + c3 * u * u * u + c1 * u * u;
            }
            case "elastic": return Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1;
            case "bounce": return bounceOut(t);
            case "sine": return -(Math.cos(Math.PI * t) - 1) / 2;
            default: break;
        }
        int us = id.lastIndexOf('_');
        if (us > 0) {
            String fam = id.substring(0, us), mode = id.substring(us + 1);
            int fi = -1, mi = -1;
            for (int i = 0; i < FAMILIES.length; i++) if (FAMILIES[i].equals(fam)) fi = i;
            for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(mode)) mi = i;
            if (fi >= 0 && mi >= 0) return family(fi, mi, t);
        }
        return t * t * (3 - 2 * t);
    }
}
