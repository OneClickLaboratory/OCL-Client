package dev.ocl.client.script.nodes;

import dev.ocl.client.script.nodes.NodeTypes.Param;
import dev.ocl.client.script.nodes.NodeTypes.Port;
import dev.ocl.client.script.nodes.NodeTypes.Type;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Граф блоков и его превращение в JavaScript. Чистая Java: не зависит от Minecraft. */
public final class NodeGraph {
    public static final class Node {
        public int id;
        public String type;
        public double x, y;
        /** В каком скрипте модуля лежит блок. */
        public int script = 1;
        public final Map<String, String> params = new LinkedHashMap<>();

        public Type def() { return NodeTypes.get(type); }

        public String param(String key) {
            String v = params.get(key);
            if (v != null) return v;
            Type t = def();
            Param p = t == null ? null : t.param(key);
            return p == null ? "" : p.def;
        }
    }

    public static final class Link {
        public int from, to;
        public String fromPort, toPort;
        public Link() {}
        public Link(int from, String fromPort, int to, String toPort) { this.from = from; this.fromPort = fromPort; this.to = to; this.toPort = toPort; }
    }

    /** Переменная модуля: объявляется в начале файла и видна из всех скриптов. */
    public static final class Var {
        public String name, type, init;
        public Var(String name, String type, String init) { this.name = name; this.type = type; this.init = init; }
    }

    /** Страница модуля: отдельный холст со своими блоками. */
    public static final class Script {
        public int id;
        public String name;
        public Script(int id, String name) { this.id = id; this.name = name; }
    }

    public static final String[] VAR_TYPES = {"number", "text", "bool", "list", "map", "item", "entity", "vec3", "color", "any"};

    public static String varTypeLabel(String type) {
        switch (type) {
            case "text": return "текст";
            case "bool": return "да/нет";
            case "list": return "список";
            case "map": return "словарь";
            case "item": return "предмет";
            case "entity": return "существо";
            case "vec3": return "вектор";
            case "color": return "цвет";
            case "any": return "любой";
            default: return "число";
        }
    }

    /** Название типа данных порта для подсказок. */
    public static String typeLabel(String dtype) {
        if (dtype.startsWith("list:")) return "Список<" + typeLabel(dtype.substring(5)) + ">";
        switch (dtype) {
            case "number": return "Число";
            case "text": return "Текст";
            case "bool": return "Да/нет";
            case "list": return "Список";
            case "map": return "Словарь";
            case "item": return "Предмет";
            case "entity": return "Существо";
            case "vec3": return "Вектор";
            case "blockpos": return "Позиция блока";
            case "color": return "Цвет";
            case "container": return "Контейнер";
            default: return "Любой";
        }
    }

    private static boolean scalar(String t) { return t.equals("number") || t.equals("text") || t.equals("bool"); }

    /** Можно ли подключить выход типа from ко входу типа to. */
    public static boolean compatible(String from, String to) {
        if (from.equals(to) || from.equals("any") || to.equals("any")) return true;
        if (from.startsWith("list") || to.startsWith("list")) return from.startsWith("list") && to.startsWith("list") && (from.equals("list") || to.equals("list"));
        if (scalar(from) && scalar(to)) return true;
        if ((from.equals("text") || from.equals("number")) && to.equals("color")) return true;
        if ((from.equals("vec3") && to.equals("blockpos")) || (from.equals("blockpos") && to.equals("vec3"))) return true;
        // структуры — это словари с известными полями
        return to.equals("map") && (from.equals("item") || from.equals("entity") || from.equals("vec3") || from.equals("blockpos") || from.equals("color") || from.equals("container"));
    }

    /** Тип данных, который реально выдаёт выход блока: учитывает тип переменной и тип элементов списка на входе. */
    public String outType(Node n, Port p) { return outType(n, p, 0); }

    private String outType(Node n, Port p, int depth) {
        if (p == null) return "any";
        if (n.type.equals("var.get")) {
            Var v = var(n.param("name").strip());
            return v == null ? "any" : v.type;
        }
        String d = p.dtype;
        if (d.equals("=list") || d.equals("=elem")) {
            String in = "any";
            Link l = depth > 8 ? null : linkInto(n.id, "list");
            if (l != null) {
                Node src = node(l.from);
                if (src != null && src.def() != null) in = outType(src, src.def().outPort(l.fromPort), depth + 1);
            }
            if (d.equals("=list")) return in.startsWith("list") ? in : "list";
            return in.startsWith("list:") ? in.substring(5) : "any";
        }
        return d;
    }

