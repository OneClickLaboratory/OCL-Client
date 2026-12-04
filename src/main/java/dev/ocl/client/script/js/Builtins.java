package dev.ocl.client.script.js;

import java.util.*;

/** Стандартная библиотека: Object, Array, String, Number, Math, JSON, Map, Set, Error, console и т.д. */
final class Builtins {
    private Builtins() {}

    static Object a(Object[] args, int i) { return i < args.length ? args[i] : JS.UNDEF; }
    static double num(Object[] args, int i) { return JS.toNum(a(args, i)); }

    static void install(Interp in) {
        errors(in); objectLib(in); functionLib(in); arrayLib(in); stringLib(in); numberLib(in); mathLib(in);
        jsonLib(in); collections(in); misc(in);
    }

    // ---------------- Error ----------------
    private static void errors(Interp in) {
        for (String n : new String[]{"Error", "TypeError", "RangeError", "ReferenceError", "SyntaxError"}) {
            JSFunction ctor = in.fn(n, (i, self, args) -> i.makeError(n, args.length > 0 ? JS.toStr(args[0]) : ""));
            ctor.put("prototype", in.errorProto);
            in.global(n, ctor);
        }
        in.errorProto.put("name", "Error");
        in.errorProto.put("message", "");
        in.def(in.errorProto, "toString", (i, s, args) -> JS.toStr(s));
    }

    // ---------------- Object ----------------
    private static void objectLib(Interp in) {
        JSObject O = in.obj();
        in.def(O, "keys", (i, s, a) -> {
            JSArray r = i.arr();
            if (a(a, 0) instanceof JSObject o) r.list.addAll(o.keys());
            return r;
        });
        in.def(O, "values", (i, s, a) -> {
            JSArray r = i.arr();
            if (a(a, 0) instanceof JSObject o) for (String k : o.keys()) r.list.add(o.get(k));
            return r;
        });
        in.def(O, "entries", (i, s, a) -> {
            JSArray r = i.arr();
            if (a(a, 0) instanceof JSObject o) for (String k : o.keys()) r.list.add(i.arr(List.of(k, o.get(k))));
            return r;
        });
        in.def(O, "assign", (i, s, a) -> {
            Object t = a(a, 0);
            for (int k = 1; k < a.length; k++)
                if (a[k] instanceof JSObject src && t instanceof JSObject to) for (String key : src.keys()) to.put(key, src.get(key));
            return t;
        });
        in.def(O, "fromEntries", (i, s, a) -> {
            JSObject r = i.obj();
            for (Object e : i.iterate(a(a, 0))) r.put(JS.key(i.get(e, 0.0)), i.get(e, 1.0));
            return r;
        });
        in.def(O, "freeze", (i, s, a) -> a(a, 0));
        in.def(O, "create", (i, s, a) -> new JSObject(a(a, 0) instanceof JSObject p ? p : null));
        in.global("Object", O);
        in.def(in.objectProto, "hasOwnProperty", (i, s, a) -> s instanceof JSObject o && o.hasOwn(JS.key(a(a, 0))));
        in.def(in.objectProto, "toString", (i, s, a) -> JS.toStr(s));
    }

    private static void functionLib(Interp in) {
        in.def(in.functionProto, "call", (i, s, a) -> i.call(s, a(a, 0), a.length > 1 ? Arrays.copyOfRange(a, 1, a.length) : new Object[0]));
        in.def(in.functionProto, "apply", (i, s, a) -> i.call(s, a(a, 0), a(a, 1) instanceof JSArray arr ? arr.list.toArray() : new Object[0]));
        in.def(in.functionProto, "bind", (i, s, a) -> {
            Object self = a(a, 0);
            Object[] pre = a.length > 1 ? Arrays.copyOfRange(a, 1, a.length) : new Object[0];
            return i.fn("bound", (i2, s2, a2) -> {
                Object[] all = new Object[pre.length + a2.length];
                System.arraycopy(pre, 0, all, 0, pre.length);
                System.arraycopy(a2, 0, all, pre.length, a2.length);
                return i2.call(s, self, all);
            });
        });
    }

    // ---------------- Array ----------------
    private static JSArray self(Object s) {
        if (s instanceof JSArray a) return a;
        throw new JSThrow("TypeError: метод массива вызван не у массива");
    }

