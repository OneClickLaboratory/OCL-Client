package dev.ocl.client.script.js;

import java.util.ArrayList;
import java.util.List;

final class Lexer {
    enum T { NUM, STR, TPL, ID, PUNCT, EOF }

    static final class Tok {
        T type;
        String text = "";
        double num;
        boolean nl;
        int line;
        List<String> quasis, exprs;
        @Override public String toString() { return type == T.EOF ? "конец текста" : "'" + text + "'"; }
    }

    private static final String[] PUNCT = {
            ">>>=", "...", "===", "!==", "**=", "<<=", ">>=", ">>>", "&&=", "||=", "??=",
            "=>", "==", "!=", "<=", ">=", "&&", "||", "??", "?.", "++", "--", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=",
            "<<", ">>", "**",
            "{", "}", "(", ")", "[", "]", ";", ",", "<", ">", "+", "-", "*", "/", "%", "&", "|", "^", "!", "~", "?", ":", "=", ".", "@", "#"
    };

    private final String s;
    private int p, line = 1;

    Lexer(String src) { this.s = src; }

    static boolean idStart(char c) { return Character.isLetter(c) || c == '_' || c == '$'; }
    static boolean idPart(char c) { return Character.isLetterOrDigit(c) || c == '_' || c == '$'; }

    List<Tok> lex() {
        List<Tok> out = new ArrayList<>();
        while (true) {
            boolean nl = skip();
            Tok t = new Tok();
            t.nl = nl;
            t.line = line;
            if (p >= s.length()) { t.type = T.EOF; out.add(t); return out; }
            char c = s.charAt(p);
            if (Character.isDigit(c) || (c == '.' && p + 1 < s.length() && Character.isDigit(s.charAt(p + 1)))) {
                t.type = T.NUM;
                t.num = number();
            } else if (c == '"' || c == '\'') {
                t.type = T.STR;
                t.text = string(c);
            } else if (c == '`') {
                t.type = T.TPL;
                template(t);
            } else if (idStart(c)) {
                int a = p;
                while (p < s.length() && idPart(s.charAt(p))) p++;
                t.type = T.ID;
                t.text = s.substring(a, p);
            } else {
                String m = null;
                for (String q : PUNCT) {
                    if (s.startsWith(q, p)) { m = q; break; }
                }
                if (m == null) throw new ScriptError("Неожиданный символ '" + c + "'", line);
                // "?." перед цифрой — это тернарный оператор, не опциональная цепочка
                if (m.equals("?.") && p + 2 < s.length() && Character.isDigit(s.charAt(p + 2))) m = "?";
                p += m.length();
                t.type = T.PUNCT;
                t.text = m;
            }
            out.add(t);
        }
    }

    /** Пропускает пробелы и комментарии; true, если был перевод строки. */
    private boolean skip() {
        boolean nl = false;
        while (p < s.length()) {
            char c = s.charAt(p);
            if (c == '\n') { nl = true; line++; p++; }
            else if (c == ' ' || c == '\t' || c == '\r' || c == ' ' || c == '﻿') p++;
            else if (c == '/' && p + 1 < s.length() && s.charAt(p + 1) == '/') {
                while (p < s.length() && s.charAt(p) != '\n') p++;
            } else if (c == '/' && p + 1 < s.length() && s.charAt(p + 1) == '*') {
                int e = s.indexOf("*/", p + 2);
                if (e < 0) throw new ScriptError("Не закрыт комментарий /*", line);
                for (int i = p; i < e; i++) if (s.charAt(i) == '\n') { nl = true; line++; }
                p = e + 2;
            } else break;
        }
        return nl;
    }

    private double number() {
        int a = p;
        if (s.charAt(p) == '0' && p + 1 < s.length() && (s.charAt(p + 1) == 'x' || s.charAt(p + 1) == 'X')) {
            p += 2;
            int b = p;
            while (p < s.length() && Character.digit(s.charAt(p), 16) >= 0) p++;
            return (double) Long.parseLong(s.substring(b, p), 16);
        }
        while (p < s.length() && (Character.isDigit(s.charAt(p)) || s.charAt(p) == '_')) p++;
        if (p < s.length() && s.charAt(p) == '.') {
            p++;
            while (p < s.length() && Character.isDigit(s.charAt(p))) p++;
        }
        if (p < s.length() && (s.charAt(p) == 'e' || s.charAt(p) == 'E')) {
            int save = p;
            p++;
            if (p < s.length() && (s.charAt(p) == '+' || s.charAt(p) == '-')) p++;
            if (p < s.length() && Character.isDigit(s.charAt(p))) {
                while (p < s.length() && Character.isDigit(s.charAt(p))) p++;
            } else p = save;
        }
        return Double.parseDouble(s.substring(a, p).replace("_", ""));
    }

    private int escape(StringBuilder sb) {
        // p указывает на символ после обратной косой
        char c = s.charAt(p++);
        switch (c) {
            case 'n': sb.append('\n'); break;
            case 't': sb.append('\t'); break;
            case 'r': sb.append('\r'); break;
            case 'b': sb.append('\b'); break;
            case 'f': sb.append('\f'); break;
            case '0': sb.append('\0'); break;
            case 'x': sb.append((char) Integer.parseInt(s.substring(p, p + 2), 16)); p += 2; break;
            case 'u':
                if (s.charAt(p) == '{') {
                    int e = s.indexOf('}', p);
                    sb.appendCodePoint(Integer.parseInt(s.substring(p + 1, e), 16));
                    p = e + 1;
                } else {
                    sb.append((char) Integer.parseInt(s.substring(p, p + 4), 16));
                    p += 4;
                }
                break;
            case '\n': line++; break;
            default: sb.append(c);
        }
        return 0;
    }

    private String string(char q) {
        p++;
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (p >= s.length() || s.charAt(p) == '\n') throw new ScriptError("Не закрыта строка", line);
            char c = s.charAt(p++);
            if (c == q) break;
            if (c == '\\') {
                try { escape(sb); } catch (RuntimeException e) { throw new ScriptError("Неверная escape-последовательность", line); }
            } else sb.append(c);
        }
        return sb.toString();
    }

    private void template(Tok t) {
        p++;
        t.quasis = new ArrayList<>();
        t.exprs = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (p >= s.length()) throw new ScriptError("Не закрыта шаблонная строка", line);
            char c = s.charAt(p++);
            if (c == '`') break;
            if (c == '\\') { escape(sb); continue; }
            if (c == '$' && p < s.length() && s.charAt(p) == '{') {
                p++;
                int depth = 1, a = p;
                while (p < s.length() && depth > 0) {
                    char d = s.charAt(p);
                    if (d == '{') depth++;
                    else if (d == '}') depth--;
                    else if (d == '\n') line++;
                    else if (d == '"' || d == '\'' || d == '`') {
                        // пропускаем вложенную строку целиком
                        char q = d;
                        p++;
                        while (p < s.length() && s.charAt(p) != q) { if (s.charAt(p) == '\\') p++; p++; }
                    }
                    p++;
                }
                if (depth != 0) throw new ScriptError("Не закрыто ${ в шаблоне", line);
                t.quasis.add(sb.toString());
                sb.setLength(0);
                t.exprs.add(s.substring(a, p - 1));
                continue;
            }
            if (c == '\n') line++;
            sb.append(c);
        }
        t.quasis.add(sb.toString());
    }
}