    public static String defaultInit(String type) {
        switch (type) {
            case "bool": return "false";
            case "text": case "list": case "map": case "item": case "entity": case "vec3": case "color": case "any": return "";
            default: return "0";
        }
    }

    public String name = "Мой модуль";
    public String description = "Собрано в редакторе нод";
    public final List<Node> nodes = new ArrayList<>();
    public final List<Link> links = new ArrayList<>();
    public final List<Var> vars = new ArrayList<>();
    public final List<Script> scripts = new ArrayList<>();
    private int nextId = 1, nextScriptId = 2;

    public NodeGraph() { scripts.add(new Script(1, "Главный")); }

    // ---------------- правка ----------------
    public Node add(String type, double x, double y) { return add(type, x, y, scripts.get(0).id); }

    public Node add(String type, double x, double y, int script) {
        Type t = NodeTypes.get(type);
        if (t == null) return null;
        Node n = new Node();
        n.id = nextId++;
        n.type = type;
        n.x = x;
        n.y = y;
        n.script = script;
        for (Param p : t.params) n.params.put(p.id, p.def);
        nodes.add(n);
        return n;
    }

    public Node duplicate(Node src) {
        Node n = add(src.type, src.x + 24, src.y + 24, src.script);
        if (n != null) n.params.putAll(src.params);
        return n;
    }

    /** Для загрузки из файла: сохраняет id. */
    public void addLoaded(Node n) {
        nodes.add(n);
        nextId = Math.max(nextId, n.id + 1);
    }

    public Node node(int id) { for (Node n : nodes) if (n.id == id) return n; return null; }

    public void remove(Node n) {
        nodes.remove(n);
        links.removeIf(l -> l.from == n.id || l.to == n.id);
    }

    public Link linkInto(int to, String toPort) {
        for (Link l : links) if (l.to == to && l.toPort.equals(toPort)) return l;
        return null;
    }

    public Link linkFrom(int from, String fromPort) {
        for (Link l : links) if (l.from == from && l.fromPort.equals(fromPort)) return l;
        return null;
    }

    /** Соединить выход с входом. Поток: у выхода один провод (новый заменяет старый). Значение: у входа один провод. */
    public boolean connect(int from, String fromPort, int to, String toPort) {
        Node a = node(from), b = node(to);
        if (a == null || b == null || a == b || a.def() == null || b.def() == null || a.script != b.script) return false;
        Port po = a.def().outPort(fromPort), pi = b.def().inPort(toPort);
        if (po == null || pi == null || po.flow != pi.flow) return false;
        if (!po.flow && !compatible(outType(a, po), pi.dtype)) return false;
        links.removeIf(l -> l.to == to && l.toPort.equals(toPort));
        if (po.flow) links.removeIf(l -> l.from == from && l.fromPort.equals(fromPort));
        links.add(new Link(from, fromPort, to, toPort));
        return true;
    }

    // ---------------- скрипты ----------------
    public Script script(int id) { for (Script s : scripts) if (s.id == id) return s; return null; }

    public Script addScript(String name) {
        Script s = new Script(nextScriptId++, name);
        scripts.add(s);
        return s;
    }

    public void addLoadedScript(Script s) {
        scripts.add(s);
        nextScriptId = Math.max(nextScriptId, s.id + 1);
    }

    public int nodeCount(int scriptId) {
        int c = 0;
        for (Node n : nodes) if (n.script == scriptId) c++;
        return c;
    }

    /** Удаляет скрипт вместе с блоками. Последний скрипт удалить нельзя. */
    public boolean removeScript(int id) {
        if (scripts.size() <= 1 || script(id) == null) return false;
        for (Node n : new ArrayList<>(nodes)) if (n.script == id) remove(n);
        scripts.removeIf(s -> s.id == id);
        return true;
    }

    public String freshScriptName() {
        for (int i = scripts.size() + 1; ; i++) {
            String nm = "Скрипт " + i;
            boolean used = false;
            for (Script s : scripts) if (s.name.equals(nm)) used = true;
            if (!used) return nm;
        }
    }

    // ---------------- переменные ----------------
    public Var var(String name) { for (Var v : vars) if (v.name.equals(name)) return v; return null; }

    public Var addVar(String name, String type) {
        Var v = var(name);
        if (v != null) return v;
        v = new Var(name, type, defaultInit(type));
        vars.add(v);
        return v;
    }