    private static int relIndex(Object v, int len, int dflt) {
        if (v == JS.UNDEF) return dflt;
        double d = JS.toNum(v);
        if (Double.isNaN(d)) return 0;
        if (d < 0) return (int) Math.max(0, len + d);
        return (int) Math.min(len, d);
    }

    private static void arrayLib(Interp in) {
        JSObject P = in.arrayProto;
        JSFunction A = in.fn("Array", (i, s, a) -> {
            JSArray r = i.arr();
            if (a.length == 1 && a[0] instanceof Double d) { for (int k = 0; k < Math.min(d, 1_000_000); k++) r.list.add(JS.UNDEF); }
            else r.list.addAll(Arrays.asList(a));
            return r;
        });
        A.put("prototype", P);
        in.def(A, "isArray", (i, s, a) -> a(a, 0) instanceof JSArray);
        in.def(A, "of", (i, s, a) -> i.arr(Arrays.asList(a)));
        in.def(A, "from", (i, s, a) -> {
            Object src = a(a, 0);
            List<Object> items;
            if (src instanceof JSObject o && !(src instanceof JSArray) && !(src instanceof JSMap) && o.has("length")) {
                items = new ArrayList<>();
                int n = (int) JS.toNum(o.get("length"));
                for (int k = 0; k < Math.min(n, 1_000_000); k++) items.add(o.get(Integer.toString(k)));
            } else items = i.iterate(src);
            Object f = a(a, 1);
            JSArray r = i.arr();
            for (int k = 0; k < items.size(); k++) r.list.add(f instanceof JSFunction ? i.call(f, JS.UNDEF, items.get(k), (double) k) : items.get(k));
            return r;
        });
        in.global("Array", A);

        in.def(P, "push", (i, s, a) -> { JSArray r = self(s); r.list.addAll(Arrays.asList(a)); return (double) r.list.size(); });
        in.def(P, "pop", (i, s, a) -> { JSArray r = self(s); return r.list.isEmpty() ? JS.UNDEF : r.list.remove(r.list.size() - 1); });
        in.def(P, "shift", (i, s, a) -> { JSArray r = self(s); return r.list.isEmpty() ? JS.UNDEF : r.list.remove(0); });
        in.def(P, "unshift", (i, s, a) -> { JSArray r = self(s); r.list.addAll(0, Arrays.asList(a)); return (double) r.list.size(); });
        in.def(P, "slice", (i, s, a) -> {
            JSArray r = self(s);
            int from = relIndex(a(a, 0), r.list.size(), 0), to = relIndex(a(a, 1), r.list.size(), r.list.size());
            return i.arr(from < to ? r.list.subList(from, to) : List.of());
        });
        in.def(P, "splice", (i, s, a) -> {
            JSArray r = self(s);
            int n = r.list.size();
            int from = relIndex(a(a, 0), n, 0);
            int del = a.length < 2 ? n - from : (int) Math.max(0, Math.min(n - from, JS.toNum(a[1])));
            List<Object> sub = r.list.subList(from, from + del);
            JSArray removed = i.arr(sub);
            sub.clear();
            if (a.length > 2) r.list.addAll(from, Arrays.asList(a).subList(2, a.length));
            return removed;
        });
        in.def(P, "concat", (i, s, a) -> {
            JSArray r = i.arr(self(s).list);
            for (Object x : a) { if (x instanceof JSArray xa) r.list.addAll(xa.list); else r.list.add(x); }
            return r;
        });
        in.def(P, "join", (i, s, a) -> {
            String sep = a(a, 0) == JS.UNDEF ? "," : JS.toStr(a[0]);
            StringBuilder sb = new StringBuilder();
            List<Object> l = self(s).list;
            for (int k = 0; k < l.size(); k++) { if (k > 0) sb.append(sep); if (!JS.nullish(l.get(k))) sb.append(JS.toStr(l.get(k))); }
            return sb.toString();
        });
        in.def(P, "reverse", (i, s, a) -> { Collections.reverse(self(s).list); return s; });
        in.def(P, "indexOf", (i, s, a) -> {
            List<Object> l = self(s).list;
            for (int k = relIndex(a(a, 1), l.size(), 0); k < l.size(); k++) if (JS.strictEq(l.get(k), a(a, 0))) return (double) k;
            return -1.0;
        });
        in.def(P, "lastIndexOf", (i, s, a) -> {
            List<Object> l = self(s).list;
            for (int k = l.size() - 1; k >= 0; k--) if (JS.strictEq(l.get(k), a(a, 0))) return (double) k;
            return -1.0;
        });
        in.def(P, "includes", (i, s, a) -> {
            for (Object x : self(s).list) if (JS.strictEq(x, a(a, 0)) || (x instanceof Double d && d.isNaN() && a(a, 0) instanceof Double e && e.isNaN())) return true;
            return false;
        });
        in.def(P, "at", (i, s, a) -> { JSArray r = self(s); int k = (int) num(a, 0); return r.at(k < 0 ? r.list.size() + k : k); });
        in.def(P, "fill", (i, s, a) -> {
            JSArray r = self(s);
            int from = relIndex(a(a, 1), r.list.size(), 0), to = relIndex(a(a, 2), r.list.size(), r.list.size());
            for (int k = from; k < to; k++) r.list.set(k, a(a, 0));
            return r;
        });
        in.def(P, "flat", (i, s, a) -> {
            int depth = a(a, 0) == JS.UNDEF ? 1 : (int) num(a, 0);
            JSArray out = i.arr();
            flat(self(s), depth, out);
            return out;
        });
        in.def(P, "forEach", (i, s, a) -> { JSArray r = self(s); for (int k = 0; k < r.list.size(); k++) i.call(a(a, 0), JS.UNDEF, r.list.get(k), (double) k, r); return JS.UNDEF; });
        in.def(P, "map", (i, s, a) -> {
            JSArray r = self(s), out = i.arr();
            for (int k = 0; k < r.list.size(); k++) out.list.add(i.call(a(a, 0), JS.UNDEF, r.list.get(k), (double) k, r));
            return out;
        });
        in.def(P, "flatMap", (i, s, a) -> {
            JSArray r = self(s), out = i.arr();
            for (int k = 0; k < r.list.size(); k++) {
                Object v = i.call(a(a, 0), JS.UNDEF, r.list.get(k), (double) k, r);
                if (v instanceof JSArray va) out.list.addAll(va.list); else out.list.add(v);
            }
            return out;
        });
        in.def(P, "filter", (i, s, a) -> {
            JSArray r = self(s), out = i.arr();
            for (int k = 0; k < r.list.size(); k++) { Object x = r.list.get(k); if (JS.truthy(i.call(a(a, 0), JS.UNDEF, x, (double) k, r))) out.list.add(x); }
            return out;
        });
        in.def(P, "find", (i, s, a) -> {
            JSArray r = self(s);
            for (int k = 0; k < r.list.size(); k++) { Object x = r.list.get(k); if (JS.truthy(i.call(a(a, 0), JS.UNDEF, x, (double) k, r))) return x; }
            return JS.UNDEF;
        });
        in.def(P, "findIndex", (i, s, a) -> {
            JSArray r = self(s);
            for (int k = 0; k < r.list.size(); k++) if (JS.truthy(i.call(a(a, 0), JS.UNDEF, r.list.get(k), (double) k, r))) return (double) k;
            return -1.0;
        });
        in.def(P, "findLast", (i, s, a) -> {
            JSArray r = self(s);
            for (int k = r.list.size() - 1; k >= 0; k--) { Object x = r.list.get(k); if (JS.truthy(i.call(a(a, 0), JS.UNDEF, x, (double) k, r))) return x; }
            return JS.UNDEF;
        });
        in.def(P, "some", (i, s, a) -> {
            JSArray r = self(s);
            for (int k = 0; k < r.list.size(); k++) if (JS.truthy(i.call(a(a, 0), JS.UNDEF, r.list.get(k), (double) k, r))) return true;
            return false;
        });
        in.def(P, "every", (i, s, a) -> {
            JSArray r = self(s);
            for (int k = 0; k < r.list.size(); k++) if (!JS.truthy(i.call(a(a, 0), JS.UNDEF, r.list.get(k), (double) k, r))) return false;
            return true;
        });
        in.def(P, "reduce", (i, s, a) -> {
            JSArray r = self(s);
            int k = 0;
            Object acc;
            if (a.length > 1) acc = a[1];
            else { if (r.list.isEmpty()) throw i.error("TypeError", "reduce пустого массива без начального значения"); acc = r.list.get(0); k = 1; }
            for (; k < r.list.size(); k++) acc = i.call(a(a, 0), JS.UNDEF, acc, r.list.get(k), (double) k, r);
            return acc;
        });
        in.def(P, "sort", (i, s, a) -> {
            JSArray r = self(s);
            Object f = a(a, 0);
            Comparator<Object> cmp = f instanceof JSFunction
                    ? (x, y) -> { double d = JS.toNum(i.call(f, JS.UNDEF, x, y)); return d < 0 ? -1 : d > 0 ? 1 : 0; }
                    : (x, y) -> JS.toStr(x).compareTo(JS.toStr(y));
            try { r.list.sort(cmp); } catch (IllegalArgumentException ignored) {}
            return r;
        });
        in.def(P, "toString", (i, s, a) -> JS.toStr(s));
    }

