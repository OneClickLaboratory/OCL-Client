package dev.ocl.client.script.js;

import java.util.ArrayList;
import java.util.List;

/** Дерево программы; каждый узел сам себя вычисляет. */
final class Nodes {
    private Nodes() {}

    // ---------------- завершения операторов ----------------
    static final class Completion {
        static final Completion BREAK = new Completion(), CONTINUE = new Completion();
        Object value = JS.UNDEF;
        Completion() {}
        Completion(Object v) { value = v; }
    }

    private static final class ShortCircuit extends RuntimeException {
        static final ShortCircuit I = new ShortCircuit();
        ShortCircuit() { super(null, null, false, false); }
    }

    abstract static class Node {
        int line;
        Object eval(Env e) { throw new IllegalStateException("не выражение"); }
        /** Оператор: null — обычное завершение, иначе Completion. */
        Object exec(Env e) { eval(e); return null; }
    }

    // ---------------- выражения ----------------
    static final class Lit extends Node {
        final Object v;
        Lit(Object v) { this.v = v; }
        @Override Object eval(Env e) { return v; }
    }

    static final class Ident extends Node {
        final String name;
        Ident(String n) { name = n; }
        @Override Object eval(Env e) {
            e.in.tick();
            Env.Binding b = e.find(name);
            if (b == null) {
                if (name.equals("undefined")) return JS.UNDEF;
                throw e.in.error("ReferenceError", "Переменная «" + name + "» не объявлена");
            }
            return b.v;
        }
        void assign(Env e, Object v) {
            Env.Binding b = e.find(name);
            if (b == null) throw e.in.error("ReferenceError", "Переменная «" + name + "» не объявлена (используйте let/const)");
            if (b.isConst) throw e.in.error("TypeError", "Нельзя изменить const «" + name + "»");
            b.v = v;
        }
    }

    static final class This extends Node {
        @Override Object eval(Env e) { return e.thisValue(); }
    }

    static final class Template extends Node {
        final List<String> quasis;
        final List<Node> exprs;
        Template(List<String> q, List<Node> x) { quasis = q; exprs = x; }
        @Override Object eval(Env e) {
            StringBuilder sb = new StringBuilder(quasis.get(0));
            for (int i = 0; i < exprs.size(); i++) {
                sb.append(JS.toStr(exprs.get(i).eval(e)));
                sb.append(quasis.get(i + 1));
            }
            return sb.toString();
        }
    }

    static final class Spread extends Node {
        final Node arg;
        Spread(Node a) { arg = a; }
    }

    static final class ArrayLit extends Node {
        final List<Node> items;
        ArrayLit(List<Node> i) { items = i; }
        @Override Object eval(Env e) {
            e.in.tick();
            JSArray a = new JSArray(e.in.arrayProto);
            for (Node n : items) {
                if (n instanceof Spread s) a.list.addAll(e.in.iterate(s.arg.eval(e)));
                else a.list.add(n == null ? JS.UNDEF : n.eval(e));
            }
            return a;
        }
    }

    static final class ObjectLit extends Node {
        final List<Object> keys = new ArrayList<>();   // String или Node (вычисляемый ключ)
        final List<Node> vals = new ArrayList<>();     // Spread для ...obj
        @Override Object eval(Env e) {
            e.in.tick();
            JSObject o = new JSObject(e.in.objectProto);
            for (int i = 0; i < keys.size(); i++) {
                Node v = vals.get(i);
                if (v instanceof Spread s) {
                    Object src = s.arg.eval(e);
                    if (src instanceof JSObject so) for (String k : so.keys()) o.put(k, so.get(k));
                    continue;
                }
                Object k = keys.get(i);
                String key = k instanceof Node kn ? JS.key(kn.eval(e)) : (String) k;
                Object val = v.eval(e);
                if (val instanceof Closure c && c.name.isEmpty()) c.name = key;
                o.put(key, val);
            }
            return o;
        }
    }

