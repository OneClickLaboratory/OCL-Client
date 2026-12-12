package dev.ocl.client.ui.edit;

import dev.ocl.client.ui.UiGraph;
import dev.ocl.client.ui.UiNodeTypes;
import dev.ocl.client.ui.UiRuntime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Модель визуального редактора интерфейса: выделение, перетаскивание, изменение размера, привязка к направляющим,
 * откат, правила и проверка. Не зависит от Minecraft, чтобы её можно было проверять без игры.
 *
 * Принцип: редактор правит ТОТ ЖЕ граф, который потом читает игра, и показывает результат ТЕМ ЖЕ расчётом раскладки
 * ({@link UiRuntime#layout}). Поэтому любое положение на холсте = положение в игре.
 */
public final class UiEdit {
    // ручки изменения размера по часовой стрелке от левого верхнего угла
    public static final int H_NONE = -1, H_TL = 0, H_T = 1, H_TR = 2, H_R = 3, H_BR = 4, H_B = 5, H_BL = 6, H_L = 7;

    public record Problem(boolean error, int nodeId, String msg) {}
    /** Направляющая при привязке: vertical — линия x=pos от from до to по y; иначе линия y=pos. */
    public record Guide(boolean vertical, int pos, int from, int to) {}
    public record Rect(int x, int y, int w, int h) {
        public int r() { return x + w; }
        public int b() { return y + h; }
    }

    private static final int HISTORY = 100;

    public final UiGraph g;
    private final Supplier<UiRuntime.Layout> relayout;
    public final LinkedHashSet<Integer> sel = new LinkedHashSet<>();
    private final ArrayDeque<Snap> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    public Runnable changed = () -> {};
    /** Шаг сетки в пикселях интерфейса (0 — без сетки) и включена ли привязка к объектам. */
    public int grid = 0;
    public boolean snapObjects = true;
    /** Последнее пояснение, почему действие запрещено (экран показывает его всплывающим сообщением). */
    public String denied = "";

    public UiEdit(UiGraph g, Supplier<UiRuntime.Layout> relayout) {
        this.g = g;
        this.relayout = relayout;
        if (g.root() != null) sel.add(g.root().id);
    }

    // ================================================================== выделение

    public UiGraph.Node primary() {
        for (int id : sel) { UiGraph.Node n = g.node(id); if (n != null) return n; }
        return null;
    }

    public boolean isSelected(UiGraph.Node n) { return n != null && sel.contains(n.id); }

    public void select(UiGraph.Node n, boolean add) {
        if (!add) sel.clear();
        if (n == null) return;
        if (add && !sel.add(n.id)) sel.remove(n.id);
        else sel.add(n.id);
    }

    public void selectOnly(int id) { sel.clear(); if (g.node(id) != null) sel.add(id); }

    /** Выделенные блоки без тех, чей предок тоже выделен (двигаем только верхних: дети поедут вместе с ними). */
    public List<UiGraph.Node> topSelected() {
        List<UiGraph.Node> out = new ArrayList<>();
        for (int id : sel) {
            UiGraph.Node n = g.node(id);
            if (n == null || n.type.equals("screen")) continue;
            boolean covered = false;
            for (UiGraph.Node p = g.parentOf(id); p != null; p = g.parentOf(p.id)) if (sel.contains(p.id)) { covered = true; break; }
            if (!covered) out.add(n);
        }
        return out;
    }

    private void cleanSel() { sel.removeIf(id -> g.node(id) == null); }

    // ================================================================== откат

    /** Снимок графа для отката (глубокая копия). */
    private record Snap(List<UiGraph.Node> nodes, List<UiGraph.Link> links, int nextId) {
        boolean same(Snap o) {
            if (nextId != o.nextId || nodes.size() != o.nodes.size() || links.size() != o.links.size()) return false;
            for (int i = 0; i < nodes.size(); i++) {
                UiGraph.Node a = nodes.get(i), b = o.nodes.get(i);
                if (a.id != b.id || !a.type.equals(b.type) || a.ex != b.ex || a.ey != b.ey || !a.p.equals(b.p)) return false;
            }
            for (int i = 0; i < links.size(); i++) {
                if (links.get(i).parent != o.links.get(i).parent || links.get(i).child != o.links.get(i).child) return false;
            }
            return true;
        }
    }

    private Snap snap() {
        List<UiGraph.Node> ns = new ArrayList<>();
        for (UiGraph.Node n : g.nodes) {
            UiGraph.Node c = new UiGraph.Node();
            c.id = n.id; c.type = n.type; c.ex = n.ex; c.ey = n.ey;
            c.p = new java.util.LinkedHashMap<>(n.p);
            ns.add(c);
        }
        List<UiGraph.Link> ls = new ArrayList<>();
        for (UiGraph.Link l : g.links) ls.add(new UiGraph.Link(l.parent, l.child));
        return new Snap(ns, ls, g.nextId);
    }

    private void restore(Snap s) {
        g.nodes.clear(); g.nodes.addAll(s.nodes());
        g.links.clear(); g.links.addAll(s.links());
        g.nextId = s.nextId();
        cleanSel();
        if (sel.isEmpty() && g.root() != null) sel.add(g.root().id);
    }

    /** Запомнить состояние ДО правки. Вызывается один раз на жест (нажатие мыши, ввод в поле). */
    public void checkpoint() {
        Snap s = snap();
        if (!undo.isEmpty() && undo.peekLast().same(s)) return;
        undo.addLast(s);
        while (undo.size() > HISTORY) undo.pollFirst();
        redo.clear();
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }

    public void undo() {
        if (undo.isEmpty()) return;
        redo.addLast(snap());
        restore(undo.pollLast());
        changed.run();
    }

    public void redo() {
        if (redo.isEmpty()) return;
        undo.addLast(snap());
        restore(redo.pollLast());
        changed.run();
    }

    // ================================================================== правила

    /** Слоты настоящие: их нельзя создать, продублировать или удалить — только двигать, растягивать и красить. */
    public boolean canAdd(String type) {
        if (type.equals("screen") || type.equals("slots")) { denied = "Слоты нельзя создавать: они настоящие и берутся из окна игры"; return false; }
        return UiNodeTypes.get(type) != null;
    }

    public boolean canDelete(UiGraph.Node n) {
        if (n.type.equals("screen")) { denied = "Корень удалить нельзя"; return false; }
        if (n.type.equals("slots")) { denied = "Слоты удалить нельзя: можно скрыть условием или увести, но они остаются в окне"; return false; }
        return true;
    }

    public boolean containsSlots(UiGraph.Node n) {
        if (n.type.equals("slots")) return true;
        for (UiGraph.Node c : g.children(n.id)) if (containsSlots(c)) return true;
        return false;
    }

    /** Свойства, которые у слотов менять нельзя: иначе можно было бы разрезать группу и получить дубли. */
    public boolean isLocked(UiGraph.Node n, String key) {
        return n.type.equals("slots") && (key.equals("group") || key.equals("from") || key.equals("count"));
    }

    // ================================================================== создание, удаление, правка

    private UiRuntime.Item item(int id) { return relayout.get().byNode.get(id); }

    public UiGraph.Node add(String type, int parentId, int absX, int absY) {
        if (!canAdd(type)) return null;
        UiGraph.Node parent = g.node(parentId);
        if (parent == null || parent.def() == null || !parent.def().container) parent = g.root();
        checkpoint();
        UiGraph.Node n = g.add(type, 0, 0);
        g.link(parent.id, n.id);
        n.p.put("name", type + n.id);
        switch (type) {
            case "text" -> n.p.put("text", "Текст");
            case "button" -> { n.p.put("label", "Кнопка"); n.p.put("w", "80"); n.p.put("h", "20"); }
            case "panel" -> { n.p.put("w", "120"); n.p.put("h", "70"); }
            case "image" -> { n.p.put("w", "16"); n.p.put("h", "16"); }
            case "bar" -> { n.p.put("w", "80"); n.p.put("h", "8"); }
            default -> {}
        }
        UiRuntime.Item pi = item(parent.id);
        boolean flow = parent.type.equals("panel") && !parent.get("layout").equals("none");
        if (pi != null && !flow) {
            int pad = parent.type.equals("panel") ? (int) parent.num("pad", 6) : 0;
            n.p.put("x", Integer.toString(absX - pi.x - pad));
            n.p.put("y", Integer.toString(absY - pi.y - pad));
        }
        g.autoLayout();
        selectOnly(n.id);
        changed.run();
        return n;
    }

    public void deleteSelected() {
        List<UiGraph.Node> list = topSelected();
        List<UiGraph.Node> ok = new ArrayList<>();
        for (UiGraph.Node n : list) if (canDelete(n)) ok.add(n);
        if (ok.isEmpty()) return;
        checkpoint();
        for (UiGraph.Node n : ok) g.remove(n.id);
        cleanSel();
        if (sel.isEmpty() && g.root() != null) sel.add(g.root().id);
        changed.run();
    }

    public void duplicateSelected() {
        List<UiGraph.Node> list = topSelected();
        for (UiGraph.Node n : list) if (containsSlots(n)) { denied = "Слоты дублировать нельзя"; return; }
        if (list.isEmpty()) return;
        checkpoint();
        List<Integer> created = new ArrayList<>();
        for (UiGraph.Node n : list) {
            UiGraph.Node par = g.parentOf(n.id);
            if (par == null) continue;
            UiGraph.Node c = cloneTree(n, par.id);
            c.p.put("x", Integer.toString((int) n.num("x", 0) + 8));
            c.p.put("y", Integer.toString((int) n.num("y", 0) + 8));
            created.add(c.id);
        }
        g.autoLayout();
        sel.clear();
        sel.addAll(created);
        changed.run();
    }

    private UiGraph.Node cloneTree(UiGraph.Node src, int parentId) {
        UiGraph.Node c = g.add(src.type, src.ex, src.ey);
        c.p.putAll(src.p);
        if (c.p.containsKey("name")) c.p.put("name", c.p.get("name") + "_copy");
        g.link(parentId, c.id);
        for (UiGraph.Node k : g.children(src.id)) cloneTree(k, c.id);
        return c;
    }

    /** Поменять свойство. Заблокированные свойства (у слотов) не меняются. */
    public boolean set(UiGraph.Node n, String key, String value) {
        if (n == null) return false;
        if (isLocked(n, key)) { denied = "Это свойство слота менять нельзя"; return false; }
        if (value.equals(n.get(key)) && n.p.containsKey(key)) return true;
        checkpoint();
        n.p.put(key, value);
        changed.run();
        return true;
    }

    /** Сменить привязку так, чтобы блок остался на месте. */
    public void setAnchor(UiGraph.Node n, String anchor) {
        keepAbs(n, () -> n.p.put("anchor", anchor), true);
    }

    private void keepAbs(UiGraph.Node n, Runnable change, boolean withCheckpoint) {
        UiRuntime.Item before = item(n.id);
        int bx = before == null ? 0 : before.x, by = before == null ? 0 : before.y;
        if (withCheckpoint) checkpoint();
        change.run();
        UiRuntime.Item after = item(n.id);
        if (after != null && before != null) {
            n.p.put("x", Integer.toString((int) Math.round(n.num("x", 0)) + (bx - after.x)));
            n.p.put("y", Integer.toString((int) Math.round(n.num("y", 0)) + (by - after.y)));
        }
        changed.run();
    }

    /** Заменить всё содержимое готовым набором блоков (шаблоном). Откатывается как обычная правка. */
    public void replaceWith(UiGraph t) {
        checkpoint();
        g.nodes.clear(); g.nodes.addAll(t.nodes);
        g.links.clear(); g.links.addAll(t.links);
        g.nextId = t.nextId;
        sel.clear();
        if (g.root() != null) sel.add(g.root().id);
        changed.run();
    }

    /** Перенести блок в другой контейнер, не сдвигая его на экране. */
    public boolean reparent(UiGraph.Node n, UiGraph.Node newParent) {
        if (n == null || newParent == null) return false;
        if (g.parentOf(n.id) == newParent) return true;
        if (newParent.def() == null || !newParent.def().container || g.isAncestor(n.id, newParent.id)) { denied = "Сюда блок перенести нельзя"; return false; }
        checkpoint();
        UiRuntime.Item before = item(n.id);
        if (!g.link(newParent.id, n.id)) return false;
        UiRuntime.Item after = item(n.id);
        if (before != null && after != null) {
            n.p.put("x", Integer.toString((int) Math.round(n.num("x", 0)) + (before.x - after.x)));
            n.p.put("y", Integer.toString((int) Math.round(n.num("y", 0)) + (before.y - after.y)));
        }
        changed.run();
        return true;
    }

    /** Порядок рисования среди соседей: dir −1 вниз (под остальными), +1 вверх. */
    public void reorder(UiGraph.Node n, int dir) {
        UiGraph.Link mine = null;
        for (UiGraph.Link l : g.links) if (l.child == n.id) mine = l;
        if (mine == null) return;
        int i = g.links.indexOf(mine), j = i + dir;
        while (j >= 0 && j < g.links.size() && g.links.get(j).parent != mine.parent) j += dir;
        if (j < 0 || j >= g.links.size()) return;
        checkpoint();
        java.util.Collections.swap(g.links, i, j);
        changed.run();
    }

    // ================================================================== поиск под курсором

    /** Верхний блок под точкой (точка — в координатах интерфейса). */
    public UiGraph.Node pick(UiRuntime.Layout lay, double x, double y) {
        for (int i = lay.items.size() - 1; i >= 0; i--) {
            UiRuntime.Item it = lay.items.get(i);
            if (it.n.type.equals("screen")) continue;
            if (it.in(x, y)) return it.n;
        }
        return null;
    }

    public List<UiGraph.Node> pickRect(UiRuntime.Layout lay, Rect r) {
        List<UiGraph.Node> out = new ArrayList<>();
        for (UiRuntime.Item it : lay.items) {
            if (it.n.type.equals("screen")) continue;
            if (it.x < r.r() && it.x + it.w > r.x() && it.y < r.b() && it.y + it.h > r.y()) out.add(it.n);
        }
        return out;
    }

    public static Rect rectOf(UiRuntime.Item it) { return new Rect(it.x, it.y, it.w, it.h); }

    /** Ручка размера под точкой; tol — допуск в пикселях интерфейса. */
    public static int handleAt(Rect r, double x, double y, double tol) {
        double[][] pts = {{r.x(), r.y()}, {r.x() + r.w() / 2.0, r.y()}, {r.r(), r.y()}, {r.r(), r.y() + r.h() / 2.0},
                {r.r(), r.b()}, {r.x() + r.w() / 2.0, r.b()}, {r.x(), r.b()}, {r.x(), r.y() + r.h() / 2.0}};
        for (int i = 0; i < 8; i++) if (Math.abs(x - pts[i][0]) <= tol && Math.abs(y - pts[i][1]) <= tol) return i;
        return H_NONE;
    }

    /** Размер можно менять у всего, кроме корня и текста без рамки? Текст тоже можно: получится рамка выравнивания. */
    public boolean resizable(UiGraph.Node n) { return !n.type.equals("screen"); }

    // ================================================================== перетаскивание

    private boolean dragging, resizing;
    private double sx, sy;
    private final Map<Integer, int[]> startOff = new HashMap<>();
    private Rect startRect;
    private int handle = H_NONE;
    private UiGraph.Node resizeNode;
    private boolean moved;
    public final List<Guide> guides = new ArrayList<>();

    public boolean isDragging() { return dragging || resizing; }

    public void beginMove(double vx, double vy) {
        UiRuntime.Layout lay = relayout.get();
        startOff.clear();
        int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE;
        for (UiGraph.Node n : topSelected()) {
            startOff.put(n.id, new int[]{(int) Math.round(n.num("x", 0)), (int) Math.round(n.num("y", 0))});
            UiRuntime.Item it = lay.byNode.get(n.id);
            if (it == null) continue;
            x1 = Math.min(x1, it.x); y1 = Math.min(y1, it.y); x2 = Math.max(x2, it.x + it.w); y2 = Math.max(y2, it.y + it.h);
        }
        if (startOff.isEmpty()) return;
        startRect = new Rect(x1, y1, x2 - x1, y2 - y1);
        sx = vx; sy = vy;
        dragging = true;
        moved = false;
    }

    /** @param free true — привязка выключена (зажат Shift) */
    public void dragMove(double vx, double vy, boolean free) {
        if (!dragging) return;
        int dx = (int) Math.round(vx - sx), dy = (int) Math.round(vy - sy);
        if (!moved && Math.abs(dx) < 2 && Math.abs(dy) < 2) return;
        if (!moved) { moved = true; checkpoint(); }
        guides.clear();
        if (!free) {
            Rect moving = new Rect(startRect.x() + dx, startRect.y() + dy, startRect.w(), startRect.h());
            int[] adj = snap(moving, true, true);
            dx += adj[0]; dy += adj[1];
        }
        for (Map.Entry<Integer, int[]> e : startOff.entrySet()) {
            UiGraph.Node n = g.node(e.getKey());
            if (n == null) continue;
            n.p.put("x", Integer.toString(e.getValue()[0] + dx));
            n.p.put("y", Integer.toString(e.getValue()[1] + dy));
        }
        changed.run();
    }

    public void beginResize(UiGraph.Node n, int h, double vx, double vy) {
        UiRuntime.Item it = item(n.id);
        if (it == null || !resizable(n)) return;
        resizeNode = n;
        handle = h;
        startRect = rectOf(it);
        sx = vx; sy = vy;
        resizing = true;
        moved = false;
    }

    public void dragResize(double vx, double vy, boolean keepRatio, boolean fromCenter, boolean free) {
        if (!resizing || resizeNode == null) return;
        double dx = vx - sx, dy = vy - sy;
        if (!moved && Math.abs(dx) < 2 && Math.abs(dy) < 2) return;
        if (!moved) { moved = true; checkpoint(); }
        guides.clear();
        double l = startRect.x(), t = startRect.y(), r = startRect.r(), b = startRect.b();
        boolean west = handle == H_TL || handle == H_L || handle == H_BL, east = handle == H_TR || handle == H_R || handle == H_BR;
        boolean north = handle == H_TL || handle == H_T || handle == H_TR, south = handle == H_BL || handle == H_B || handle == H_BR;
        if (west) l += dx; if (east) r += dx; if (north) t += dy; if (south) b += dy;
        if (fromCenter) {
            if (west) r = startRect.r() - dx; if (east) l = startRect.x() - dx;
            if (north) b = startRect.b() - dy; if (south) t = startRect.y() - dy;
        }
        if (keepRatio && startRect.h() > 0) {
            double ratio = (double) startRect.w() / startRect.h();
            double w = r - l, h = b - t;
            if (Math.abs(w / ratio) > Math.abs(h)) { double nh = w / ratio; if (north) t = b - nh; else b = t + nh; }
            else { double nw = h * ratio; if (west) l = r - nw; else r = l + nw; }
        }
        if (!free) {
            // привязываем двигающиеся края к соседям
            Rect cur = new Rect((int) Math.round(l), (int) Math.round(t), (int) Math.round(r - l), (int) Math.round(b - t));
            int[] adj = snapEdges(cur, west, east, north, south);
            if (west) l += adj[0]; if (east) r += adj[0]; if (north) t += adj[1]; if (south) b += adj[1];
        }
        int nx = (int) Math.round(Math.min(l, r)), ny = (int) Math.round(Math.min(t, b));
        int nw = Math.max(1, (int) Math.round(Math.abs(r - l))), nh = Math.max(1, (int) Math.round(Math.abs(b - t)));
        applyRect(resizeNode, nx, ny, nw, nh);
    }

    public void endDrag() {
        dragging = false;
        resizing = false;
        resizeNode = null;
        handle = H_NONE;
        guides.clear();
        startOff.clear();
    }

    /** Поставить блок в нужный прямоугольник на экране: меняем размер, затем поправляем смещение до нужной точки. */
    private void applyRect(UiGraph.Node n, int nx, int ny, int nw, int nh) {
        if (n.type.equals("slots")) {
            // слоты растягиваются ячейками: ширина задаёт число колонок, размер ячейки меняется в свойствах
            int cell = Math.max(1, (int) n.num("size", 18) + Math.max(0, (int) n.num("gap", 0)));
            n.p.put("cols", Integer.toString(Math.max(1, (int) Math.round((double) nw / cell))));
        } else {
            n.p.put("w", Integer.toString(nw));
            n.p.put("h", Integer.toString(nh));
        }
        UiRuntime.Item it = item(n.id);
        if (it != null) {
            n.p.put("x", Integer.toString((int) Math.round(n.num("x", 0)) + (nx - it.x)));
            n.p.put("y", Integer.toString((int) Math.round(n.num("y", 0)) + (ny - it.y)));
        }
        changed.run();
    }

    // ================================================================== привязка

    private static final int THR = 4;

    private List<Rect> targets() {
        UiRuntime.Layout lay = relayout.get();
        Set<Integer> skip = new HashSet<>();
        for (int id : sel) collect(id, skip);
        List<Rect> out = new ArrayList<>();
        for (UiRuntime.Item it : lay.items) {
            if (skip.contains(it.n.id) || it.w <= 0 || it.h <= 0) continue;
            out.add(rectOf(it));
        }
        return out;
    }

    private void collect(int id, Set<Integer> out) {
        if (!out.add(id)) return;
        for (UiGraph.Node c : g.children(id)) collect(c.id, out);
    }

    /** Поправка для перемещения: [dx, dy]. */
    private int[] snap(Rect moving, boolean doX, boolean doY) {
        List<Rect> ts = targets();
        int[] r = {0, 0};
        double bestX = THR + 1, bestY = THR + 1;
        int gx = 0, gy = 0;
        int[] mx = {moving.x(), moving.x() + moving.w() / 2, moving.r()};
        int[] my = {moving.y(), moving.y() + moving.h() / 2, moving.b()};
        for (Rect t : ts) {
            int[] tx = {t.x(), t.x() + t.w() / 2, t.r()};
            int[] ty = {t.y(), t.y() + t.h() / 2, t.b()};
            for (int a : mx) for (int b : tx) if (Math.abs(b - a) < bestX) { bestX = Math.abs(b - a); r[0] = b - a; gx = b; }
            for (int a : my) for (int b : ty) if (Math.abs(b - a) < bestY) { bestY = Math.abs(b - a); r[1] = b - a; gy = b; }
        }
        if (!snapObjects) { r[0] = 0; r[1] = 0; bestX = bestY = THR + 1; }
        if (bestX > THR) { r[0] = 0; if (grid > 0) r[0] = Math.round((float) moving.x() / grid) * grid - moving.x(); } else guides.add(new Guide(true, gx, 0, 100000));
        if (bestY > THR) { r[1] = 0; if (grid > 0) r[1] = Math.round((float) moving.y() / grid) * grid - moving.y(); } else guides.add(new Guide(false, gy, 0, 100000));
        if (!doX) r[0] = 0;
        if (!doY) r[1] = 0;
        return r;
    }

    /** Поправка для изменения размера: привязываем только те края, которые двигаются. */
    private int[] snapEdges(Rect cur, boolean west, boolean east, boolean north, boolean south) {
        int[] r = {0, 0};
        if (!snapObjects && grid <= 0) return r;
        List<Rect> ts = targets();
        double bx = THR + 1, by = THR + 1;
        int gx = 0, gy = 0;
        for (Rect t : ts) {
            int[] tx = {t.x(), t.x() + t.w() / 2, t.r()};
            int[] ty = {t.y(), t.y() + t.h() / 2, t.b()};
            if (snapObjects) {
                if (west) for (int b : tx) if (Math.abs(b - cur.x()) < bx) { bx = Math.abs(b - cur.x()); r[0] = b - cur.x(); gx = b; }
                if (east) for (int b : tx) if (Math.abs(b - cur.r()) < bx) { bx = Math.abs(b - cur.r()); r[0] = b - cur.r(); gx = b; }
                if (north) for (int b : ty) if (Math.abs(b - cur.y()) < by) { by = Math.abs(b - cur.y()); r[1] = b - cur.y(); gy = b; }
                if (south) for (int b : ty) if (Math.abs(b - cur.b()) < by) { by = Math.abs(b - cur.b()); r[1] = b - cur.b(); gy = b; }
            }
        }
        if (bx <= THR) guides.add(new Guide(true, gx, 0, 100000)); else r[0] = 0;
        if (by <= THR) guides.add(new Guide(false, gy, 0, 100000)); else r[1] = 0;
        if (r[0] == 0 && grid > 0) {
            int edge = west ? cur.x() : east ? cur.r() : 0;
            if (west || east) r[0] = Math.round((float) edge / grid) * grid - edge;
        }
        if (r[1] == 0 && grid > 0) {
            int edge = north ? cur.y() : south ? cur.b() : 0;
            if (north || south) r[1] = Math.round((float) edge / grid) * grid - edge;
        }
        return r;
    }

    // ================================================================== клавиши и выравнивание

    public void nudge(int dx, int dy) {
        List<UiGraph.Node> list = topSelected();
        if (list.isEmpty()) return;
        checkpoint();
        for (UiGraph.Node n : list) {
            n.p.put("x", Integer.toString((int) Math.round(n.num("x", 0)) + dx));
            n.p.put("y", Integer.toString((int) Math.round(n.num("y", 0)) + dy));
        }
        changed.run();
    }

    /** mode: 0 слева, 1 по центру, 2 справа, 3 сверху, 4 посередине, 5 снизу. Один блок выравнивается по родителю. */
    public void align(int mode) {
        List<UiGraph.Node> list = topSelected();
        if (list.isEmpty()) return;
        UiRuntime.Layout lay = relayout.get();
        Rect box;
        if (list.size() == 1) {
            UiGraph.Node par = g.parentOf(list.get(0).id);
            UiRuntime.Item pi = par == null ? null : lay.byNode.get(par.id);
            if (pi == null) return;
            int pad = par.type.equals("panel") ? (int) par.num("pad", 6) : 0;
            box = new Rect(pi.x + pad, pi.y + pad, pi.w - 2 * pad, pi.h - 2 * pad);
        } else {
            int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE;
            for (UiGraph.Node n : list) {
                UiRuntime.Item it = lay.byNode.get(n.id);
                if (it == null) continue;
                x1 = Math.min(x1, it.x); y1 = Math.min(y1, it.y); x2 = Math.max(x2, it.x + it.w); y2 = Math.max(y2, it.y + it.h);
            }
            box = new Rect(x1, y1, x2 - x1, y2 - y1);
        }
        checkpoint();
        for (UiGraph.Node n : list) {
            UiRuntime.Item it = lay.byNode.get(n.id);
            if (it == null) continue;
            int dx = 0, dy = 0;
            switch (mode) {
                case 0 -> dx = box.x() - it.x;
                case 1 -> dx = box.x() + (box.w() - it.w) / 2 - it.x;
                case 2 -> dx = box.r() - it.w - it.x;
                case 3 -> dy = box.y() - it.y;
                case 4 -> dy = box.y() + (box.h() - it.h) / 2 - it.y;
                default -> dy = box.b() - it.h - it.y;
            }
            n.p.put("x", Integer.toString((int) Math.round(n.num("x", 0)) + dx));
            n.p.put("y", Integer.toString((int) Math.round(n.num("y", 0)) + dy));
        }
        changed.run();
    }

    // ================================================================== проверка

    /** Проверка: каждый настоящий слот окна должен быть показан, на экране и ни с чем не перекрываться. */
    public List<Problem> validate(Map<String, Integer> counts, int sw, int sh) {
        List<Problem> out = new ArrayList<>();
        UiRuntime.Layout lay = relayout.get();
        List<UiSlotPlan.Cell> cells = UiSlotPlan.cells(lay);
        Map<String, Integer> shown = new HashMap<>();
        for (UiSlotPlan.Cell c : cells) shown.merge(c.group(), 1, Integer::sum);
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            int need = e.getValue(), got = shown.getOrDefault(e.getKey(), 0);
            if (need > 0 && got < need) {
                int id = -1;
                for (UiGraph.Node n : g.nodes) if (n.type.equals("slots") && n.get("group").equals(e.getKey())) id = n.id;
                out.add(new Problem(true, id, "Группа «" + e.getKey() + "»: показано " + got + " из " + need + " слотов (скрыты условием или удалены из раскладки)"));
            }
        }
        for (UiSlotPlan.Cell c : cells) {
            if (c.cellX() < 0 || c.cellY() < 0 || c.cellX() + c.size() > sw || c.cellY() + c.size() > sh) {
                out.add(new Problem(true, c.nodeId(), "Слоты «" + c.group() + "» выходят за экран: до них не добраться"));
                break;
            }
        }
        outer:
        for (int i = 0; i < cells.size(); i++) {
            UiSlotPlan.Cell a = cells.get(i);
            for (int j = i + 1; j < cells.size(); j++) {
                UiSlotPlan.Cell b = cells.get(j);
                if (a.cellX() < b.cellX() + b.size() && a.cellX() + a.size() > b.cellX() && a.cellY() < b.cellY() + b.size() && a.cellY() + a.size() > b.cellY()) {
                    out.add(new Problem(true, a.nodeId(), "Слоты «" + a.group() + "» и «" + b.group() + "» перекрываются"));
                    break outer;
                }
            }
        }
        for (UiRuntime.Item it : lay.items) {
            if (!it.n.type.equals("button")) continue;
            for (UiSlotPlan.Cell c : cells) {
                if (it.x < c.cellX() + c.size() && it.x + it.w > c.cellX() && it.y < c.cellY() + c.size() && it.y + it.h > c.cellY()) {
                    out.add(new Problem(false, it.n.id, "Кнопка «" + it.n.get("label") + "» лежит поверх слота — клики по слоту не пройдут"));
                    break;
                }
            }
        }
        Map<String, Integer> names = new HashMap<>();
        for (UiGraph.Node n : g.nodes) {
            String nm = n.p.getOrDefault("name", "").trim();
            if (!nm.isEmpty() && names.merge(nm, 1, Integer::sum) == 2) out.add(new Problem(false, n.id, "Имя «" + nm + "» повторяется: события графа не отличат блоки"));
        }
        return out;
    }
}