    public String freshVarName() {
        for (int i = vars.size() + 1; ; i++) {
            String nm = "переменная" + i;
            if (var(nm) == null) return nm;
        }
    }

    /** Переименовывает переменную и все блоки, которые на неё ссылаются. */
    public boolean renameVar(String old, String nw) {
        nw = nw.strip();
        Var v = var(old);
        if (v == null || nw.isEmpty() || (!nw.equals(old) && var(nw) != null)) return false;
        v.name = nw;
        for (Node n : nodes) {
            Type t = n.def();
            if (t == null) continue;
            for (Param p : t.params) if (p.type.equals("var") && n.param(p.id).equals(old)) n.params.put(p.id, nw);
        }
        return true;
    }

    public void removeVar(String name) { vars.removeIf(v -> v.name.equals(name)); }

    /** Имена переменных, на которые ссылаются блоки. */
    private static List<String> varRefs(Node n) {
        List<String> r = new ArrayList<>();
        Type t = n.def();
        if (t == null) return r;
        for (Param p : t.params) if (p.type.equals("var")) { String s = n.param(p.id).strip(); if (!s.isEmpty()) r.add(s); }
        return r;
    }

    /** Добавляет в список переменных всё, что упомянуто в блоках (например, из старых файлов). */
    public void syncVars() {
        for (Node n : nodes) for (String s : varRefs(n)) if (var(s) == null) vars.add(new Var(s, "number", "0"));
    }

    /** Имена функций, определённых блоками «Функция». */
    public List<String> functionNames() {
        List<String> r = new ArrayList<>();
        for (Node n : nodes) if (n.type.equals("fn.def")) { String s = n.param("name").strip(); if (!s.isEmpty() && !r.contains(s)) r.add(s); }
        return r;
    }

    /** Приводит граф в порядок после загрузки. */
    public void normalize() {
        if (scripts.isEmpty()) scripts.add(new Script(1, "Главный"));
        for (Script s : scripts) nextScriptId = Math.max(nextScriptId, s.id + 1);
        for (Node n : nodes) if (script(n.script) == null) n.script = scripts.get(0).id;
        syncVars();
    }

    // ---------------- генерация кода ----------------
    public static final class Result {
        public String code;
        public final List<String> warnings = new ArrayList<>();
        /** Разрешения, которые понадобятся готовому скрипту (например, «java»). */
        public final List<String> permissions = new ArrayList<>();
        void warn(String w) { if (!warnings.contains(w)) warnings.add(w); }
    }

    private static final Pattern PH = Pattern.compile("\\{(p|in|flow|var|raw|fn|js|args):([^{}]*)\\}|\\{(id|setting|math)\\}");
    private static final Pattern JS_ARG = Pattern.compile("\\$([a-h])(?![A-Za-z0-9_])");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+([.,]\\d+)?");

    private Result res;
    private boolean inHud;
    private final Set<Integer> path = new HashSet<>();
    /** «номер блока:выход потока» для всех выходов, внутри которых мы сейчас находимся. */
    private final Set<String> scopes = new HashSet<>();
    private final Set<String> fnNames = new HashSet<>();

    public static String settingKey(Node n) { return "s" + n.id; }

