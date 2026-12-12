package dev.ocl.client.anim;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Формулы для дорожек анимации: «sin(t*40)*8*(1-t)». Компилируются один раз и считаются быстро. Чистая Java.
 *
 * Переменные: t — время анимации 0..1, s — секунды с начала, v — значение кривой дорожки (до формулы),
 * d — длительность в секундах, p — сила запуска (1 = обычная), k — номер повтора дорожки (0, 1, 2…).
 * Функции: sin cos tan asin acos atan atan2 abs sqrt exp ln pow min max clamp lerp smooth step sign floor ceil round fract mod
 *          noise rand saw tri sq if(условие, да, нет). Константы: pi tau e.
 */
public final class AnimExpr {
    private interface N { double ev(double[] x); }

    private final N root;

    private AnimExpr(N root) { this.root = root; }

    private static final Map<String, AnimExpr> CACHE = new HashMap<>();
    private static final Map<String, String> ERRORS = new HashMap<>();

    /** Скомпилированная формула или null (пусто или ошибка — текст ошибки в error()). */
    public static AnimExpr get(String src) {
        if (src == null) return null;
        String key = src.strip();
        if (key.isEmpty()) return null;
        if (CACHE.containsKey(key)) return CACHE.get(key);
        if (ERRORS.containsKey(key)) return null;
        if (CACHE.size() + ERRORS.size() > 400) { CACHE.clear(); ERRORS.clear(); }
        try {
            AnimExpr e = new AnimExpr(new Parser(key).parse());
            CACHE.put(key, e);
            return e;
        } catch (RuntimeException ex) {
            ERRORS.put(key, ex.getMessage() == null ? "ошибка" : ex.getMessage());
            return null;
        }
    }

    /** Текст ошибки формулы или пустая строка, если всё хорошо (или формулы нет). */
    public static String error(String src) {
        if (src == null || src.isBlank()) return "";
        get(src);
        String e = ERRORS.get(src.strip());
        return e == null ? "" : e;
    }

    public double eval(double t, double s, double v, double d, double p, double k) {
        double r = root.ev(new double[]{t, s, v, d, p, k});
        return Double.isNaN(r) || Double.isInfinite(r) ? 0 : r;
    }

    // ------------------------------------------------------------------ шум