    private static void flat(JSArray src, int depth, JSArray out) {
        for (Object x : src.list) { if (x instanceof JSArray xa && depth > 0) flat(xa, depth - 1, out); else out.list.add(x); }
    }

    // ---------------- String ----------------
    private static String str(Object s) { return JS.toStr(s); }

    private static void stringLib(Interp in) {
        JSObject P = in.stringProto;
        JSFunction S = in.fn("String", (i, s, a) -> a.length == 0 ? "" : JS.toStr(a[0]));
        S.put("prototype", P);
        in.global("String", S);
        in.def(P, "toUpperCase", (i, s, a) -> str(s).toUpperCase());
        in.def(P, "toLowerCase", (i, s, a) -> str(s).toLowerCase());
        in.def(P, "trim", (i, s, a) -> str(s).strip());
        in.def(P, "trimStart", (i, s, a) -> str(s).stripLeading());
        in.def(P, "trimEnd", (i, s, a) -> str(s).stripTrailing());
        in.def(P, "charAt", (i, s, a) -> { String x = str(s); int k = (int) num(a, 0); return k >= 0 && k < x.length() ? String.valueOf(x.charAt(k)) : ""; });
        in.def(P, "charCodeAt", (i, s, a) -> { String x = str(s); int k = (int) num(a, 0); return k >= 0 && k < x.length() ? (double) x.charAt(k) : Double.NaN; });
        in.def(P, "at", (i, s, a) -> { String x = str(s); int k = (int) num(a, 0); if (k < 0) k += x.length(); return k >= 0 && k < x.length() ? String.valueOf(x.charAt(k)) : JS.UNDEF; });
        in.def(P, "indexOf", (i, s, a) -> (double) str(s).indexOf(str(a(a, 0)), a.length > 1 ? (int) num(a, 1) : 0));
        in.def(P, "lastIndexOf", (i, s, a) -> (double) str(s).lastIndexOf(str(a(a, 0))));
        in.def(P, "includes", (i, s, a) -> str(s).contains(str(a(a, 0))));
        in.def(P, "startsWith", (i, s, a) -> str(s).startsWith(str(a(a, 0)), a.length > 1 ? (int) num(a, 1) : 0));
        in.def(P, "endsWith", (i, s, a) -> str(s).endsWith(str(a(a, 0))));
        in.def(P, "slice", (i, s, a) -> {
            String x = str(s);
            int from = relIndex(a(a, 0), x.length(), 0), to = relIndex(a(a, 1), x.length(), x.length());
            return from < to ? x.substring(from, to) : "";
        });
        in.def(P, "substring", (i, s, a) -> {
            String x = str(s);
            int from = (int) Math.max(0, Math.min(x.length(), Double.isNaN(num(a, 0)) ? 0 : num(a, 0)));
            int to = a(a, 1) == JS.UNDEF ? x.length() : (int) Math.max(0, Math.min(x.length(), Double.isNaN(num(a, 1)) ? 0 : num(a, 1)));
            return x.substring(Math.min(from, to), Math.max(from, to));
        });
        in.def(P, "substr", (i, s, a) -> {
            String x = str(s);
            int from = relIndex(a(a, 0), x.length(), 0);
            int len = a(a, 1) == JS.UNDEF ? x.length() - from : (int) Math.max(0, Math.min(x.length() - from, num(a, 1)));
            return x.substring(from, from + len);
        });
        in.def(P, "split", (i, s, a) -> {
            String x = str(s);
            JSArray r = i.arr();
            if (a(a, 0) == JS.UNDEF) { r.list.add(x); return r; }
            String sep = str(a[0]);
            if (sep.isEmpty()) { for (char c : x.toCharArray()) r.list.add(String.valueOf(c)); return r; }
            int from = 0, idx;
            while ((idx = x.indexOf(sep, from)) >= 0) { r.list.add(x.substring(from, idx)); from = idx + sep.length(); }
            r.list.add(x.substring(from));
            return r;
        });
        in.def(P, "replace", (i, s, a) -> replace(i, str(s), a, false));
        in.def(P, "replaceAll", (i, s, a) -> replace(i, str(s), a, true));
        in.def(P, "repeat", (i, s, a) -> {
            int n = (int) num(a, 0);
            if (n < 0 || (long) n * str(s).length() > 1_000_000) throw i.error("RangeError", "Некорректное repeat");
            return str(s).repeat(n);
        });
        in.def(P, "padStart", (i, s, a) -> pad(str(s), (int) num(a, 0), a(a, 1) == JS.UNDEF ? " " : str(a[1]), true));
        in.def(P, "padEnd", (i, s, a) -> pad(str(s), (int) num(a, 0), a(a, 1) == JS.UNDEF ? " " : str(a[1]), false));
        in.def(P, "localeCompare", (i, s, a) -> (double) Integer.signum(str(s).compareToIgnoreCase(str(a(a, 0)))));
        in.def(P, "toString", (i, s, a) -> str(s));
        in.def(S, "fromCharCode", (i, s, a) -> { StringBuilder sb = new StringBuilder(); for (Object o : a) sb.append((char) JS.toInt32(o)); return sb.toString(); });
    }