    public Result generate() {
        res = new Result();
        path.clear();
        scopes.clear();
        fnNames.clear();
        StringBuilder body = new StringBuilder();
        StringBuilder funcs = new StringBuilder();
        StringBuilder settings = new StringBuilder();
        Set<String> declared = new LinkedHashSet<>();
        Set<String> known = new HashSet<>();

        for (Var v : vars) {
            declared.add("let " + varName(v.name) + " = " + initCode(v) + ";");
            known.add(v.name);
        }
        Set<String> perms = new TreeSet<>();
        for (Node n : nodes) {
            Type t = n.def();
            if (t == null) continue;
            if (!t.perm.isEmpty()) perms.add(t.perm);
            for (Param p : t.params) if (p.type.equals("code") && n.param(p.id).contains("Java.")) perms.add("java");
            for (String s : varRefs(n)) if (known.add(s)) declared.add("let " + varName(s) + " = 0;");
            if (!t.decl.isEmpty()) declared.add(t.decl.replace("{id}", Integer.toString(n.id)));
            if (t.settingKind != null) appendSetting(settings, n, t);
            if (n.type.equals("fn.def")) {
                String nm = n.param("name").strip();
                if (nm.isEmpty()) res.warn("Блок «Функция» без имени");
                else if (!fnNames.add(funcName(nm))) res.warn("Две функции с одинаковым именем «" + nm + "»");
            }
        }

        // порядок: по скриптам, внутри скрипта сверху вниз
        List<Node> order = new ArrayList<>();
        for (Node n : nodes) if (n.def() != null && n.def().isEvent()) order.add(n);
        Map<Integer, Integer> scriptIndex = new HashMap<>();
        for (int i = 0; i < scripts.size(); i++) scriptIndex.put(scripts.get(i).id, i);
        order.sort(Comparator.<Node>comparingInt(n -> scriptIndex.getOrDefault(n.script, 0))
                .thenComparingDouble(n -> n.y).thenComparingDouble(n -> n.x).thenComparingInt(n -> n.id));

        for (Node n : order) {
            if (!n.type.equals("fn.def") || n.param("name").isBlank()) continue;
            inHud = false;
            path.clear();
            path.add(n.id);
            funcs.append(fill(n, n.def().tpl)).append("\n\n");
        }
        int lastScript = -1;
        for (Node n : order) {
            if (n.type.equals("fn.def")) continue;
            if (n.script != lastScript) {
                lastScript = n.script;
                Script s = script(n.script);
                if (scripts.size() > 1 && s != null) body.append("// ── Скрипт: ").append(s.name.replace('\n', ' ')).append(" ──\n");
            }
            inHud = n.type.equals("ev.hud");
            path.clear();
            path.add(n.id);
            body.append(fill(n, n.def().tpl)).append("\n\n");
        }

        StringBuilder out = new StringBuilder();
        out.append("// Создано редактором нод. Правь блоки в редакторе: при сохранении этот файл пересоздаётся.\n");
        res.permissions.addAll(perms);
        out.append("module({\n  name: ").append(quote(name)).append(",\n  description: ").append(quote(description));
        if (!perms.isEmpty()) {
            StringBuilder pa = new StringBuilder();
            for (String p : perms) { if (pa.length() > 0) pa.append(", "); pa.append(quote(p)); }
            out.append(",\n  permissions: [").append(pa).append("]");
        }
        if (settings.length() > 0) out.append(",\n  settings: {\n").append(settings.substring(0, settings.length() - 2)).append("\n  }");
        out.append("\n});\n\n");
        for (String d : declared) out.append(d).append('\n');
        if (!declared.isEmpty()) out.append('\n');
        if (funcs.length() > 0) out.append("// ── Функции ──\n").append(funcs);
        out.append(body);
        res.code = indent(out.toString().replaceAll("\\}\\s*else \\{\\s*\\}", "}").stripTrailing() + "\n");
        return res;
    }

    public static String initCode(Var v) {
        switch (v.type) {
            case "text": return quote(v.init);
            case "bool": return v.init.strip().equals("true") ? "true" : "false";
            case "list": return "[]";
            case "map": return "{}";
            case "item": case "entity": case "vec3": case "color": case "any": return "null";
            default: return num(v.init, 0);
        }
    }

    private void appendSetting(StringBuilder sb, Node n, Type t) {
        String key = settingKey(n);
        String label = n.param(t.settingKind.equals("key") ? "key" : "label");
        sb.append("    ").append(key).append(": { ");
        switch (t.settingKind) {
            case "number":
                sb.append("type: \"number\", label: ").append(quote(label)).append(", default: ").append(num(n.param("def"), 5))
                        .append(", min: ").append(num(n.param("min"), 0)).append(", max: ").append(num(n.param("max"), 10)).append(", step: ").append(stepFor(n));
                break;
            case "bool":
                sb.append("type: \"bool\", label: ").append(quote(label)).append(", default: ").append(n.param("def").equals("true"));
                break;
            case "text":
                sb.append("type: \"text\", label: ").append(quote(label)).append(", default: ").append(quote(n.param("def")));
                break;
            case "color":
                sb.append("type: \"color\", label: ").append(quote(label)).append(", default: ").append(quote(n.param("def")));
                break;
            case "mode": {
                List<String> opts = new ArrayList<>();
                for (String s : n.param("opts").split(",")) if (!s.isBlank()) opts.add(s.strip());
                if (opts.isEmpty()) opts.add("Один");
                String def = n.param("def").strip();
                if (!opts.contains(def)) def = opts.get(0);
                StringBuilder o = new StringBuilder();
                for (String s : opts) { if (o.length() > 0) o.append(", "); o.append(quote(s)); }
                sb.append("type: \"mode\", label: ").append(quote(label)).append(", options: [").append(o).append("], default: ").append(quote(def));
                break;
            }
            default:
                sb.append("type: \"key\", label: ").append(quote("Клавиша: " + n.param("key"))).append(", default: ").append(quote(n.param("key")));
        }
        sb.append(" },\n");
    }

