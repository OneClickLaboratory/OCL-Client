package dev.ocl.client.script.interop;

import dev.ocl.client.script.js.*;

import java.lang.reflect.*;
import java.util.*;

/**
 * Мост между скриптом и Java: Java.type("класс") даёт доступ к полям, методам и конструкторам, функции скрипта
 * превращаются в Runnable, Consumer и любые другие интерфейсы. Чистая Java, не зависит от Minecraft.
 */
public final class JavaBridge {
    /** Всё, что мосту нужно от окружающего приложения. */
    public interface Host {
        void log(String msg);
        /** Колбэк из Java пришёл вне вызова скрипта: выдать бюджет заново. */
        void freshBudget(Interp in);
        /** Сообщение, если скрипту мост запрещён; null — можно. */
        String denied();
    }

    private final Interp in;
    private final JavaPolicy policy;
    private final NameMap names;
    private final Host host;
    private final Thread owner = Thread.currentThread();
    private final Map<String, JavaClass> classes = new HashMap<>();
    private final Map<Class<?>, Map<String, List<Method>>> methodCache = new HashMap<>();
    private final Map<Class<?>, Map<String, List<Field>>> fieldCache = new HashMap<>();
    private JSObject api;

    private JavaBridge(Interp in, JavaPolicy policy, Host host) {
        this.in = in;
        this.policy = policy;
        this.names = policy.names();
        this.host = host;
    }

    // ---------------- установка ----------------
    public static JavaBridge install(Interp in, JavaPolicy policy, Host host) {
        JavaBridge b = new JavaBridge(in, policy, host);
        JSObject j = in.obj();
        in.def(j, "type", (i, s, a) -> b.type(JS.toStr(arg(a, 0))));
        in.def(j, "isInstance", (i, s, a) -> { b.check(); return arg(a, 0) instanceof JavaObj o && b.type(JS.toStr(arg(a, 1))).cls.isInstance(o.target); });
        in.def(j, "list", (i, s, a) -> {
            b.check();
            Object v = arg(a, 0);
            if (v instanceof JSArray) return v;
            if (v instanceof HostObject h) { List<Object> l = h.hostIterate(i); if (l != null) return i.arr(l); }
            throw i.error("TypeError", "Java.list: нужен массив, список или набор Java");
        });
        in.def(j, "array", (i, s, a) -> b.newArray(JS.toStr(arg(a, 0)), arg(a, 1)));
        in.def(j, "proxy", (i, s, a) -> b.toJs(b.proxy(b.type(JS.toStr(arg(a, 0))).cls, arg(a, 1))));
        in.def(j, "str", (i, s, a) -> JS.toStr(arg(a, 0)));
        for (String kind : new String[]{"int", "long", "float", "double", "short", "byte", "char"}) {
            in.def(j, kind, (i, s, a) -> {
                b.check();
                Object v = arg(a, 0);
                double d = JS.toNum(v);
                Object x;
                switch (kind) {
                    case "int": x = (int) d; break;
                    case "long": x = (long) d; break;
                    case "float": x = (float) d; break;
                    case "short": x = (short) d; break;
                    case "byte": x = (byte) d; break;
                    case "char": x = JS.toStr(v).isEmpty() ? '\0' : JS.toStr(v).charAt(0); break;
                    default: x = d;
                }
                return new JavaObj(b, x);
            });
        }
        in.global("Java", j);
        b.api = j;
        return b;
    }

    /** Глобальный объект Java: сюда приложение добавляет свои функции (Java.mc() и т.п.). */
    public JSObject api() { return api; }

    /** Бросает ошибку скрипта, если мост сейчас недоступен (нет разрешения или таблицы имён). */
    public void ensure() { check(); }

    /** Значение Java → значение скрипта (для событий и вспомогательных функций). */
    public Object wrap(Object o) { return toJs(o); }

    private static Object arg(Object[] a, int i) { return i < a.length ? a[i] : JS.UNDEF; }

    void check() {
        String d = host.denied();
        if (d != null) throw in.error("Error", d);
        if (!names.usable()) throw in.error("Error", "Мост Java выключен: игра запущена с внутренними именами, а таблицы имён нет. Положи yarn.tiny в assets/oclclient/mappings/");
    }

    private String shown(Class<?> c) {
        String n = names.namedClass(c.getName());
        return n == null ? c.getName() : n;
    }