    static final class FuncExpr extends Node {
        final FuncDef def;
        FuncExpr(FuncDef d) { def = d; }
        @Override Object eval(Env e) { return new Closure(e.in, def, e); }
    }

    static final class Unary extends Node {
        final String op;
        final Node arg;
        Unary(String op, Node a) { this.op = op; arg = a; }
        @Override Object eval(Env e) {
            e.in.tick();
            switch (op) {
                case "typeof": {
                    if (arg instanceof Ident id && e.find(id.name) == null) return "undefined";
                    return JS.typeOf(arg.eval(e));
                }
                case "!": return !JS.truthy(arg.eval(e));
                case "-": return -JS.toNum(arg.eval(e));
                case "+": return JS.toNum(arg.eval(e));
                case "~": return (double) ~JS.toInt32(arg.eval(e));
                case "void": arg.eval(e); return JS.UNDEF;
                case "delete": {
                    if (arg instanceof Member m) {
                        Object o = m.obj.eval(e);
                        if (o instanceof JSObject jo) return jo.delete(JS.key(m.key(e)));
                    }
                    return true;
                }
            }
            throw new IllegalStateException(op);
        }
    }

    static final class Update extends Node {
        final boolean inc, prefix;
        final Node target;
        Update(boolean inc, boolean prefix, Node t) { this.inc = inc; this.prefix = prefix; target = t; }
        @Override Object eval(Env e) {
            e.in.tick();
            if (target instanceof Ident id) {
                double old = JS.toNum(id.eval(e));
                double nv = inc ? old + 1 : old - 1;
                id.assign(e, nv);
                return prefix ? nv : old;
            }
            Member m = (Member) target;
            Object o = m.obj.eval(e);
            Object k = m.key(e);
            double old = JS.toNum(e.in.get(o, k));
            double nv = inc ? old + 1 : old - 1;
            e.in.set(o, k, nv);
            return prefix ? nv : old;
        }
    }

    static final class Binary extends Node {
        final String op;
        final Node l, r;
        Binary(String op, Node l, Node r) { this.op = op.intern(); this.l = l; this.r = r; }
        @Override Object eval(Env e) {
            e.in.tick();
            Object a = l.eval(e), b = r.eval(e);
            return apply(e.in, op, a, b);
        }

        static Object apply(Interp in, String op, Object a, Object b) {
            switch (op) {
                case "+": {
                    if (a instanceof Double x && b instanceof Double y) return x + y;
                    if (a instanceof String || b instanceof String || a instanceof JSObject || b instanceof JSObject) {
                        return JS.toStr(a) + JS.toStr(b);
                    }
                    return JS.toNum(a) + JS.toNum(b);
                }
                case "-": return JS.toNum(a) - JS.toNum(b);
                case "*": return JS.toNum(a) * JS.toNum(b);
                case "/": return JS.toNum(a) / JS.toNum(b);
                case "%": {
                    double x = JS.toNum(a), y = JS.toNum(b);
                    return y == 0 || Double.isInfinite(x) ? Double.NaN : (Double.isInfinite(y) ? x : x % y);
                }
                case "**": return Math.pow(JS.toNum(a), JS.toNum(b));
                case "==": return JS.looseEq(a, b);
                case "!=": return !JS.looseEq(a, b);
                case "===": return JS.strictEq(a, b);
                case "!==": return !JS.strictEq(a, b);
                case "<": return compare(a, b, 0);
                case ">": return compare(b, a, 0);
                case "<=": return compare(b, a, 1);
                case ">=": return compare(a, b, 1);
                case "&": return (double) (JS.toInt32(a) & JS.toInt32(b));
                case "|": return (double) (JS.toInt32(a) | JS.toInt32(b));
                case "^": return (double) (JS.toInt32(a) ^ JS.toInt32(b));
                case "<<": return (double) (JS.toInt32(a) << (JS.toInt32(b) & 31));
                case ">>": return (double) (JS.toInt32(a) >> (JS.toInt32(b) & 31));
                case ">>>": return (double) ((JS.toInt32(a) & 0xFFFFFFFFL) >>> (JS.toInt32(b) & 31));
                case "instanceof": {
                    if (!(b instanceof JSFunction f)) throw in.error("TypeError", "Правая часть instanceof — не функция");
                    if (!(a instanceof JSObject o)) return false;
                    Object p = f.get("prototype");
                    for (JSObject q = o.proto; q != null; q = q.proto) if (q == p) return true;
                    return false;
                }
                case "in": {
                    if (b instanceof JSObject o) return o.has(JS.key(a));
                    throw in.error("TypeError", "Правая часть in должна быть объектом");
                }
            }
            throw new IllegalStateException(op);
        }