    private String stepFor(Node n) {
        double span = Math.abs(Double.parseDouble(num(n.param("max"), 10)) - Double.parseDouble(num(n.param("min"), 0)));
        return span > 20 ? "1" : span > 2 ? "0.5" : "0.05";
    }

    private String fill(Node n, String tpl) {
        Matcher m = PH.matcher(tpl);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String rep;
            if (m.group(3) != null) {
                switch (m.group(3)) {
                    case "id": rep = Integer.toString(n.id); break;
                    case "setting": rep = settingKey(n); break;
                    default: {
                        String op = raw(n, "op"), a = input(n, "a"), b = input(n, "b");
                        rep = op.equals("min") || op.equals("max") ? "Math." + op + "(" + a + ", " + b + ")" : "(" + a + " " + op + " " + b + ")";
                    }
                }
            } else {
                String name = m.group(2);
                switch (m.group(1)) {
                    case "p": rep = literal(n, name); break;
                    case "raw": rep = raw(n, name); break;
                    case "var": rep = varRef(n, name); break;
                    case "fn": rep = fnRef(n, name); break;
                    case "js": rep = js(n, name); break;
                    case "args": rep = args(n, name); break;
                    case "in": rep = input(n, name); break;
                    default: rep = flow(n, name);
                }
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Код, подключённый к выходу потока. */
    private String flow(Node n, String port) {
        Link l = linkFrom(n.id, port);
        if (l == null) return "";
        Node next = node(l.to);
        if (next == null || next.def() == null) return "";
        Type t = next.def();
        if (!path.add(next.id)) {
            res.warn("Цикл из блоков: «" + t.title + "» — провод назад не поддерживается");
            return "";
        }
        String key = n.id + ":" + port;
        scopes.add(key);
        try {
            if (t.needsHud && !inHud) {
                res.warn("«" + t.title + "» работает только внутри события «Рисование (HUD)»");
                return "";
            }
            return fill(next, t.tpl);
        } finally {
            path.remove(next.id);
            scopes.remove(key);
        }
    }

    /** Выражение для входа-значения: провод или встроенное поле. */
    private String input(Node n, String port) {
        Type t = n.def();
        Port p = t.inPort(port);
        Link l = linkInto(n.id, port);
        if (l == null) {
            if (p != null && p.ptype != null) return literal(n, port);
            if (p != null && p.required) res.warn("«" + t.title + "»: не подключён вход «" + p.label + "»");
            return "undefined";
        }
        Node src = node(l.from);
        if (src == null || src.def() == null) return "undefined";
        Type st = src.def();
        if (st.needsHud && !inHud) {
            res.warn("«" + st.title + "» доступен только внутри события «Рисование (HUD)»");
            return "0";
        }
        Port op = st.outPort(l.fromPort);
        if (op == null) return "undefined";
        if (!st.isValue()) {
            // значение блока потока: живёт только в той ветке кода, которая его создала
            if (!path.contains(src.id)) {
                res.warn("«" + t.title + "»: значение «" + op.label + "» из блока «" + st.title + "» недоступно здесь — используй его только в цепочке после этого блока");
                return "undefined";
            }
            if (op.scope != null && !scopes.contains(src.id + ":" + op.scope)) {
                res.warn("«" + op.label + "» из блока «" + st.title + "» доступно только внутри его ветки «" + portLabel(st, op.scope) + "»");
                return "undefined";
            }
            return op.code == null ? "undefined" : fill(src, op.code);
        }
        if (!path.add(src.id + 100000)) { res.warn("Цикл значений в «" + st.title + "»"); return "0"; }
        try {
            return fill(src, op.code != null ? op.code : st.expr);
        } finally {
            path.remove(src.id + 100000);
        }
    }

    private static String portLabel(Type t, String id) {
        Port p = t.outPort(id);
        return p == null || p.label.isEmpty() ? id : p.label;
    }

    private String literal(Node n, String key) {
        Type t = n.def();
        Param p = t.param(key);
        String v = n.param(key);
        String type = p != null ? p.type : "text";
        switch (type) {
            case "number": return num(v, 0);
            case "bool": return v.equals("true") ? "true" : "false";
            case "any": return anyLiteral(v);
            default: return quote(v);
        }
    }

    /** Поле «что угодно»: число, true/false, null — как есть, остальное — текст; пустое — «нет значения». */
    static String anyLiteral(String v) {
        String s = v.strip();
        if (s.isEmpty()) return "undefined";
        if (s.equals("true") || s.equals("false") || s.equals("null")) return s;
        if (NUMBER.matcher(s).matches()) return num(s, 0);
        return quote(v);
    }

    private String raw(Node n, String key) {
        Param p = n.def().param(key);
        if (p == null) return "undefined";
        String v = n.param(key);
        if (p.options != null) {
            int idx = Arrays.asList(p.options).indexOf(v);
            if (idx < 0) idx = Math.max(0, Arrays.asList(p.options).indexOf(p.def));
            if (p.codes == null) return p.options[idx];
            return fill(n, p.codes[idx]);
        }
        return p.type.equals("code") ? v : "undefined";
    }

    private String varRef(Node n, String key) {
        String nm = n.param(key).strip();
        if (nm.isEmpty()) {
            res.warn("«" + n.def().title + "»: не выбрана переменная");
            return "undefined";
        }
        return varName(nm);
    }

    private String fnRef(Node n, String key) {
        String nm = n.param(key).strip();
        if (nm.isEmpty()) {
            res.warn("«" + n.def().title + "»: не выбрана функция");
            return "undefined";
        }
        if (!n.type.equals("fn.def") && !fnNames.contains(funcName(nm))) res.warn("Функции «" + nm + "» нет — добавь блок «Функция (определение)»");
        return funcName(nm);
    }

    private String js(Node n, String key) {
        String code = n.param(key);
        Matcher m = JS_ARG.matcher(code);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            // $d…$h заменяем только у блоков, у которых есть такой вход: иначе это просто имя в коде пользователя
            if (n.def().inPort(m.group(1)) == null) m.appendReplacement(sb, Matcher.quoteReplacement(m.group()));
            else m.appendReplacement(sb, Matcher.quoteReplacement("(" + input(n, m.group(1)) + ")"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Список входов через запятую для вызова: пустые входы в конце отбрасываются, чтобы Java видел ровно столько аргументов, сколько задано. */
    private String args(Node n, String ports) {
        List<String> parts = new ArrayList<>();
        for (String p : ports.split(",")) parts.add(input(n, p.strip()));
        int end = parts.size();
        while (end > 0 && parts.get(end - 1).equals("undefined")) end--;
        return String.join(", ", parts.subList(0, end));
    }

    private static String num(String s, double dflt) {
        try {
            double d = Double.parseDouble(s.trim().replace(',', '.'));
            if (Double.isNaN(d) || Double.isInfinite(d)) throw new NumberFormatException();
            return d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : Double.toString(d);
        } catch (NumberFormatException e) {
            return dflt == Math.rint(dflt) ? Long.toString((long) dflt) : Double.toString(dflt);
        }
    }

    public static String varName(String raw) { return "v_" + ident(raw.strip()); }

    public static String funcName(String raw) { return "f_" + ident(raw.strip()); }

    private static String ident(String raw) {
        StringBuilder sb = new StringBuilder();
        for (char c : raw.toCharArray()) sb.append(Character.isLetterOrDigit(c) || c == '_' ? c : '_');
        return sb.toString();
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    /** Расставляет отступы по фигурным скобкам и убирает пустые строки внутри блоков. */
    static String indent(String code) {
        StringBuilder sb = new StringBuilder();
        int depth = 0;
        boolean prevBlank = true;
        for (String raw : code.split("\n", -1)) {
            String line = raw.strip();
            if (line.isEmpty()) {
                if (!prevBlank && depth == 0) sb.append('\n');
                prevBlank = true;
                continue;
            }
            prevBlank = false;
            int d = depth;
            if (line.startsWith("}") || line.startsWith("]")) d = Math.max(0, d - 1);
            sb.append("  ".repeat(d)).append(line).append('\n');
            depth = Math.max(0, depth + count(line, '{') - count(line, '}'));
        }
        return sb.toString();
    }

    private static int count(String s, char c) {
        int n = 0;
        boolean str = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\') { i++; continue; }
            if (ch == '"') str = !str;
            else if (!str && ch == c) n++;
        }
        return n;
    }
}
