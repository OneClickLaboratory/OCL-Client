package dev.ocl.client.util;

import java.util.Locale;

/** Сокращение больших чисел: 1250 -> 1.25K, 3 400 000 -> 3.4M. */
public final class NumFmt {
    private static final String[] SUFFIX = {"", "K", "M", "B", "T", "Qa", "Qi"};

    private NumFmt() {}

    public static String compact(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "?";
        double x = Math.abs(v);
        int i = 0;
        while (x >= 1000 && i < SUFFIX.length - 1) { x /= 1000.0; i++; }

        String s;
        if (i == 0) {
            s = x == Math.rint(x) ? String.valueOf((long) x) : String.format(Locale.ROOT, "%.1f", x);
        } else {
            s = x >= 100 ? String.format(Locale.ROOT, "%.0f", x)
                    : x >= 10 ? String.format(Locale.ROOT, "%.1f", x)
                    : String.format(Locale.ROOT, "%.2f", x);
            if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return (v < 0 ? "-" : "") + s + SUFFIX[i];
    }
}