        /** a < b (orEq=0) или !(a < b) в смысле «b >= a» (orEq=1: a <= b ≡ !(b < a)). */
        private static boolean compare(Object a, Object b, int orEq) {
            if (a instanceof String x && b instanceof String y) {
                int c = x.compareTo(y);
                return orEq == 1 ? c >= 0 : c < 0;
            }
            double x = JS.toNum(a), y = JS.toNum(b);
            if (Double.isNaN(x) || Double.isNaN(y)) return false;
            return orEq == 1 ? x >= y : x < y;
        }
    }

    static final class Logical extends Node {
        final String op;
        final Node l, r;
        Logical(String op, Node l, Node r) { this.op = op; this.l = l; this.r = r; }
        @Override Object eval(Env e) {
            e.in.tick();
            Object a = l.eval(e);
            switch (op) {
                case "&&": return JS.truthy(a) ? r.eval(e) : a;
                case "||": return JS.truthy(a) ? a : r.eval(e);
                default: return JS.nullish(a) ? r.eval(e) : a;
            }
        }
    }

    static final class Cond extends Node {
        final Node c, a, b;
        Cond(Node c, Node a, Node b) { this.c = c; this.a = a; this.b = b; }
        @Override Object eval(Env e) { e.in.tick(); return JS.truthy(c.eval(e)) ? a.eval(e) : b.eval(e); }
    }

    static final class Seq extends Node {
        final List<Node> list;
        Seq(List<Node> l) { list = l; }
        @Override Object eval(Env e) {
            Object r = JS.UNDEF;
            for (Node n : list) r = n.eval(e);
            return r;
        }
    }

    static final class Member extends Node {
        final Node obj, prop;      // prop: Lit(String) для a.b
        final boolean optional;
        Member(Node o, Node p, boolean opt) { obj = o; prop = p; optional = opt; }
        Object key(Env e) { return prop.eval(e); }
        @Override Object eval(Env e) {
            e.in.tick();
            Object o = obj.eval(e);
            if (optional && JS.nullish(o)) throw ShortCircuit.I;
            return e.in.get(o, prop.eval(e));
        }
    }

    static final class OptChain extends Node {
        final Node inner;
        OptChain(Node i) { inner = i; }
        @Override Object eval(Env e) {
            try { return inner.eval(e); } catch (ShortCircuit s) { return JS.UNDEF; }
        }
    }

    static final class Call extends Node {
        final Node callee;
        final List<Node> args;
        final boolean optional;
        Call(Node c, List<Node> a, boolean opt) { callee = c; args = a; optional = opt; }

        static Object[] evalArgs(Env e, List<Node> args) {
            boolean spread = false;
            for (Node n : args) if (n instanceof Spread) { spread = true; break; }
            if (!spread) {
                Object[] r = new Object[args.size()];
                for (int i = 0; i < r.length; i++) r[i] = args.get(i).eval(e);
                return r;
            }
            List<Object> l = new ArrayList<>();
            for (Node n : args) {
                if (n instanceof Spread s) l.addAll(e.in.iterate(s.arg.eval(e)));
                else l.add(n.eval(e));
            }
            return l.toArray();
        }

