package dev.ocl.client.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/** Небольшой калькулятор: + - * / % ^, скобки, sqrt/abs/sin/cos/tan/floor/ceil/round, переменные. */
public final class Expr {
    private final String s;
    private final Map<String, Double> vars;
    private int pos;

    private Expr(String s, Map<String, Double> vars) { this.s = s; this.vars = vars; }

    public static double eval(String src, Map<String, Double> vars) {
        Expr e = new Expr(src.replace(',', '.').replace(" ", "").toLowerCase(), vars);
        double v = e.expr();
        if (e.pos < e.s.length()) throw new IllegalArgumentException("лишний символ: " + e.s.charAt(e.pos));
        return v;
    }

    public static String format(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "ошибка";
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.valueOf((long) v);
        return new BigDecimal(v).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private boolean eat(char c) {
        if (pos < s.length() && s.charAt(pos) == c) { pos++; return true; }
        return false;
    }

    private double expr() {
        double v = term();
        while (true) {
            if (eat('+')) v += term();
            else if (eat('-')) v -= term();
            else return v;
        }
    }

    private double term() {
        double v = unary();
        while (true) {
            if (eat('*')) v *= unary();
            else if (eat('/')) v /= unary();
            else if (eat('%')) v %= unary();
            else return v;
        }
    }

    private double unary() {
        if (eat('-')) return -unary();
        if (eat('+')) return unary();
        double b = atom();
        if (eat('^')) return Math.pow(b, unary());
        return b;
    }

    private double atom() {
        if (eat('(')) {
            double v = expr();
            if (!eat(')')) throw new IllegalArgumentException("нет )");
            return v;
        }
        int st = pos;
        if (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) {
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
            return Double.parseDouble(s.substring(st, pos));
        }
        while (pos < s.length() && (Character.isLetter(s.charAt(pos)) || s.charAt(pos) == '_')) pos++;
        if (pos == st) throw new IllegalArgumentException("ожидалось число");
        String name = s.substring(st, pos);
        if (eat('(')) {
            double a = expr();
            if (!eat(')')) throw new IllegalArgumentException("нет )");
            return switch (name) {
                case "sqrt" -> Math.sqrt(a);
                case "abs" -> Math.abs(a);
                case "sin" -> Math.sin(Math.toRadians(a));
                case "cos" -> Math.cos(Math.toRadians(a));
                case "tan" -> Math.tan(Math.toRadians(a));
                case "floor" -> Math.floor(a);
                case "ceil" -> Math.ceil(a);
                case "round" -> Math.round(a);
                default -> throw new IllegalArgumentException("функция " + name);
            };
        }
        if (name.equals("pi")) return Math.PI;
        Double v = vars.get(name);
        if (v == null) throw new IllegalArgumentException("неизвестно: " + name);
        return v;
    }
}
