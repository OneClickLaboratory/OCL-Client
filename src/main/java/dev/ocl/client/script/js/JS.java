package dev.ocl.client.script.js;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/** Значения и преобразования JS. Числа — всегда Double, undefined — JS.UNDEF, null — Java null. */
public final class JS {
    private JS() {}

    public static final Object UNDEF = new Object() { @Override public String toString() { return "undefined"; } };

    private static final Pattern NUM = Pattern.compile("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?");

    public static boolean nullish(Object v) { return v == null || v == UNDEF; }

    public static boolean truthy(Object v) {
        if (v == null || v == UNDEF) return false;
        if (v instanceof Boolean b) return b;
        if (v instanceof Double d) return d != 0 && !d.isNaN();
        if (v instanceof String s) return !s.isEmpty();
        return true;
    }

    public static double toNum(Object v) {
        if (v instanceof Double d) return d;
        if (v == UNDEF) return Double.NaN;
        if (v == null) return 0;
        if (v instanceof Boolean b) return b ? 1 : 0;
        if (v instanceof String s) {
            s = s.trim();
            if (s.isEmpty()) return 0;
            if (s.startsWith("0x") || s.startsWith("0X")) {
                try { return Long.parseLong(s.substring(2), 16); } catch (NumberFormatException e) { return Double.NaN; }
            }
            if (s.equals("Infinity") || s.equals("+Infinity")) return Double.POSITIVE_INFINITY;
            if (s.equals("-Infinity")) return Double.NEGATIVE_INFINITY;
            if (!NUM.matcher(s).matches()) return Double.NaN;
            try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
        }
        if (v instanceof JSArray a) {
            if (a.list.isEmpty()) return 0;
            if (a.list.size() == 1) return toNum(a.list.get(0));
        }
        return Double.NaN;
    }

    public static int toInt32(Object v) {
        double d = toNum(v);
        if (Double.isNaN(d) || Double.isInfinite(d)) return 0;
        return (int) (long) d;
    }

    public static String numToStr(double d) {
        if (Double.isNaN(d)) return "NaN";
        if (Double.isInfinite(d)) return d > 0 ? "Infinity" : "-Infinity";
        if (d == 0) return "0";
        if (d == Math.rint(d) && Math.abs(d) < 1e21) {
            if (Math.abs(d) < 9e18) return Long.toString((long) d);
            return new BigDecimal(d).toBigInteger().toString();
        }
        double a = Math.abs(d);
        String s = Double.toString(d);
        if (s.indexOf('E') < 0) return s;
        if (a >= 1e-6 && a < 1e21) return new BigDecimal(s).stripTrailingZeros().toPlainString();
        // 1.0E-7 → 1e-7, 1.5E25 → 1.5e+25
        String m = s.substring(0, s.indexOf('E'));
        String e = s.substring(s.indexOf('E') + 1);
        if (m.endsWith(".0")) m = m.substring(0, m.length() - 2);
        return m + "e" + (e.startsWith("-") ? e : "+" + e);
    }

    public static String toStr(Object v) {
        if (v == UNDEF) return "undefined";
        if (v == null) return "null";
        if (v instanceof String s) return s;
        if (v instanceof Double d) return numToStr(d);
        if (v instanceof Boolean b) return b ? "true" : "false";
        if (v instanceof JSArray a) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.list.size(); i++) {
                if (i > 0) sb.append(',');
                Object x = a.list.get(i);
                if (!nullish(x)) sb.append(toStr(x));
            }
            return sb.toString();
        }
        if (v instanceof HostObject h) return h.hostString();
        if (v instanceof JSFunction) return "function";
        if (v instanceof JSObject o) {
            Object n = o.get("message");
            if (o.get("name") instanceof String nm && (nm.endsWith("Error"))) {
                return nm + (n instanceof String m && !m.isEmpty() ? ": " + m : "");
            }
            return "[object Object]";
        }
        return String.valueOf(v);
    }

    public static String typeOf(Object v) {
        if (v == UNDEF) return "undefined";
        if (v == null) return "object";
        if (v instanceof Boolean) return "boolean";
        if (v instanceof Double) return "number";
        if (v instanceof String) return "string";
        if (v instanceof JSFunction) return "function";
        return "object";
    }

    public static boolean strictEq(Object a, Object b) {
        if (a == b) return !(a instanceof Double d) || !d.isNaN();
        if (a instanceof HostObject x && b instanceof HostObject) return x.hostSame(b);
        if (a instanceof Double x && b instanceof Double y) return x.doubleValue() == y.doubleValue();
        if (a instanceof String x && b instanceof String y) return x.equals(y);
        if (a instanceof Boolean x && b instanceof Boolean y) return x.equals(y);
        return false;
    }

    public static boolean looseEq(Object a, Object b) {
        if (nullish(a) && nullish(b)) return true;
        if (nullish(a) || nullish(b)) return false;
        if (a instanceof HostObject x && b instanceof HostObject) return x.hostSame(b);
        if (a instanceof JSObject && b instanceof JSObject) return a == b;
        if (a instanceof String && b instanceof String) return a.equals(b);
        if (a instanceof JSObject || b instanceof JSObject) {
            // объект против примитива: сравниваем по строке
            return toStr(a).equals(toStr(b));
        }
        if (a instanceof Boolean || b instanceof Boolean || a instanceof Double || b instanceof Double) return toNum(a) == toNum(b);
        return false;
    }

    /** Ключ свойства: числа превращаются в строки без ".0". */
    public static String key(Object k) {
        return k instanceof String s ? s : toStr(k);
    }
}
