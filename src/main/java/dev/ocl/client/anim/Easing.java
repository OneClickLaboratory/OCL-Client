package dev.ocl.client.anim;

/** Функции плавности для анимаций: t 0..1 → 0..1 (у «back», «elastic» и «bounce» значение может выходить за границы). Чистая Java. */
public final class Easing {
    private Easing() {}

    public static final String[] IDS = {"linear", "smooth", "in", "out", "inout", "back", "elastic", "bounce", "sine"};
    public static final String[] TITLES = {"Линейно", "Плавно", "Разгон", "Торможение", "Разгон и торможение", "С отскоком", "Пружина", "Подпрыгивание", "Синус"};

    public static String title(String id) {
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

    public static boolean known(String id) {
        for (String s : IDS) if (s.equals(id)) return true;
        return false;
    }

    public static double apply(String id, double t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        if (id == null) return t * t * (3 - 2 * t);
        switch (id) {
            case "linear": return t;
            case "in": return t * t * t;
            case "out": { double u = 1 - t; return 1 - u * u * u; }
            case "inout": return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
            case "back": {
                double c1 = 1.70158, c3 = c1 + 1, u = t - 1;
                return 1 + c3 * u * u * u + c1 * u * u;
            }
            case "elastic": return Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1;
            case "bounce": {
                double n1 = 7.5625, d1 = 2.75;
                if (t < 1 / d1) return n1 * t * t;
                if (t < 2 / d1) { t -= 1.5 / d1; return n1 * t * t + 0.75; }
                if (t < 2.5 / d1) { t -= 2.25 / d1; return n1 * t * t + 0.9375; }
                t -= 2.625 / d1;
                return n1 * t * t + 0.984375;
            }
            case "sine": return -(Math.cos(Math.PI * t) - 1) / 2;
            default: return t * t * (3 - 2 * t);
        }
    }
}