        @Override Object eval(Env e) {
            e.in.tick();
            e.in.line = line;
            Object fn, self = JS.UNDEF;
            if (callee instanceof Member m) {
                Object o = m.obj.eval(e);
                if (m.optional && JS.nullish(o)) throw ShortCircuit.I;
                Object k = m.key(e);
                fn = e.in.get(o, k);
                self = o;
                if (optional && JS.nullish(fn)) throw ShortCircuit.I;
                if (!(fn instanceof JSFunction)) throw e.in.error("TypeError", describe(m, k) + " — не функция");
            } else {
                fn = callee.eval(e);
                if (optional && JS.nullish(fn)) throw ShortCircuit.I;
                if (!(fn instanceof JSFunction)) throw e.in.error("TypeError", (callee instanceof Ident id ? "«" + id.name + "»" : "Значение") + " — не функция");
            }
            Object[] a = evalArgs(e, args);
            return ((JSFunction) fn).call(e.in, self, a);
        }

        private static String describe(Member m, Object k) {
            return (m.obj instanceof Ident id ? id.name + "." : "") + JS.toStr(k);
        }
    }

    static final class New extends Node {
        final Node callee;
        final List<Node> args;
        New(Node c, List<Node> a) { callee = c; args = a; }
        @Override Object eval(Env e) {
            e.in.tick();
            Object f = callee.eval(e);
            if (!(f instanceof JSFunction fn)) throw e.in.error("TypeError", "new: это не конструктор");
            return fn.construct(e.in, Call.evalArgs(e, args));
        }
    }

    static final class Assign extends Node {
        final String op;      // "=", "+=", ...
        final Node target;    // Ident, Member или Pattern
        final Node value;
        Assign(String op, Node t, Node v) { this.op = op; target = t; value = v; }
        @Override Object eval(Env e) {
            e.in.tick();
            if (target instanceof Pattern p) {
                Object v = value.eval(e);
                p.bind(e, v, Pattern.ASSIGN);
                return v;
            }
            if (op.equals("=")) {
                if (target instanceof Ident id) {
                    Object v = value.eval(e);
                    if (v instanceof Closure c && c.name.isEmpty()) c.name = id.name;
                    id.assign(e, v);
                    return v;
                }
                Member m = (Member) target;
                Object o = m.obj.eval(e);
                Object k = m.key(e);
                Object v = value.eval(e);
                e.in.set(o, k, v);
                return v;
            }
            String bop = op.substring(0, op.length() - 1);
            if (target instanceof Ident id) {
                Object cur = id.eval(e);
                Object v = combine(e, bop, cur, null);
                if (v == NO_ASSIGN) return cur;
                id.assign(e, v);
                return v;
            }
            Member m = (Member) target;
            Object o = m.obj.eval(e);
            Object k = m.key(e);
            Object cur = e.in.get(o, k);
            Object v = combine(e, bop, cur, null);
            if (v == NO_ASSIGN) return cur;
            e.in.set(o, k, v);
            return v;
        }

        private static final Object NO_ASSIGN = new Object();

        private Object combine(Env e, String bop, Object cur, Object unused) {
            switch (bop) {
                case "&&": return JS.truthy(cur) ? value.eval(e) : NO_ASSIGN;
                case "||": return JS.truthy(cur) ? NO_ASSIGN : value.eval(e);
                case "??": return JS.nullish(cur) ? value.eval(e) : NO_ASSIGN;
                default: return Binary.apply(e.in, bop, cur, value.eval(e));
            }
        }
    }

    // ---------------- шаблоны привязки (деструктуризация) ----------------
    abstract static class Pattern extends Node {
        static final int ASSIGN = 0, VAR = 1, LET = 2, CONST = 3;
        abstract void bind(Env e, Object v, int mode);
    }