    // ---------------- классы ----------------
    JavaClass type(String named) {
        check();
        named = named.strip();
        JavaClass jc = classes.get(named);
        if (jc != null) return jc;
        String rt = names.runtimeClass(named);
        Class<?> c;
        try {
            c = Class.forName(rt == null ? named : rt, false, JavaBridge.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            throw in.error("TypeError", "Класс не найден: " + named);
        }
        if (!policy.allowedClass(c)) throw in.error("Error", "Класс недоступен скрипту: " + named);
        jc = new JavaClass(in, this, c, named);
        classes.put(named, jc);
        return jc;
    }

    // ---------------- перевод значений ----------------
    Object toJs(Object r) {
        if (r == null) return null;
        if (r instanceof JSObject || r instanceof String || r instanceof Boolean || r instanceof Double) return r;
        if (r instanceof Number n) return n.doubleValue();
        if (r instanceof Character c) return String.valueOf(c);
        if (!policy.allowedClass(r.getClass())) throw in.error("TypeError", "Значение типа «" + shown(r.getClass()) + "» недоступно скрипту");
        return new JavaObj(this, r);
    }

    private static Class<?> box(Class<?> t) {
        if (!t.isPrimitive()) return t;
        if (t == int.class) return Integer.class;
        if (t == double.class) return Double.class;
        if (t == boolean.class) return Boolean.class;
        if (t == long.class) return Long.class;
        if (t == float.class) return Float.class;
        if (t == short.class) return Short.class;
        if (t == byte.class) return Byte.class;
        if (t == char.class) return Character.class;
        return Void.class;
    }

    private static boolean isInt(double d) { return d == Math.rint(d) && !Double.isInfinite(d); }

    /** Насколько значение скрипта подходит к параметру: -1 — не подходит, больше — лучше. */
    int argScore(Object a, Class<?> t) {
        Class<?> bt = box(t);
        if (a == null || a == JS.UNDEF) return t.isPrimitive() ? -1 : 1;
        if (a instanceof JavaObj jo) return bt.isInstance(jo.target) ? (bt == jo.target.getClass() ? 6 : 4) : -1;
        if (a instanceof JavaClass) return -1;
        if (a instanceof Boolean) return bt == Boolean.class ? 6 : bt == Object.class ? 1 : -1;
        if (a instanceof Double d) {
            boolean whole = isInt(d);
            if (bt == Integer.class) return whole && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE ? 5 : -1;
            if (bt == Long.class) return whole ? 4 : -1;
            if (bt == Short.class) return whole && d >= Short.MIN_VALUE && d <= Short.MAX_VALUE ? 3 : -1;
            if (bt == Byte.class) return whole && d >= Byte.MIN_VALUE && d <= Byte.MAX_VALUE ? 3 : -1;
            if (bt == Double.class) return whole ? 3 : 6;
            if (bt == Float.class) return whole ? 2 : 5;
            if (bt == Number.class || bt == Object.class || bt == Comparable.class) return 1;
            return -1;
        }
        if (a instanceof String s) {
            if (bt == String.class) return 6;
            if (bt == CharSequence.class) return 3;
            if (bt == Character.class) return s.length() == 1 ? 2 : -1;
            return bt == Object.class || bt == Comparable.class ? 1 : -1;
        }
        if (a instanceof JSFunction) return bt.isInterface() && policy.allowedClass(bt) ? 3 : bt == Object.class ? 0 : -1;
        if (a instanceof JSArray) {
            if (bt.isArray()) return 4;
            if (bt == Object.class) return 1;
            return bt.isAssignableFrom(ArrayList.class) ? 3 : -1;
        }
        if (a instanceof JSObject) {
            if (bt == Object.class) return 1;
            if (bt.isAssignableFrom(LinkedHashMap.class)) return 3;
            return bt.isInterface() && policy.allowedClass(bt) ? 2 : -1;
        }
        return -1;
    }

    Object toJava(Object a, Class<?> t) {
        Class<?> bt = box(t);
        if (a == null || a == JS.UNDEF) {
            if (t.isPrimitive()) throw in.error("TypeError", "Вместо числа или да/нет передано пустое значение");
            return null;
        }
        if (a instanceof JavaObj jo) return jo.target;
        if (bt == Boolean.class) return JS.truthy(a);
        if (bt == String.class || bt == CharSequence.class) return JS.toStr(a);
        if (a instanceof Boolean b) return b;
        if (a instanceof Double d) {
            if (bt == Integer.class) return (int) (double) d;
            if (bt == Long.class) return (long) (double) d;
            if (bt == Short.class) return (short) (double) d;
            if (bt == Byte.class) return (byte) (double) d;
            if (bt == Float.class) return (float) (double) d;
            if (bt == Double.class) return d;
            return isInt(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE ? (Object) (int) (double) d : d;
        }
        if (a instanceof String s) {
            if (bt == Character.class) return s.isEmpty() ? '\0' : s.charAt(0);
            return s;
        }
        if (a instanceof JSFunction f) return proxy(bt, f);
        if (a instanceof JSArray arr) {
            if (bt.isArray()) return buildArray(bt.getComponentType(), arr.list);
            return toList(arr.list);
        }
        if (a instanceof JSObject o) {
            if (bt.isInterface() && !bt.isAssignableFrom(LinkedHashMap.class)) return proxy(bt, o);
            Map<String, Object> m = new LinkedHashMap<>();
            for (String k : o.keys()) m.put(k, toJava(o.get(k), Object.class));
            return m;
        }
        throw in.error("TypeError", "Не удалось передать значение в Java");
    }

    private List<Object> toList(List<Object> src) {
        List<Object> r = new ArrayList<>(src.size());
        for (Object o : src) r.add(toJava(o, Object.class));
        return r;
    }

    private Object buildArray(Class<?> comp, List<Object> src) {
        Object arr = Array.newInstance(comp, src.size());
        for (int k = 0; k < src.size(); k++) Array.set(arr, k, toJava(src.get(k), comp));
        return arr;
    }

    private Object newArray(String typeName, Object js) {
        check();
        Class<?> comp;
        switch (typeName) {
            case "int": comp = int.class; break;
            case "long": comp = long.class; break;
            case "float": comp = float.class; break;
            case "double": comp = double.class; break;
            case "boolean": comp = boolean.class; break;
            case "short": comp = short.class; break;
            case "byte": comp = byte.class; break;
            case "char": comp = char.class; break;
            default: comp = type(typeName).cls;
        }
        List<Object> src = js instanceof JSArray a ? a.list : js instanceof Double d ? Collections.nCopies((int) Math.max(0, Math.min(1_000_000, d)), null) : List.of();
        if (js instanceof Double && comp.isPrimitive()) return Array.newInstance(comp, src.size());
        return toJs(buildArray(comp, src));
    }

    private static Object defaultValue(Class<?> t) {
        if (t == boolean.class) return false;
        if (t == char.class) return '\0';
        if (t == byte.class) return (byte) 0;
        if (t == short.class) return (short) 0;
        if (t == int.class) return 0;
        if (t == long.class) return 0L;
        if (t == float.class) return 0f;
        if (t == double.class) return 0d;
        return null;
    }

    // ---------------- поиск членов ----------------
    private static List<Class<?>> hierarchy(Class<?> c) {
        List<Class<?>> r = new ArrayList<>();
        Set<Class<?>> seen = new HashSet<>();
        for (Class<?> k = c; k != null; k = k.getSuperclass()) if (seen.add(k)) r.add(k);
        for (int i = 0; i < r.size(); i++) for (Class<?> itf : r.get(i).getInterfaces()) if (seen.add(itf)) r.add(itf);
        if (c.isInterface() && seen.add(Object.class)) r.add(Object.class);
        return r;
    }

    private boolean visible(Class<?> declaring, int mods) {
        if (!policy.allowedClass(declaring)) return false;
        if (Modifier.isPublic(mods) && Modifier.isPublic(declaring.getModifiers())) return true;
        return policy.mayReachPrivate(declaring);
    }

    private static void open(AccessibleObject o) { try { o.setAccessible(true); } catch (RuntimeException ignored) {} }

    List<Method> methods(Class<?> c, String name) {
        Map<String, List<Method>> per = methodCache.computeIfAbsent(c, k -> new HashMap<>());
        List<Method> r = per.get(name);
        if (r != null) return r;
        r = new ArrayList<>();
        if (!policy.deniedMethodName(name)) {
            Set<String> seen = new HashSet<>();
            for (Class<?> k : hierarchy(c)) {
                String nk = names.namedClass(k.getName());
                if (nk == null) continue;
                Set<String> rn = new LinkedHashSet<>(names.methodNames(nk, name));
                rn.add(name);
                for (Method m : k.getDeclaredMethods()) {
                    if (m.isSynthetic() || m.isBridge() || !rn.contains(m.getName()) || !visible(k, m.getModifiers())) continue;
                    if (!seen.add(m.getName() + Arrays.toString(m.getParameterTypes()))) continue;
                    if (!Modifier.isPublic(m.getModifiers()) || !Modifier.isPublic(k.getModifiers())) open(m);
                    r.add(m);
                }
            }
        }
        per.put(name, r);
        return r;
    }

    List<Field> fields(Class<?> c, String name) {
        Map<String, List<Field>> per = fieldCache.computeIfAbsent(c, k -> new HashMap<>());
        List<Field> r = per.get(name);
        if (r != null) return r;
        r = new ArrayList<>();
        for (Class<?> k : hierarchy(c)) {
            String nk = names.namedClass(k.getName());
            if (nk == null) continue;
            Set<String> rn = new LinkedHashSet<>(names.fieldNames(nk, name));
            rn.add(name);
            for (Field f : k.getDeclaredFields()) {
                if (f.isSynthetic() || !rn.contains(f.getName()) || !visible(k, f.getModifiers())) continue;
                if (!Modifier.isPublic(f.getModifiers()) || !Modifier.isPublic(k.getModifiers())) open(f);
                r.add(f);
            }
        }
        per.put(name, r);
        return r;
    }

    private static Field firstField(List<Field> l, boolean publicOnly) {
        for (Field f : l) if (!publicOnly || Modifier.isPublic(f.getModifiers())) return f;
        return null;
    }

    // ---------------- чтение и запись ----------------
    private static int index(String k) {
        int n = k.length();
        if (n == 0 || n > 9) return -1;
        for (int i = 0; i < n; i++) if (k.charAt(i) < '0' || k.charAt(i) > '9') return -1;
        return Integer.parseInt(k);
    }

    Object getMember(JavaObj self, String k) {
        check();
        Object t = self.target;
        Class<?> c = t.getClass();
        switch (k) {
            case "$type": return shown(c);
            case "$get": return in.fn("$get", (i, s, a) -> readField(t, firstField(fields(c, JS.toStr(arg(a, 0))), false), JS.toStr(arg(a, 0))));
            case "$set": return in.fn("$set", (i, s, a) -> { writeField(t, JS.toStr(arg(a, 0)), arg(a, 1)); return JS.UNDEF; });
            case "$list": return in.fn("$list", (i, s, a) -> { List<Object> l = iterate(t); return l == null ? JS.UNDEF : in.arr(l); });
            default:
        }
        int idx = index(k);
        if (idx >= 0) {
            if (c.isArray()) return idx < Array.getLength(t) ? toJs(Array.get(t, idx)) : JS.UNDEF;
            if (t instanceof List<?> l) return idx < l.size() ? toJs(l.get(idx)) : JS.UNDEF;
        }
        if (k.equals("length")) {
            if (c.isArray()) return (double) Array.getLength(t);
            if (t instanceof Collection<?> col) return (double) col.size();
        }
        List<Field> fl = fields(c, k);
        Field f = firstField(fl, true);
        if (f != null) return readField(t, f, k);
        List<Method> ms = methods(c, k);
        if (!ms.isEmpty()) return in.fn(k, (i, s, a) -> invoke(t, ms, a, k));
        f = firstField(fl, false);
        if (f != null) return readField(t, f, k);
        return JS.UNDEF;
    }

    private Object readField(Object t, Field f, String name) {
        if (f == null) throw in.error("TypeError", "Нет поля «" + name + "»");
        try {
            return toJs(f.get(Modifier.isStatic(f.getModifiers()) ? null : t));
        } catch (IllegalAccessException | RuntimeException e) {
            if (e instanceof JSThrow j) throw j;
            throw in.error("TypeError", "Поле «" + name + "» недоступно: " + e.getClass().getSimpleName());
        }
    }

    private void writeField(Object t, String name, Object v) {
        Field f = firstField(fields(t.getClass(), name), false);
        if (f == null) throw in.error("TypeError", "Нет поля «" + name + "»");
        try {
            f.set(Modifier.isStatic(f.getModifiers()) ? null : t, toJava(v, f.getType()));
        } catch (IllegalAccessException | RuntimeException e) {
            if (e instanceof JSThrow j) throw j;
            throw in.error("TypeError", "Поле «" + name + "» нельзя записать: " + e.getClass().getSimpleName());
        }
    }

    @SuppressWarnings("unchecked")
    void setMember(JavaObj self, String k, Object v) {
        check();
        Object t = self.target;
        int idx = index(k);
        if (idx >= 0) {
            if (t.getClass().isArray()) {
                if (idx >= Array.getLength(t)) throw in.error("RangeError", "Индекс за границей массива");
                Array.set(t, idx, toJava(v, t.getClass().getComponentType()));
                return;
            }
            if (t instanceof List<?> l) {
                try { ((List<Object>) l).set(idx, toJava(v, Object.class)); } catch (RuntimeException e) { throw in.error("RangeError", "Нельзя записать элемент списка: " + e.getClass().getSimpleName()); }
                return;
            }
        }
        writeField(t, k, v);
    }

    Object getStatic(JavaClass jc, String k) {
        check();
        if (k.equals("$name")) return jc.named;
        List<Field> fl = fields(jc.cls, k);
        for (Field f : fl) if (Modifier.isStatic(f.getModifiers())) return readField(null, f, k);
        List<Method> ms = new ArrayList<>();
        for (Method m : methods(jc.cls, k)) if (Modifier.isStatic(m.getModifiers())) ms.add(m);
        if (!ms.isEmpty()) return in.fn(k, (i, s, a) -> invoke(null, ms, a, jc.named + "." + k));
        return JS.UNDEF;
    }

    List<Object> iterate(Object t) {
        check();
        List<Object> r = new ArrayList<>();
        if (t.getClass().isArray()) {
            int n = Array.getLength(t);
            for (int i = 0; i < n; i++) r.add(toJs(Array.get(t, i)));
            return r;
        }
        if (t instanceof Map<?, ?> m) {
            for (Object e : m.entrySet()) r.add(toJs(e));
            return r;
        }
        if (t instanceof Iterable<?> it) {
            int n = 0;
            for (Object o : it) {
                if (++n > 100_000) break;
                r.add(toJs(o));
            }
            return r;
        }
        return null;
    }

    // ---------------- вызовы ----------------
    private int score(Executable e, Object[] args) {
        Class<?>[] pt = e.getParameterTypes();
        if (args.length == pt.length) {
            int s = 0;
            for (int i = 0; i < pt.length && s >= 0; i++) {
                int x = argScore(args[i], pt[i]);
                s = x < 0 ? -1 : s + x;
            }
            if (s >= 0) return 1000 + s;
        }
        if (e.isVarArgs() && args.length >= pt.length - 1) {
            int s = 0, fixed = pt.length - 1;
            for (int i = 0; i < fixed && s >= 0; i++) {
                int x = argScore(args[i], pt[i]);
                s = x < 0 ? -1 : s + x;
            }
            Class<?> comp = pt[fixed].getComponentType();
            for (int i = fixed; i < args.length && s >= 0; i++) {
                int x = argScore(args[i], comp);
                s = x < 0 ? -1 : s + x;
            }
            return s;
        }
        return -1;
    }

    private Object[] convert(Executable e, Object[] args) {
        Class<?>[] pt = e.getParameterTypes();
        Object[] out = new Object[pt.length];
        boolean direct = args.length == pt.length;
        if (direct && e.isVarArgs()) {
            Class<?> last = pt[pt.length - 1];
            direct = argScore(args[args.length - 1], last) >= 0;
        }
        if (direct) {
            for (int i = 0; i < pt.length; i++) out[i] = toJava(args[i], pt[i]);
            return out;
        }
        int fixed = pt.length - 1;
        for (int i = 0; i < fixed; i++) out[i] = toJava(args[i], pt[i]);
        Class<?> comp = pt[fixed].getComponentType();
        Object arr = Array.newInstance(comp, args.length - fixed);
        for (int j = 0; j < args.length - fixed; j++) Array.set(arr, j, toJava(args[fixed + j], comp));
        out[fixed] = arr;
        return out;
    }

    private <E extends Executable> E pick(List<E> cands, Object[] args, String label) {
        E best = null;
        int bestScore = -1;
        for (E e : cands) {
            int s = score(e, args);
            if (s > bestScore) { best = e; bestScore = s; }
        }
        if (best == null) {
            StringBuilder sb = new StringBuilder();
            for (E e : cands) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(e.getParameterCount()).append(" арг.");
            }
            throw in.error("TypeError", "Нет подходящей перегрузки «" + label + "» для " + args.length + " арг. (есть: " + (sb.length() == 0 ? "—" : sb) + ")");
        }
        return best;
    }

    private RuntimeException failure(Throwable cause, String label) {
        if (cause instanceof JSThrow j) return j;
        if (cause instanceof ScriptError s) return s;
        return in.error("Error", label + ": " + cause.getClass().getSimpleName() + (cause.getMessage() == null ? "" : ": " + cause.getMessage()));
    }

    Object invoke(Object target, List<Method> cands, Object[] args, String label) {
        check();
        in.charge(20);
        List<Method> usable = cands;
        if (target == null) {
            usable = new ArrayList<>();
            for (Method m : cands) if (Modifier.isStatic(m.getModifiers())) usable.add(m);
        }
        Method m = pick(usable, args, label);
        Object[] ja = convert(m, args);
        try {
            Object r = m.invoke(Modifier.isStatic(m.getModifiers()) ? null : target, ja);
            return m.getReturnType() == void.class ? JS.UNDEF : toJs(r);
        } catch (InvocationTargetException e) {
            throw failure(e.getCause() == null ? e : e.getCause(), label);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw in.error("Error", label + ": " + e.getClass().getSimpleName());
        }
    }

    Object construct(JavaClass jc, Object[] args) {
        check();
        in.charge(30);
        Class<?> c = jc.cls;
        if (c.isInterface() || Modifier.isAbstract(c.getModifiers())) throw in.error("TypeError", jc.named + " — интерфейс или абстрактный класс, new не подходит");
        List<Constructor<?>> cs = new ArrayList<>();
        for (Constructor<?> k : c.getDeclaredConstructors()) {
            if (!visible(c, k.getModifiers())) continue;
            if (!Modifier.isPublic(k.getModifiers()) || !Modifier.isPublic(c.getModifiers())) open(k);
            cs.add(k);
        }
        if (cs.isEmpty()) throw in.error("TypeError", "У " + jc.named + " нет доступных конструкторов");
        Constructor<?> k = pick(cs, args, "new " + jc.named);
        try {
            return toJs(k.newInstance(convert(k, args)));
        } catch (InvocationTargetException e) {
            throw failure(e.getCause() == null ? e : e.getCause(), "new " + jc.named);
        } catch (InstantiationException | IllegalAccessException | IllegalArgumentException e) {
            throw in.error("Error", "new " + jc.named + ": " + e.getClass().getSimpleName());
        }
    }

    // ---------------- колбэки: функции скрипта как интерфейсы Java ----------------
    private static boolean isObjectMethod(Method m) {
        String n = m.getName();
        int pc = m.getParameterCount();
        return (n.equals("equals") && pc == 1 && m.getParameterTypes()[0] == Object.class)
                || (n.equals("hashCode") && pc == 0) || (n.equals("toString") && pc == 0);
    }

    Object proxy(Class<?> iface, Object impl) {
        if (!iface.isInterface()) throw in.error("TypeError", "Функцию можно передать только туда, где ждут интерфейс (Runnable, Consumer…), а здесь " + shown(iface));
        if (!policy.allowedClass(iface)) throw in.error("Error", "Интерфейс недоступен скрипту: " + shown(iface));
        InvocationHandler h = (p, m, a) -> {
            if (isObjectMethod(m)) {
                switch (m.getName()) {
                    case "equals": return p == a[0];
                    case "hashCode": return System.identityHashCode(p);
                    default: return "ScriptProxy<" + iface.getSimpleName() + ">";
                }
            }
            JSFunction f = null;
            if (impl instanceof JSFunction fn) {
                if (Modifier.isAbstract(m.getModifiers())) f = fn;
            } else if (impl instanceof JSObject o) {
                String named = names.namedMethod(String.valueOf(names.namedClass(m.getDeclaringClass().getName())), m.getName());
                if (o.get(named) instanceof JSFunction fn) f = fn;
            }
            if (f == null) {
                if (m.isDefault()) return InvocationHandler.invokeDefault(p, m, a);
                return defaultValue(m.getReturnType());
            }
            return callback(f, m, a);
        };
        return Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, h);
    }

    private Object callback(JSFunction f, Method m, Object[] a) {
        Class<?> rt = m.getReturnType();
        if (Thread.currentThread() != owner) {
            host.log("[колбэк] вызван не из основного потока игры — пропущен");
            return defaultValue(rt);
        }
        try {
            if (in.idle()) host.freshBudget(in);
            Object[] ja = new Object[a == null ? 0 : a.length];
            for (int i = 0; i < ja.length; i++) ja[i] = toJs(a[i]);
            Object r = f.call(in, JS.UNDEF, ja);
            if (rt == void.class) return null;
            return toJava(r, rt);
        } catch (JSThrow | ScriptError e) {
            host.log("[колбэк] " + Interp.describe(e));
        } catch (RuntimeException e) {
            host.log("[колбэк] " + e);
        }
        return defaultValue(rt);
    }
}