    private static double hash(int n) {
        n = (n << 13) ^ n;
        return 1.0 - ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7fffffff) / 1073741824.0;
    }

    /** Плавный шум −1..1 (одномерный). */
    public static double noise(double x) {
        int i = (int) Math.floor(x);
        double f = x - i;
        double u = f * f * (3 - 2 * f);
        return hash(i) * (1 - u) + hash(i + 1) * u;
    }

    private static double fract(double x) { return x - Math.floor(x); }

    // ------------------------------------------------------------------ разбор

    private static final class Parser {
        final String s;
        int pos;

        Parser(String src) { this.s = src.toLowerCase(Locale.ROOT).replace(" ", "").replace("\t", ""); }

        N parse() {
            N r = expr();
            if (pos < s.length()) throw new IllegalArgumentException("лишний символ «" + s.charAt(pos) + "»");
            return r;
        }

        boolean eat(char c) {
            if (pos < s.length() && s.charAt(pos) == c) { pos++; return true; }
            return false;
        }

        N expr() {
            N v = term();
            while (true) {
                if (eat('+')) { N a = v, b = term(); v = x -> a.ev(x) + b.ev(x); }
                else if (eat('-')) { N a = v, b = term(); v = x -> a.ev(x) - b.ev(x); }
                else return v;
            }
        }

        N term() {
            N v = unary();
            while (true) {
                if (eat('*')) { N a = v, b = unary(); v = x -> a.ev(x) * b.ev(x); }
                else if (eat('/')) { N a = v, b = unary(); v = x -> { double d = b.ev(x); return d == 0 ? 0 : a.ev(x) / d; }; }
                else if (eat('%')) { N a = v, b = unary(); v = x -> { double d = b.ev(x); return d == 0 ? 0 : a.ev(x) % d; }; }
                else return v;
            }
        }

        N unary() {
            if (eat('-')) { N a = unary(); return x -> -a.ev(x); }
            if (eat('+')) return unary();
            N b = atom();
            if (eat('^')) { N e = unary(); N base = b; return x -> Math.pow(base.ev(x), e.ev(x)); }
            return b;
        }

        N atom() {
            if (eat('(')) {
                N v = expr();
                if (!eat(')')) throw new IllegalArgumentException("не закрыта скобка");
                return v;
            }
            if (pos >= s.length()) throw new IllegalArgumentException("формула оборвана");
            char c = s.charAt(pos);
            if (Character.isDigit(c) || c == '.') {
                int st = pos;
                while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
                double val;
                try { val = Double.parseDouble(s.substring(st, pos)); }
                catch (NumberFormatException e) { throw new IllegalArgumentException("плохое число «" + s.substring(st, pos) + "»"); }
                return x -> val;
            }
            if (Character.isLetter(c) || c == '_') {
                int st = pos;
                while (pos < s.length() && (Character.isLetterOrDigit(s.charAt(pos)) || s.charAt(pos) == '_')) pos++;
                String name = s.substring(st, pos);
                if (eat('(')) {
                    java.util.List<N> args = new java.util.ArrayList<>();
                    if (!eat(')')) {
                        do { args.add(expr()); } while (eat(','));
                        if (!eat(')')) throw new IllegalArgumentException("не закрыта скобка у " + name);
                    }
                    return call(name, args);
                }
                switch (name) {
                    case "t": return x -> x[0];
                    case "s": return x -> x[1];
                    case "v": return x -> x[2];
                    case "d": return x -> x[3];
                    case "p": return x -> x[4];
                    case "k": return x -> x[5];
                    case "pi": return x -> Math.PI;
                    case "tau": return x -> Math.PI * 2;
                    case "e": return x -> Math.E;
                    default: throw new IllegalArgumentException("неизвестное имя «" + name + "»");
                }
            }
            throw new IllegalArgumentException("неожиданный символ «" + c + "»");
        }

        private void need(String name, java.util.List<N> a, int n) {
            if (a.size() != n) throw new IllegalArgumentException(name + " ждёт " + n + " арг.");
        }

        N call(String name, java.util.List<N> a) {
            switch (name) {
                case "sin": need(name, a, 1); { N p = a.get(0); return x -> Math.sin(p.ev(x)); }
                case "cos": need(name, a, 1); { N p = a.get(0); return x -> Math.cos(p.ev(x)); }
                case "tan": need(name, a, 1); { N p = a.get(0); return x -> Math.tan(p.ev(x)); }
                case "asin": need(name, a, 1); { N p = a.get(0); return x -> Math.asin(Math.max(-1, Math.min(1, p.ev(x)))); }
                case "acos": need(name, a, 1); { N p = a.get(0); return x -> Math.acos(Math.max(-1, Math.min(1, p.ev(x)))); }
                case "atan": need(name, a, 1); { N p = a.get(0); return x -> Math.atan(p.ev(x)); }
                case "atan2": need(name, a, 2); { N p = a.get(0), q = a.get(1); return x -> Math.atan2(p.ev(x), q.ev(x)); }
                case "abs": need(name, a, 1); { N p = a.get(0); return x -> Math.abs(p.ev(x)); }
                case "sqrt": need(name, a, 1); { N p = a.get(0); return x -> Math.sqrt(Math.max(0, p.ev(x))); }
                case "exp": need(name, a, 1); { N p = a.get(0); return x -> Math.exp(Math.max(-60, Math.min(60, p.ev(x)))); }
                case "ln": need(name, a, 1); { N p = a.get(0); return x -> { double v = p.ev(x); return v <= 0 ? 0 : Math.log(v); }; }
                case "floor": need(name, a, 1); { N p = a.get(0); return x -> Math.floor(p.ev(x)); }
                case "ceil": need(name, a, 1); { N p = a.get(0); return x -> Math.ceil(p.ev(x)); }
                case "round": need(name, a, 1); { N p = a.get(0); return x -> Math.rint(p.ev(x)); }
                case "fract": need(name, a, 1); { N p = a.get(0); return x -> fract(p.ev(x)); }
                case "sign": need(name, a, 1); { N p = a.get(0); return x -> Math.signum(p.ev(x)); }
                case "smooth": need(name, a, 1); { N p = a.get(0); return x -> { double u = Math.max(0, Math.min(1, p.ev(x))); return u * u * (3 - 2 * u); }; }
                case "noise": need(name, a, 1); { N p = a.get(0); return x -> noise(p.ev(x)); }
                case "rand": need(name, a, 1); { N p = a.get(0); return x -> hash((int) Math.floor(p.ev(x))); }
                case "saw": need(name, a, 1); { N p = a.get(0); return x -> fract(p.ev(x)) * 2 - 1; }
                case "tri": need(name, a, 1); { N p = a.get(0); return x -> Math.abs(fract(p.ev(x)) * 4 - 2) - 1; }
                case "sq": need(name, a, 1); { N p = a.get(0); return x -> fract(p.ev(x)) < 0.5 ? 1 : -1; }
                case "pow": need(name, a, 2); { N p = a.get(0), q = a.get(1); return x -> Math.pow(p.ev(x), q.ev(x)); }
                case "min": need(name, a, 2); { N p = a.get(0), q = a.get(1); return x -> Math.min(p.ev(x), q.ev(x)); }
                case "max": need(name, a, 2); { N p = a.get(0), q = a.get(1); return x -> Math.max(p.ev(x), q.ev(x)); }
                case "mod": need(name, a, 2); { N p = a.get(0), q = a.get(1); return x -> { double d = q.ev(x); return d == 0 ? 0 : p.ev(x) - d * Math.floor(p.ev(x) / d); }; }
                case "step": need(name, a, 2); { N p = a.get(0), q = a.get(1); return x -> q.ev(x) >= p.ev(x) ? 1 : 0; }
                case "clamp": need(name, a, 3); { N p = a.get(0), lo = a.get(1), hi = a.get(2); return x -> Math.max(lo.ev(x), Math.min(hi.ev(x), p.ev(x))); }
                case "lerp": need(name, a, 3); { N p = a.get(0), q = a.get(1), u = a.get(2); return x -> { double m = p.ev(x); return m + (q.ev(x) - m) * u.ev(x); }; }
                case "if": need(name, a, 3); { N c = a.get(0), y = a.get(1), n = a.get(2); return x -> c.ev(x) > 0 ? y.ev(x) : n.ev(x); }
                default: throw new IllegalArgumentException("неизвестная функция «" + name + "»");
            }
        }
    }
}