    static final class IdentPat extends Pattern {
        final String name;
        IdentPat(String n) { name = n; }
        @Override void bind(Env e, Object v, int mode) {
            if (v instanceof Closure c && c.name.isEmpty()) c.name = name;
            switch (mode) {
                case ASSIGN: new Ident(name).assign(e, v); break;
                case VAR: e.funcEnv().define(name, v, false); break;
                case LET: e.define(name, v, false); break;
                default: e.define(name, v, true);
            }
        }
    }

    static final class MemberPat extends Pattern {
        final Member m;
        MemberPat(Member m) { this.m = m; }
        @Override void bind(Env e, Object v, int mode) { e.in.set(m.obj.eval(e), m.key(e), v); }
    }

    static final class ObjPat extends Pattern {
        final List<Object> keys = new ArrayList<>();      // String | Node
        final List<Pattern> targets = new ArrayList<>();
        final List<Node> defaults = new ArrayList<>();
        Pattern rest;
        @Override void bind(Env e, Object v, int mode) {
            if (JS.nullish(v)) throw e.in.error("TypeError", "Нельзя деструктурировать " + JS.toStr(v));
            List<String> used = new ArrayList<>();
            for (int i = 0; i < keys.size(); i++) {
                Object k = keys.get(i);
                String key = k instanceof Node kn ? JS.key(kn.eval(e)) : (String) k;
                used.add(key);
                Object val = e.in.get(v, key);
                if (val == JS.UNDEF && defaults.get(i) != null) val = defaults.get(i).eval(e);
                targets.get(i).bind(e, val, mode);
            }
            if (rest != null) {
                JSObject o = new JSObject(e.in.objectProto);
                if (v instanceof JSObject src) for (String k : src.keys()) if (!used.contains(k)) o.put(k, src.get(k));
                rest.bind(e, o, mode);
            }
        }
    }

    static final class ArrPat extends Pattern {
        final List<Pattern> targets = new ArrayList<>(); // null — пропуск
        final List<Node> defaults = new ArrayList<>();
        Pattern rest;
        @Override void bind(Env e, Object v, int mode) {
            List<Object> items = e.in.iterate(v);
            for (int i = 0; i < targets.size(); i++) {
                Pattern t = targets.get(i);
                if (t == null) continue;
                Object val = i < items.size() ? items.get(i) : JS.UNDEF;
                if (val == JS.UNDEF && defaults.get(i) != null) val = defaults.get(i).eval(e);
                t.bind(e, val, mode);
            }
            if (rest != null) {
                JSArray a = new JSArray(e.in.arrayProto);
                for (int i = targets.size(); i < items.size(); i++) a.list.add(items.get(i));
                rest.bind(e, a, mode);
            }
        }
    }

    // ---------------- функции ----------------
    static final class FuncDef {
        String name = "";
        final List<Pattern> params = new ArrayList<>();
        final List<Node> defaults = new ArrayList<>();
        Pattern rest;
        Node body;            // Block или выражение (для стрелочной)
        boolean arrow, exprBody;
    }

    static final class Closure extends JSFunction {
        final FuncDef def;
        final Env scope;

        Closure(Interp in, FuncDef def, Env scope) {
            super(in.functionProto);
            this.def = def;
            this.scope = scope;
            this.name = def.name;
            if (!def.arrow) {
                JSObject proto = new JSObject(in.objectProto);
                proto.put("constructor", this);
                put("prototype", proto);
            }
        }

