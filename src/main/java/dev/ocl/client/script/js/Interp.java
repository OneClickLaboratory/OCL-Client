package dev.ocl.client.script.js;

import java.util.ArrayList;
import java.util.List;

/** Интерпретатор: глобальная область, прототипы, лимиты выполнения. Один экземпляр на скрипт. */
public final class Interp {
    public final JSObject objectProto = new JSObject();
    public final JSObject functionProto = new JSObject(objectProto);
    public final JSObject arrayProto = new JSObject(objectProto);
    public final JSObject stringProto = new JSObject(objectProto);
    public final JSObject numberProto = new JSObject(objectProto);
    public final JSObject boolProto = new JSObject(objectProto);
    public final JSObject errorProto = new JSObject(objectProto);
    public final JSObject mapProto = new JSObject(objectProto);
    public final JSObject setProto = new JSObject(objectProto);

    final Env global = new Env(this, null, true);
    public int line;

    private long steps, maxSteps;
    private long deadline;
    private int depth;
    private static final int MAX_DEPTH = 120;

    public Interp(long maxSteps, long millis) {
        this.maxSteps = maxSteps;
        this.deadline = System.nanoTime() + millis * 1_000_000L;
        global.hasThis = true;
        Builtins.install(this);
    }

    /** Новый бюджет на очередной вызов (тик, событие, команда). */
    public void budget(long maxSteps, long millis) {
        this.maxSteps = maxSteps;
        this.steps = 0;
        this.depth = 0;
        this.deadline = System.nanoTime() + millis * 1_000_000L;
    }

    void tick() {
        if (++steps > maxSteps) throw new ScriptError("Превышен лимит операций (бесконечный цикл?)", line);
        if ((steps & 1023) == 0 && System.nanoTime() > deadline) throw new ScriptError("Превышено время выполнения", line);
    }

    void enter() {
        if (++depth > MAX_DEPTH) { depth = 0; throw error("RangeError", "Слишком глубокая рекурсия"); }
        tick();
    }

    void leave() { if (depth > 0) depth--; }

    /** Списать n шагов бюджета (тяжёлые встроенные операции, например вызовы Java). */
    public void charge(int n) {
        steps += Math.max(0, n - 1);
        tick();
    }

    /** true, если сейчас не выполняется ни один вызов скрипта (колбэк пришёл «со стороны» и бюджет надо выдать заново). */
    public boolean idle() { return depth == 0; }

    // ---------------- создание значений ----------------
    public JSObject obj() { return new JSObject(objectProto); }
    public JSArray arr() { return new JSArray(arrayProto); }
    public JSArray arr(List<?> items) { JSArray a = new JSArray(arrayProto); a.list.addAll(items); return a; }
    public JSFunction fn(String name, JSFunction.Native n) { return new JSFunction.NativeFn(this, name, n); }
    public void def(JSObject o, String name, JSFunction.Native n) { o.put(name, fn(name, n)); }
    public void global(String name, Object v) { global.define(name, v, false); }
    public Object getGlobal(String name) { Env.Binding b = global.vars.get(name); return b == null ? JS.UNDEF : b.v; }

    public JSObject makeError(String type, String msg) {
        JSObject e = new JSObject(errorProto);
        e.put("name", type);
        e.put("message", msg);
        return e;
    }

    public JSThrow error(String type, String msg) { return new JSThrow(makeError(type, msg)); }

    // ---------------- доступ к свойствам ----------------
    public Object get(Object t, Object k) {
        if (t instanceof JSArray a && k instanceof Double d) {
            int i = (int) (double) d;
            if (i == d && i >= 0) return a.at(i);
        }
        if (t instanceof JSObject o) return o.get(JS.key(k));
        if (t instanceof String s) {
            if (k instanceof Double d) {
                int i = (int) (double) d;
                return i == d && i >= 0 && i < s.length() ? String.valueOf(s.charAt(i)) : JS.UNDEF;
            }
            String ks = JS.key(k);
            if (ks.equals("length")) return (double) s.length();
            if (!ks.isEmpty() && Character.isDigit(ks.charAt(0))) {
                try { int i = Integer.parseInt(ks); return i < s.length() ? String.valueOf(s.charAt(i)) : JS.UNDEF; } catch (NumberFormatException ignored) {}
            }
            return stringProto.get(ks);
        }
        if (t instanceof Double) return numberProto.get(JS.key(k));
        if (t instanceof Boolean) return boolProto.get(JS.key(k));
        throw error("TypeError", "Нельзя прочитать свойство «" + JS.key(k) + "» у " + JS.toStr(t));
    }

    public void set(Object t, Object k, Object v) {
        if (t instanceof JSArray a && k instanceof Double d) {
            int i = (int) (double) d;
            if (i == d && i >= 0) { a.setAt(i, v); return; }
        }
        if (t instanceof JSObject o) { o.put(JS.key(k), v); return; }
        if (JS.nullish(t)) throw error("TypeError", "Нельзя записать свойство «" + JS.key(k) + "» в " + JS.toStr(t));
        // запись в примитив игнорируется, как в JS
    }

    public List<Object> iterate(Object v) {
        List<Object> r = new ArrayList<>();
        if (v instanceof JSArray a) { r.addAll(a.list); return r; }
        if (v instanceof String s) {
            s.codePoints().forEach(cp -> r.add(new String(Character.toChars(cp))));
            return r;
        }
        if (v instanceof JSMap m) {
            for (Object[] kv : m.data.values()) r.add(m.isSet ? kv[0] : arr(List.of(kv[0], kv[1])));
            return r;
        }
        if (v instanceof HostObject h) {
            List<Object> l = h.hostIterate(this);
            if (l != null) return l;
        }
        throw error("TypeError", JS.toStr(v) + " нельзя перебрать (ожидался массив, строка, Map, Set или список Java)");
    }

    // ---------------- вызовы ----------------
    public Object call(Object f, Object self, Object... args) {
        if (!(f instanceof JSFunction fn)) throw error("TypeError", "Это не функция");
        return fn.call(this, self, args);
    }

    /** Выполнить код в глобальной области. ScriptError — ошибка разбора или лимит; JSThrow — необработанный throw. */
    public Object run(String src) {
        Nodes.Block prog = Parser.parseProgram(src);
        Object c = prog.execBody(global);
        return c instanceof Nodes.Completion cc && cc != Nodes.Completion.BREAK && cc != Nodes.Completion.CONTINUE ? cc.value : JS.UNDEF;
    }

    /** Проверка синтаксиса без выполнения: null — всё в порядке, иначе текст ошибки со строкой. */
    public static String check(String src) {
        try {
            Parser.parseProgram(src);
            return null;
        } catch (ScriptError e) {
            return e.getMessage();
        } catch (RuntimeException | StackOverflowError e) {
            return "Не удалось разобрать код";
        }
    }

    public String toJson(Object v) {
        StringBuilder sb = new StringBuilder();
        return Builtins.stringify(v, sb, 0, 0, 0) ? sb.toString() : "null";
    }

    public Object fromJson(String s) {
        try { return Builtins.parseJson(this, s, new int[]{0}); } catch (RuntimeException e) { return JS.UNDEF; }
    }

    /** Текст необработанной ошибки скрипта для показа игроку. */
    public static String describe(Throwable t) {
        if (t instanceof ScriptError se) return se.getMessage();
        if (t instanceof JSThrow jt) {
            String s = JS.toStr(jt.value);
            return s;
        }
        if (t instanceof StackOverflowError) return "Слишком глубокая рекурсия";
        return String.valueOf(t);
    }
}