    private static String replace(Interp i, String x, Object[] a, boolean all) {
        String find = str(a(a, 0));
        Object rep = a(a, 1);
        StringBuilder sb = new StringBuilder();
        int from = 0;
        while (true) {
            int idx = x.indexOf(find, from);
            if (idx < 0 || (find.isEmpty() && idx >= x.length() && all)) break;
            sb.append(x, from, idx);
            sb.append(rep instanceof JSFunction ? str(i.call(rep, JS.UNDEF, find, (double) idx, x)) : str(rep));
            from = idx + find.length();
            if (find.isEmpty()) { if (idx < x.length()) sb.append(x.charAt(idx)); from = idx + 1; }
            if (!all) break;
        }
        if (from <= x.length()) sb.append(x.substring(Math.min(from, x.length())));
        return sb.toString();
    }

    private static String pad(String x, int len, String fill, boolean start) {
        if (len > 100_000) len = 100_000;
        if (x.length() >= len || fill.isEmpty()) return x;
        StringBuilder p = new StringBuilder();
        while (p.length() < len - x.length()) p.append(fill);
        p.setLength(len - x.length());
        return start ? p + x : x + p;
    }

    // ---------------- Number ----------------
    private static void numberLib(Interp in) {
        JSFunction N = in.fn("Number", (i, s, a) -> a.length == 0 ? 0.0 : JS.toNum(a[0]));
        N.put("prototype", in.numberProto);
        N.put("MAX_SAFE_INTEGER", 9007199254740991.0);
        N.put("MIN_SAFE_INTEGER", -9007199254740991.0);
        N.put("EPSILON", Math.ulp(1.0));
        N.put("POSITIVE_INFINITY", Double.POSITIVE_INFINITY);
        N.put("NEGATIVE_INFINITY", Double.NEGATIVE_INFINITY);
        N.put("NaN", Double.NaN);
        in.def(N, "isInteger", (i, s, a) -> a(a, 0) instanceof Double d && !d.isInfinite() && d == Math.floor(d));
        in.def(N, "isFinite", (i, s, a) -> a(a, 0) instanceof Double d && !d.isInfinite() && !d.isNaN());
        in.def(N, "isNaN", (i, s, a) -> a(a, 0) instanceof Double d && d.isNaN());
        in.def(N, "parseFloat", (i, s, a) -> parseFloat(str(a(a, 0))));
        in.def(N, "parseInt", (i, s, a) -> parseInt(str(a(a, 0)), a(a, 1)));
        in.global("Number", N);
        in.global("Boolean", in.fn("Boolean", (i, s, a) -> JS.truthy(a(a, 0))));
        in.global("parseFloat", N.get("parseFloat"));
        in.global("parseInt", N.get("parseInt"));
        in.global("isNaN", in.fn("isNaN", (i, s, a) -> Double.isNaN(num(a, 0))));
        in.global("isFinite", in.fn("isFinite", (i, s, a) -> { double d = num(a, 0); return !Double.isNaN(d) && !Double.isInfinite(d); }));
        in.global("NaN", Double.NaN);
        in.global("Infinity", Double.POSITIVE_INFINITY);
        in.global("undefined", JS.UNDEF);

        in.def(in.numberProto, "toFixed", (i, s, a) -> {
            double d = JS.toNum(s);
            int n = Math.max(0, Math.min(100, (int) num(a, 0)));
            if (Double.isNaN(d) || Double.isInfinite(d)) return JS.numToStr(d);
            return new java.math.BigDecimal(d).setScale(n, java.math.RoundingMode.HALF_UP).toPlainString();
        });
        in.def(in.numberProto, "toString", (i, s, a) -> {
            double d = JS.toNum(s);
            int radix = a(a, 0) == JS.UNDEF ? 10 : (int) num(a, 0);
            if (radix == 10 || d != Math.floor(d) || Math.abs(d) > 1e15) return JS.numToStr(d);
            return Long.toString((long) d, Math.max(2, Math.min(36, radix)));
        });
        in.def(in.numberProto, "toPrecision", (i, s, a) -> {
            double d = JS.toNum(s);
            return new java.math.BigDecimal(d).round(new java.math.MathContext(Math.max(1, Math.min(100, (int) num(a, 0))))).toPlainString();
        });
        in.def(in.boolProto, "toString", (i, s, a) -> JS.toStr(s));
    }