        @Override
        public Object call(Interp in, Object self, Object[] args) {
            in.enter();
            try {
                Env e = new Env(in, scope, true);
                if (!def.arrow) {
                    e.hasThis = true;
                    e.thisVal = self;
                    JSArray argv = new JSArray(in.arrayProto);
                    for (Object a : args) argv.list.add(a);
                    e.define("arguments", argv, false);
                }
                for (int i = 0; i < def.params.size(); i++) {
                    Object v = i < args.length ? args[i] : JS.UNDEF;
                    if (v == JS.UNDEF && def.defaults.get(i) != null) v = def.defaults.get(i).eval(e);
                    def.params.get(i).bind(e, v, Pattern.LET);
                }
                if (def.rest != null) {
                    JSArray r = new JSArray(in.arrayProto);
                    for (int i = def.params.size(); i < args.length; i++) r.list.add(args[i]);
                    def.rest.bind(e, r, Pattern.LET);
                }
                if (def.exprBody) return def.body.eval(e);
                Block b = (Block) def.body;
                Object c = b.execBody(e);
                if (c instanceof Completion cc && cc != Completion.BREAK && cc != Completion.CONTINUE) return cc.value;
                return JS.UNDEF;
            } finally {
                in.leave();
            }
        }
    }

    // ---------------- операторы ----------------
    static final class ExprStmt extends Node {
        final Node expr;
        ExprStmt(Node x) { expr = x; }
        @Override Object exec(Env e) { e.in.line = line; expr.eval(e); return null; }
    }

    static final class VarDecl extends Node {
        final int mode; // Pattern.VAR / LET / CONST
        final List<Pattern> targets = new ArrayList<>();
        final List<Node> inits = new ArrayList<>();
        VarDecl(int mode) { this.mode = mode; }
        @Override Object exec(Env e) {
            e.in.line = line;
            e.in.tick();
            for (int i = 0; i < targets.size(); i++) {
                Node init = inits.get(i);
                Object v = init == null ? JS.UNDEF : init.eval(e);
                targets.get(i).bind(e, v, mode);
            }
            return null;
        }
    }

    static final class FuncDecl extends Node {
        final FuncDef def;
        FuncDecl(FuncDef d) { def = d; }
        @Override Object exec(Env e) { return null; } // уже поднята
    }

    static final class Block extends Node {
        final List<Node> body;
        final boolean newScope;
        Block(List<Node> b, boolean newScope) { body = b; this.newScope = newScope; }

        void hoist(Env e) {
            for (Node n : body) if (n instanceof FuncDecl f) e.define(f.def.name, new Closure(e.in, f.def, e), false);
        }

        Object execBody(Env e) {
            hoist(e);
            for (Node n : body) {
                Object c = n.exec(e);
                if (c != null) return c;
            }
            return null;
        }

        @Override Object exec(Env e) {
            e.in.tick();
            return execBody(newScope ? new Env(e.in, e, false) : e);
        }
    }

    static final class If extends Node {
        final Node c, a, b;
        If(Node c, Node a, Node b) { this.c = c; this.a = a; this.b = b; }
        @Override Object exec(Env e) {
            e.in.line = line;
            e.in.tick();
            if (JS.truthy(c.eval(e))) return a.exec(e);
            return b == null ? null : b.exec(e);
        }
    }

    static final class While extends Node {
        final Node c, body;
        final boolean doWhile;
        While(Node c, Node b, boolean d) { this.c = c; body = b; doWhile = d; }
        @Override Object exec(Env e) {
            boolean first = doWhile;
            while (first || JS.truthy(c.eval(e))) {
                first = false;
                e.in.tick();
                Object r = body.exec(e);
                if (r == Completion.BREAK) break;
                if (r != null && r != Completion.CONTINUE) return r;
            }
            return null;
        }
    }

    static final class For extends Node {
        final Node init, test, update, body;
        For(Node i, Node t, Node u, Node b) { init = i; test = t; update = u; body = b; }
        @Override Object exec(Env e) {
            Env loop = new Env(e.in, e, false);
            if (init != null) init.exec(loop);
            boolean perIter = init instanceof VarDecl vd && vd.mode != Pattern.VAR;
            while (test == null || JS.truthy(test.eval(loop))) {
                e.in.tick();
                Env it = perIter ? loop.copyScope() : loop;
                Object r = body.exec(it);
                if (r == Completion.BREAK) break;
                if (r != null && r != Completion.CONTINUE) return r;
                if (perIter) { loop.vars.clear(); loop.vars.putAll(it.copyScope().vars); }
                if (update != null) update.eval(loop);
            }
            return null;
        }
    }

