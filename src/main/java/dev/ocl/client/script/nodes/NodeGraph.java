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

    public String name = "Мой модуль";
    public String description = "Собрано в редакторе нод";
    public final List<Node> nodes = new ArrayList<>();
    public final List<Link> links = new ArrayList<>();
    private int nextId = 1;

    // ---------------- правка ----------------
    public Node add(String type, double x, double y) {
        Type t = NodeTypes.get(type);
        if (t == null) return null;
        Node n = new Node();
        n.id = nextId++;
        n.type = type;
        n.x = x;
        n.y = y;
        for (Param p : t.params) n.params.put(p.id, p.def);
        nodes.add(n);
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
        if (a == null || b == null || a == b || a.def() == null || b.def() == null) return false;
        Port po = a.def().outPort(fromPort), pi = b.def().inPort(toPort);
        if (po == null || pi == null || po.flow != pi.flow) return false;
        links.removeIf(l -> l.to == to && l.toPort.equals(toPort));
        if (po.flow) links.removeIf(l -> l.from == from && l.fromPort.equals(fromPort));
        links.add(new Link(from, fromPort, to, toPort));
        return true;
    }

    // ---------------- генерация кода ----------------
    public static final class Result {
        public String code;
        public final List<String> warnings = new ArrayList<>();
    }

    private static final Pattern PH = Pattern.compile("\\{(p|in|flow|var|raw):([^{}]*)\\}|\\{(id|setting|math)\\}");

    private Result res;
    private boolean inHud;
    private final Set<Integer> path = new HashSet<>();

    public static String settingKey(Node n) { return "s" + n.id; }

    public Result generate() {
        res = new Result();
        StringBuilder body = new StringBuilder();
        StringBuilder decls = new StringBuilder();
        StringBuilder settings = new StringBuilder();
        Set<String> declared = new LinkedHashSet<>();

        for (Node n : nodes) {
            Type t = n.def();
            if (t == null) continue;
            if (!t.decl.isEmpty()) declared.add(t.decl.replace("{id}", Integer.toString(n.id)));
            if (n.type.startsWith("var.")) declared.add("let " + varName(n.param("name")) + " = 0;");
            if (t.settingKind != null) appendSetting(settings, n, t);
        }
        for (Node n : nodes) {
            Type t = n.def();
            if (t == null || !t.isEvent()) continue;
            inHud = n.type.equals("ev.hud");
            path.clear();
            path.add(n.id);
            body.append(fill(n, t.tpl)).append("\n\n");
        }

        StringBuilder out = new StringBuilder();
        out.append("// Создано редактором нод. Правь блоки в редакторе: при сохранении этот файл пересоздаётся.\n");
        out.append("module({\n  name: ").append(quote(name)).append(",\n  description: ").append(quote(description));
        if (settings.length() > 0) out.append(",\n  settings: {\n").append(settings.substring(0, settings.length() - 2)).append("\n  }");
        out.append("\n});\n\n");
        for (String d : declared) out.append(d).append('\n');
        if (!declared.isEmpty()) out.append('\n');
        out.append(body);
        res.code = indent(out.toString().replaceAll("\\}\\s*else \\{\\s*\\}", "}").stripTrailing() + "\n");
        return res;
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
                    case "var": rep = varName(n.param(name)); break;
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
            res.warnings.add("Цикл из блоков: «" + t.title + "» — провод назад не поддерживается");
            return "";
        }
        try {
            if (t.needsHud && !inHud) {
                res.warnings.add("«" + t.title + "» работает только внутри события «Рисование (HUD)»");
                return "";
            }
            return fill(next, t.tpl);
        } finally {
            path.remove(next.id);
        }
    }

    /** Выражение для входа-значения: провод или встроенное поле. */
    private String input(Node n, String port) {
        Type t = n.def();
        Port p = t.inPort(port);
        Link l = linkInto(n.id, port);
        if (l == null) return p != null && p.ptype != null ? literal(n, port) : "undefined";
        Node src = node(l.from);
        if (src == null || src.def() == null) return "undefined";
        Type st = src.def();
        if (st.needsHud && !inHud) {
            res.warnings.add("«" + st.title + "» доступен только внутри события «Рисование (HUD)»");
            return "0";
        }
        Port op = st.outPort(l.fromPort);
        if (st.isEvent()) return op == null || op.code == null ? "undefined" : op.code;
        if (st.id.equals("repeat")) return "i" + src.id;
        if (!path.add(src.id + 100000)) { res.warnings.add("Цикл значений в «" + st.title + "»"); return "0"; }
        try {
            return fill(src, st.expr);
        } finally {
            path.remove(src.id + 100000);
        }
    }

    private String literal(Node n, String key) {
        Type t = n.def();
        Param p = t.param(key);
        String v = n.param(key);
        String type = p != null ? p.type : "text";
        switch (type) {
            case "number": return num(v, p != null ? 0 : 0);
            case "bool": return v.equals("true") ? "true" : "false";
            default: return quote(v);
        }
    }

    private String raw(Node n, String key) {
        Param p = n.def().param(key);
        String v = n.param(key);
        if (p != null && p.options != null) {
            for (String o : p.options) if (o.equals(v)) return v;
            return p.def;
        }
        return "undefined";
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

    public static String varName(String raw) {
        StringBuilder sb = new StringBuilder("v_");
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
            if (!line.startsWith("//") && depth > 0 && false) d = depth;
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