    private static Object parseFloat(String s) {
        s = s.strip();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^[+-]?(Infinity|(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?)").matcher(s);
        if (!m.find()) return Double.NaN;
        return JS.toNum(m.group());
    }

    private static Object parseInt(String s, Object radixV) {
        s = s.strip();
        int radix = radixV == JS.UNDEF ? 10 : (int) JS.toNum(radixV);
        boolean neg = false;
        if (s.startsWith("-")) { neg = true; s = s.substring(1); } else if (s.startsWith("+")) s = s.substring(1);
        if ((radix == 16 || radixV == JS.UNDEF) && (s.startsWith("0x") || s.startsWith("0X"))) { s = s.substring(2); radix = 16; }
        if (radix < 2 || radix > 36) return Double.NaN;
        int end = 0;
        while (end < s.length() && Character.digit(s.charAt(end), radix) >= 0) end++;
        if (end == 0) return Double.NaN;
        double r = 0;
        for (int k = 0; k < end; k++) r = r * radix + Character.digit(s.charAt(k), radix);
        return neg ? -r : r;
    }

    // ---------------- Math ----------------
    private static void mathLib(Interp in) {
        JSObject M = in.obj();
        M.put("PI", Math.PI); M.put("E", Math.E); M.put("SQRT2", Math.sqrt(2)); M.put("LN2", Math.log(2)); M.put("LN10", Math.log(10));
        m1(in, M, "floor", Math::floor); m1(in, M, "ceil", Math::ceil); m1(in, M, "abs", Math::abs);
        m1(in, M, "sqrt", Math::sqrt); m1(in, M, "cbrt", Math::cbrt); m1(in, M, "sin", Math::sin); m1(in, M, "cos", Math::cos); m1(in, M, "tan", Math::tan);
        m1(in, M, "asin", Math::asin); m1(in, M, "acos", Math::acos); m1(in, M, "atan", Math::atan);
        m1(in, M, "exp", Math::exp); m1(in, M, "log", Math::log); m1(in, M, "log2", d -> Math.log(d) / Math.log(2)); m1(in, M, "log10", Math::log10);
        m1(in, M, "sign", Math::signum);
        m1(in, M, "trunc", d -> d < 0 ? Math.ceil(d) : Math.floor(d));
        m1(in, M, "round", d -> Double.isNaN(d) || Double.isInfinite(d) ? d : Math.floor(d + 0.5));
        in.def(M, "atan2", (i, s, a) -> Math.atan2(num(a, 0), num(a, 1)));
        in.def(M, "pow", (i, s, a) -> Math.pow(num(a, 0), num(a, 1)));
        in.def(M, "hypot", (i, s, a) -> { double r = 0; for (Object o : a) r += JS.toNum(o) * JS.toNum(o); return Math.sqrt(r); });
        in.def(M, "random", (i, s, a) -> Math.random());
        in.def(M, "min", (i, s, a) -> { double r = Double.POSITIVE_INFINITY; for (Object o : a) { double d = JS.toNum(o); if (Double.isNaN(d)) return d; r = Math.min(r, d); } return r; });
        in.def(M, "max", (i, s, a) -> { double r = Double.NEGATIVE_INFINITY; for (Object o : a) { double d = JS.toNum(o); if (Double.isNaN(d)) return d; r = Math.max(r, d); } return r; });
        in.global("Math", M);
    }

    private static void m1(Interp in, JSObject M, String name, java.util.function.DoubleUnaryOperator f) {
        in.def(M, name, (i, s, a) -> f.applyAsDouble(num(a, 0)));
    }

    // ---------------- JSON ----------------
    private static void jsonLib(Interp in) {
        JSObject J = in.obj();
        in.def(J, "stringify", (i, s, a) -> {
            int indent = a(a, 2) instanceof Double d ? (int) Math.min(10, d.doubleValue()) : 0;
            StringBuilder sb = new StringBuilder();
            return stringify(a(a, 0), sb, indent, 0, 0) ? sb.toString() : JS.UNDEF;
        });
        in.def(J, "parse", (i, s, a) -> {
            String src = str(a(a, 0));
            int[] pos = {0};
            Object v;
            try {
                v = parseJson(i, src, pos);
                skipWs(src, pos);
                if (pos[0] != src.length()) throw new IllegalStateException();
            } catch (RuntimeException e) {
                if (e instanceof JSThrow) throw e;
                throw i.error("SyntaxError", "Некорректный JSON");
            }
            return v;
        });
        in.global("JSON", J);
    }

    static boolean stringify(Object v, StringBuilder sb, int indent, int level, int depth) {
        if (depth > 60) throw new JSThrow("RangeError: JSON слишком глубокий (цикл?)");
        if (v == JS.UNDEF || v instanceof JSFunction) return false;
        if (v == null) { sb.append("null"); return true; }
        if (v instanceof Boolean b) { sb.append(b); return true; }
        if (v instanceof Double d) { sb.append(d.isNaN() || d.isInfinite() ? "null" : JS.numToStr(d)); return true; }
        if (v instanceof String s) { quote(s, sb); return true; }
        String nl = indent > 0 ? "\n" + " ".repeat(indent * (level + 1)) : "";
        String nlEnd = indent > 0 ? "\n" + " ".repeat(indent * level) : "";
        if (v instanceof JSArray arr) {
            if (arr.list.isEmpty()) { sb.append("[]"); return true; }
            sb.append('[');
            for (int k = 0; k < arr.list.size(); k++) {
                if (k > 0) sb.append(',');
                sb.append(nl);
                if (!stringify(arr.list.get(k), sb, indent, level + 1, depth + 1)) sb.append("null");
            }
            sb.append(nlEnd).append(']');
            return true;
        }
        if (v instanceof HostObject h) { quote(h.hostString(), sb); return true; }
        if (v instanceof JSMap m) {
            sb.append("{}");
            return true;
        }
        if (v instanceof JSObject o) {
            sb.append('{');
            boolean first = true;
            for (String k : o.keys()) {
                int mark = sb.length();
                if (!first) sb.append(',');
                sb.append(nl);
                quote(k, sb);
                sb.append(indent > 0 ? ": " : ":");
                if (!stringify(o.get(k), sb, indent, level + 1, depth + 1)) sb.setLength(mark);
                else first = false;
            }
            if (!first) sb.append(nlEnd);
            sb.append('}');
            return true;
        }
        sb.append("null");
        return true;
    }

    private static void quote(String s, StringBuilder sb) {
        sb.append('"');
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
            }
        }
        sb.append('"');
    }

    private static void skipWs(String s, int[] p) { while (p[0] < s.length() && Character.isWhitespace(s.charAt(p[0]))) p[0]++; }

    static Object parseJson(Interp in, String s, int[] p) {
        skipWs(s, p);
        char c = s.charAt(p[0]);
        if (c == '{') {
            p[0]++;
            JSObject o = in.obj();
            skipWs(s, p);
            if (s.charAt(p[0]) == '}') { p[0]++; return o; }
            while (true) {
                skipWs(s, p);
                String k = (String) parseJson(in, s, p);
                skipWs(s, p);
                if (s.charAt(p[0]++) != ':') throw new IllegalStateException();
                o.put(k, parseJson(in, s, p));
                skipWs(s, p);
                char d = s.charAt(p[0]++);
                if (d == '}') return o;
                if (d != ',') throw new IllegalStateException();
            }
        }
        if (c == '[') {
            p[0]++;
            JSArray a = in.arr();
            skipWs(s, p);
            if (s.charAt(p[0]) == ']') { p[0]++; return a; }
            while (true) {
                a.list.add(parseJson(in, s, p));
                skipWs(s, p);
                char d = s.charAt(p[0]++);
                if (d == ']') return a;
                if (d != ',') throw new IllegalStateException();
            }
        }
        if (c == '"') {
            p[0]++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                char d = s.charAt(p[0]++);
                if (d == '"') return sb.toString();
                if (d == '\\') {
                    char e = s.charAt(p[0]++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 't': sb.append('\t'); break;
                        case 'r': sb.append('\r'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u': sb.append((char) Integer.parseInt(s.substring(p[0], p[0] + 4), 16)); p[0] += 4; break;
                        default: sb.append(e);
                    }
                } else sb.append(d);
            }
        }
        if (s.startsWith("true", p[0])) { p[0] += 4; return Boolean.TRUE; }
        if (s.startsWith("false", p[0])) { p[0] += 5; return Boolean.FALSE; }
        if (s.startsWith("null", p[0])) { p[0] += 4; return null; }
        int st = p[0];
        while (p[0] < s.length() && "+-0123456789.eE".indexOf(s.charAt(p[0])) >= 0) p[0]++;
        if (st == p[0]) throw new IllegalStateException();
        return Double.parseDouble(s.substring(st, p[0]));
    }

    // ---------------- Map / Set ----------------
    private static JSMap mself(Object s) {
        if (s instanceof JSMap m) return m;
        throw new JSThrow("TypeError: метод Map/Set вызван у другого объекта");
    }

    private static void collections(Interp in) {
        for (boolean isSet : new boolean[]{false, true}) {
            JSObject P = isSet ? in.setProto : in.mapProto;
            JSFunction C = in.fn(isSet ? "Set" : "Map", (i, s, a) -> {
                JSMap m = new JSMap(P, isSet);
                if (!JS.nullish(a(a, 0))) for (Object e : i.iterate(a[0])) {
                    if (isSet) m.data.put(JSMap.norm(e), new Object[]{e});
                    else m.data.put(JSMap.norm(i.get(e, 0.0)), new Object[]{i.get(e, 0.0), i.get(e, 1.0)});
                }
                return m;
            });
            C.put("prototype", P);
            in.global(isSet ? "Set" : "Map", C);
            in.def(P, "has", (i, s, a) -> mself(s).data.containsKey(JSMap.norm(a(a, 0))));
            in.def(P, "delete", (i, s, a) -> mself(s).data.remove(JSMap.norm(a(a, 0))) != null);
            in.def(P, "clear", (i, s, a) -> { mself(s).data.clear(); return JS.UNDEF; });
            if (isSet) {
                in.def(P, "add", (i, s, a) -> { mself(s).data.put(JSMap.norm(a(a, 0)), new Object[]{a(a, 0)}); return s; });
                in.def(P, "values", (i, s, a) -> i.arr(i.iterate(s)));
                in.def(P, "keys", (i, s, a) -> i.arr(i.iterate(s)));
            } else {
                in.def(P, "set", (i, s, a) -> { mself(s).data.put(JSMap.norm(a(a, 0)), new Object[]{a(a, 0), a(a, 1)}); return s; });
                in.def(P, "get", (i, s, a) -> { Object[] kv = mself(s).data.get(JSMap.norm(a(a, 0))); return kv == null ? JS.UNDEF : kv[1]; });
                in.def(P, "keys", (i, s, a) -> { JSArray r = i.arr(); for (Object[] kv : mself(s).data.values()) r.list.add(kv[0]); return r; });
                in.def(P, "values", (i, s, a) -> { JSArray r = i.arr(); for (Object[] kv : mself(s).data.values()) r.list.add(kv[1]); return r; });
            }
            in.def(P, "entries", (i, s, a) -> i.arr(i.iterate(s)));
            in.def(P, "forEach", (i, s, a) -> {
                for (Object[] kv : new ArrayList<>(mself(s).data.values()))
                    i.call(a(a, 0), JS.UNDEF, isSet ? kv[0] : kv[1], kv[0], s);
                return JS.UNDEF;
            });
        }
    }

    // ---------------- прочее ----------------
    private static void misc(Interp in) {
        JSObject D = in.obj();
        in.def(D, "now", (i, s, a) -> (double) System.currentTimeMillis());
        in.global("Date", D);
    }
}
