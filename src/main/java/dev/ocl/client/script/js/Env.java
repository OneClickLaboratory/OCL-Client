package dev.ocl.client.script.js;

import java.util.HashMap;

/** Область видимости. */
public final class Env {
    static final class Binding {
        Object v;
        final boolean isConst;
        Binding(Object v, boolean c) { this.v = v; this.isConst = c; }
    }

    final Env parent;
    final Interp in;
    final HashMap<String, Binding> vars = new HashMap<>(8);
    final boolean isFunc;
    boolean hasThis;
    Object thisVal = JS.UNDEF;

    Env(Interp in, Env parent, boolean isFunc) {
        this.in = in;
        this.parent = parent;
        this.isFunc = isFunc;
    }

    Env funcEnv() {
        Env e = this;
        while (!e.isFunc && e.parent != null) e = e.parent;
        return e;
    }

    void define(String name, Object v, boolean isConst) { vars.put(name, new Binding(v, isConst)); }

    Binding find(String name) {
        for (Env e = this; e != null; e = e.parent) {
            Binding b = e.vars.get(name);
            if (b != null) return b;
        }
        return null;
    }

    Object thisValue() {
        for (Env e = this; e != null; e = e.parent) if (e.hasThis) return e.thisVal;
        return JS.UNDEF;
    }

    /** Копия для итерации цикла с let: замыкания в теле видят своё значение. */
    Env copyScope() {
        Env c = new Env(in, parent, isFunc);
        for (var en : vars.entrySet()) c.vars.put(en.getKey(), new Binding(en.getValue().v, en.getValue().isConst));
        return c;
    }
}
