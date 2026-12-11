package dev.ocl.client.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Граф интерфейса одного экрана: дерево блоков «родитель → дети». Порядок связей = порядок рисования
 * (позже — выше). Чистая Java; хранится как JSON в config/oclclient/ui/&lt;экран&gt;.json.
 */
public final class UiGraph {
    public static final class Node {
        public int id;
        public String type;
        /** Положение блока на холсте редактора (не влияет на вид интерфейса). */
        public double ex, ey;
        public Map<String, String> p = new LinkedHashMap<>();

        public String get(String key) {
            String v = p.get(key);
            if (v != null) return v;
            UiNodeTypes.Prop d = UiNodeTypes.prop(type, key);
            return d == null ? "" : d.def;
        }

        public double num(String key, double def) {
            try { return Double.parseDouble(get(key).trim()); } catch (Exception e) { return def; }
        }

        public boolean bool(String key) {
            String v = get(key).trim();
            return v.equals("1") || v.equalsIgnoreCase("true");
        }

        public UiNodeTypes.Type def() { return UiNodeTypes.get(type); }
    }

    public static final class Link {
        public int parent, child;
        public Link() {}
        public Link(int parent, int child) { this.parent = parent; this.child = child; }
    }

    public String screen = "";
    public int nextId = 1;
    public List<Node> nodes = new ArrayList<>();
    public List<Link> links = new ArrayList<>();

    public UiGraph() {}
    public UiGraph(String screen) { this.screen = screen; }

    public Node node(int id) {
        for (Node n : nodes) if (n.id == id) return n;
        return null;
    }

    public Node root() {
        for (Node n : nodes) if (n.type.equals("screen")) return n;
        return null;
    }

    public Node add(String type, double ex, double ey) {
        Node n = new Node();
        n.id = nextId++;
        n.type = type;
        n.ex = ex;
        n.ey = ey;
        nodes.add(n);
        return n;
    }

    public Node add(String type, double ex, double ey, String... kv) {
        Node n = add(type, ex, ey);
        for (int i = 0; i + 1 < kv.length; i += 2) n.p.put(kv[i], kv[i + 1]);
        return n;
    }

    public void remove(int id) {
        Node n = node(id);
        if (n == null || n.type.equals("screen")) return;     // корень удалить нельзя
        // дети удаляемого блока переходят к его родителю, чтобы ветка не пропадала целиком
        Node par = parentOf(id);
        List<Node> kids = children(id);
        nodes.remove(n);
        links.removeIf(l -> l.parent == id || l.child == id);
        if (par != null) for (Node k : kids) links.add(new Link(par.id, k.id));
    }

    /** Подключить child к parent (у блока один родитель; циклы запрещены). */
    public boolean link(int parent, int child) {
        Node p = node(parent), c = node(child);
        if (p == null || c == null || parent == child) return false;
        if (c.type.equals("screen")) return false;
        if (p.def() == null || !p.def().container) return false;
        if (isAncestor(child, parent)) return false;
        links.removeIf(l -> l.child == child);
        links.add(new Link(parent, child));
        return true;
    }

    public void unlink(int child) { links.removeIf(l -> l.child == child); }

    public Node parentOf(int child) {
        for (Link l : links) if (l.child == child) return node(l.parent);
        return null;
    }

    public List<Node> children(int parent) {
        List<Node> r = new ArrayList<>();
        for (Link l : links) if (l.parent == parent) {
            Node n = node(l.child);
            if (n != null) r.add(n);
        }
        return r;
    }

    /** Блок a — предок (или сам) блока b. */
    public boolean isAncestor(int a, int b) {
        int guard = 0;
        Node cur = node(b);
        while (cur != null && guard++ < 1000) {
            if (cur.id == a) return true;
            cur = parentOf(cur.id);
        }
        return false;
    }

    /** Порядок рисования: родитель, затем дети по порядку. */
    public List<Node> drawOrder() {
        List<Node> out = new ArrayList<>();
        Node r = root();
        if (r != null) walk(r, out, 0);
        return out;
    }

    private void walk(Node n, List<Node> out, int depth) {
        if (depth > 64) return;
        out.add(n);
        for (Node c : children(n.id)) walk(c, out, depth + 1);
    }

    /** Раскладывает блоки на холсте редактора деревом сверху вниз. */
    public void autoLayout() {
        Node r = root();
        if (r == null) return;
        double[] nextX = new double[64];
        place(r, 0, nextX);
        // блоки без родителя (потерянные) — рядом справа
        double lx = 0;
        for (double v : nextX) lx = Math.max(lx, v);
        for (Node n : nodes) {
            if (n != r && parentOf(n.id) == null) { n.ex = lx; n.ey = 0; lx += 150; }
        }
    }

    private double place(Node n, int depth, double[] nextX) {
        if (depth >= nextX.length) return 0;
        List<Node> kids = children(n.id);
        double x;
        if (kids.isEmpty()) {
            x = nextX[depth];
        } else {
            double first = 0, last = 0;
            for (int i = 0; i < kids.size(); i++) {
                double cx = place(kids.get(i), depth + 1, nextX);
                if (i == 0) first = cx;
                last = cx;
            }
            x = (first + last) / 2;
            x = Math.max(x, nextX[depth]);
        }
        n.ex = x;
        n.ey = depth * 74;
        nextX[depth] = x + 150;
        return x;
    }
}