    static final class ForEach extends Node {
        final boolean isOf;
        final int mode;       // Pattern.* — как привязывать переменную
        final Pattern target;
        final Node iterable, body;
        ForEach(boolean of, int mode, Pattern t, Node it, Node b) { isOf = of; this.mode = mode; target = t; iterable = it; body = b; }
        @Override Object exec(Env e) {
            Object src = iterable.eval(e);
            List<Object> items;
            if (isOf) items = e.in.iterate(src);
            else {
                items = new ArrayList<>();
                if (src instanceof JSObject o) items.addAll(o.keys());
                else if (src instanceof String s) for (int i = 0; i < s.length(); i++) items.add(Integer.toString(i));
            }
            for (Object item : items) {
                e.in.tick();
                Env it = new Env(e.in, e, false);
                target.bind(it, item, mode);
                Object r = body.exec(it);
                if (r == Completion.BREAK) break;
                if (r != null && r != Completion.CONTINUE) return r;
            }
            return null;
        }
    }

    static final class Return extends Node {
        final Node arg;
        Return(Node a) { arg = a; }
        @Override Object exec(Env e) { e.in.line = line; return new Completion(arg == null ? JS.UNDEF : arg.eval(e)); }
    }

    static final class Break extends Node {
        @Override Object exec(Env e) { return Completion.BREAK; }
    }

    static final class Continue extends Node {
        @Override Object exec(Env e) { return Completion.CONTINUE; }
    }

    static final class Throw extends Node {
        final Node arg;
        Throw(Node a) { arg = a; }
        @Override Object exec(Env e) { e.in.line = line; throw new JSThrow(arg.eval(e)); }
    }

    static final class Try extends Node {
        final Block body, handler, fin;
        final Pattern param;
        Try(Block b, Pattern p, Block h, Block f) { body = b; param = p; handler = h; fin = f; }
        @Override Object exec(Env e) {
            Object result = null;
            try {
                try {
                    result = body.exec(e);
                } catch (JSThrow t) {
                    if (handler == null) throw t;
                    Env ce = new Env(e.in, e, false);
                    if (param != null) param.bind(ce, t.value, Pattern.LET);
                    result = handler.exec(ce);
                } catch (StackOverflowError so) {
                    if (handler == null) throw so;
                    Env ce = new Env(e.in, e, false);
                    if (param != null) param.bind(ce, e.in.makeError("RangeError", "Слишком глубокая рекурсия"), Pattern.LET);
                    result = handler.exec(ce);
                }
            } finally {
                if (fin != null) {
                    Object f = fin.exec(e);
                    if (f != null) return f;
                }
            }
            return result;
        }
    }

    static final class Switch extends Node {
        final Node disc;
        final List<Node> tests = new ArrayList<>(); // null — default
        final List<List<Node>> bodies = new ArrayList<>();
        Switch(Node d) { disc = d; }
        @Override Object exec(Env e) {
            Object v = disc.eval(e);
            Env se = new Env(e.in, e, false);
            int start = -1;
            for (int i = 0; i < tests.size(); i++) {
                if (tests.get(i) != null && JS.strictEq(v, tests.get(i).eval(se))) { start = i; break; }
            }
            if (start < 0) for (int i = 0; i < tests.size(); i++) if (tests.get(i) == null) start = i;
            if (start < 0) return null;
            for (int i = start; i < bodies.size(); i++) {
                for (Node n : bodies.get(i)) {
                    Object c = n.exec(se);
                    if (c == Completion.BREAK) return null;
                    if (c != null) return c;
                }
            }
            return null;
        }
    }

    static final class Empty extends Node {
        @Override Object exec(Env e) { return null; }
    }
}
