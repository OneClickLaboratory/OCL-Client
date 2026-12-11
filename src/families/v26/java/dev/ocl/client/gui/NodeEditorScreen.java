package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;

import dev.ocl.client.script.ScriptManager;
import dev.ocl.client.script.nodes.NodeGraph;
import dev.ocl.client.script.nodes.NodeGraph.Link;
import dev.ocl.client.script.nodes.NodeGraph.Node;
import dev.ocl.client.script.nodes.NodeGraph.Script;
import dev.ocl.client.script.nodes.NodeGraph.Var;
import dev.ocl.client.script.nodes.NodeGraphIO;
import dev.ocl.client.script.nodes.NodeTypes;
import dev.ocl.client.script.nodes.NodeTypes.Param;
import dev.ocl.client.script.nodes.NodeTypes.Port;
import dev.ocl.client.script.nodes.NodeTypes.Type;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.GLFW;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Редактор нод: блоки соединяются проводами, на сохранении превращаются в обычный .js-скрипт.
 * Белые ромбики — порядок выполнения, цветные кружки — значения.
 *
 * Блоки добавляются правой кнопкой по пустому месту холста (группы + поиск).
 * Слева — скрипты внутри модуля (отдельные холсты) и переменные модуля.
 */
public class NodeEditorScreen extends OclScreen {
    private static final int TOP = 30, PALETTE = 176, NODE_W = 172, ROW = 14, HEAD = 16;
    private static final int MENU_W = 150, FLY_W = 214, ITEM_H = 13;

    private final Screen parent;
    private NodeGraph graph = new NodeGraph();
    private String base;
    private boolean dirty, closeArmed, showCode;
    private int curScript = 1;
    private final Map<Integer, double[]> pans = new HashMap<>();
    private double panX = 20, panY = 20;
    /** Масштаб холста (колесо мыши). Центр масштабирования — курсор. */
    private double zoom = 1.0;
    private static final double ZMIN = 0.35, ZMAX = 2.0;
    private static final int CX0 = PALETTE + 16, CY0 = TOP + 6;
    // видимая часть холста в координатах без масштаба: по ней отсекаются невидимые блоки и провода
    private int viewX0, viewY0, viewX1, viewY1;
    /** Упрощённая отрисовка при сильном отдалении: без полей, подписей и сетки — иначе кадр рисуется слишком долго. */
    private boolean lod;
    private static final double LOD_ZOOM = 0.7;
    /** Блоки текущего скрипта по id: нужны, чтобы за O(1) найти конец провода (раньше порты каждого блока заново собирались в карту каждый кадр). */
    private final Map<Integer, Node> nodeById = new HashMap<>();
    /** Раскладка блока зависит только от его типа, поэтому считается один раз и больше не пересоздаётся каждый кадр. */
    private final Map<Type, Layout> layouts = new IdentityHashMap<>();
    private final Set<String> linkedIn = new HashSet<>();
    private double paletteScroll, sideContentH;
    private Node selected;
    private String hint = "";
    private int delScriptArm = -1, armedPrev = -1;

    // перетаскивание
    private Node dragNode;
    private double dragDx, dragDy;
    private boolean panning;
    private Node wireNode;
    private Port wirePort;
    private boolean wireFromOutput;
    private double wireX, wireY;

    // правка текста: поле блока, имя графа или произвольная строка (скрипт, переменная)
    private Node editNode;
    private Param editParam;
    private String editBuf = "";
    private boolean editName;
    private String editKey;
    private Consumer<String> editApply;
    private int editMax = 120;

    private boolean openList;
    private NodeGraph.Result codeResult;

    // меню добавления блока (ПКМ по холсту)
    private boolean menuOpen;
    private int menuX, menuY;
    private double menuWx, menuWy, menuScroll;
    private String menuQuery = "", menuCat;
    private int[] menuBox1, menuBox2;

    // выпадающий список (выбор переменной / функции, меню блока)
    private List<String> dropLabels;
    private List<Runnable> dropActs;
    private int dropX, dropY, dropW;

    private record Btn(int x, int y, int w, int h, Runnable left, Runnable right) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private record PortHit(Node node, Port port, boolean output, int x, int y) {}
    private record FieldHit(Node node, Param param, int x, int y, int w) {}
    private record NodeHit(Node node, int x, int y, int w, int h) {}
    private record Entry(String title, String cat, String type, Map<String, String> preset, String search) {}

    private final List<Btn> btns = new ArrayList<>(), palette = new ArrayList<>(), menuHits = new ArrayList<>(), dropHits = new ArrayList<>();
    private final List<PortHit> ports = new ArrayList<>();
    private final List<FieldHit> fields = new ArrayList<>();
    private final List<NodeHit> nodeHits = new ArrayList<>();
    private final List<int[]> closeBoxes = new ArrayList<>();
    private final List<Node> closeNodes = new ArrayList<>();

    public NodeEditorScreen(Screen parent, String initial) {
        super(Component.literal("Редактор нод"));
        this.parent = parent;
        if (initial != null) load(initial);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { Mc26.setScreen(parent); }

    // ---------------- файлы ----------------
    private void load(String name) {
        NodeGraph g = NodeGraphIO.load(name);
        if (g == null) { Toasts.push("Не удалось открыть " + name); return; }
        graph = g;
        base = name;
        dirty = false;
        resetView();
        changed(false);
    }

    private void resetView() {
        selected = null;
        pans.clear();
        curScript = graph.scripts.get(0).id;
        panX = 20;
        panY = 20;
        zoom = 1.0;
        menuOpen = false;
        dropLabels = null;
        cancelEdit();
    }

    private void save() {
        String b = base != null ? base : NodeGraphIO.fileName(graph.name);
        // не затираем чужой файл, если имя уже занято другим графом
        if (base == null && NodeGraphIO.list().contains(b)) {
            int n = 2;
            while (NodeGraphIO.list().contains(b + "_" + n)) n++;
            b = b + "_" + n;
        }
        try {
            List<String> warn = NodeGraphIO.save(graph, b);
            base = b;
            dirty = false;
            closeArmed = false;
            ScriptManager.scan(false);
            Toasts.push(warn.isEmpty() ? "Сохранено: " + b + ".js" : "Сохранено, но есть замечания (" + warn.size() + ")");
        } catch (Exception e) {
            Toasts.push("Не удалось сохранить: " + e.getMessage());
        }
    }

    private void fresh() {
        if (dirty) { Toasts.push("Сначала сохрани (Ctrl+S)"); return; }
        graph = new NodeGraph();
        base = null;
        resetView();
        changed(false);
    }

    private void changed(boolean markDirty) {
        if (markDirty) { dirty = true; closeArmed = false; }
        codeResult = graph.generate();
    }

    // ---------------- скрипты и переменные ----------------
    private void switchScript(int id) {
        if (id == curScript || graph.script(id) == null) return;
        pans.put(curScript, new double[]{panX, panY});
        curScript = id;
        double[] p = pans.getOrDefault(id, new double[]{20, 20});
        panX = p[0];
        panY = p[1];
        selected = null;
        wireNode = null;
        dragNode = null;
    }

    private void addScript() {
        Script s = graph.addScript(graph.freshScriptName());
        switchScript(s.id);
        changed(true);
        renameScript(s);
        editBuf = "";
    }

    private void renameScript(Script s) {
        startEdit("script:" + s.id, s.name, 40, nm -> {
            if (nm.isBlank()) return;
            s.name = nm.strip();
            changed(true);
        });
    }

    private void deleteScript(Script s) {
        if (graph.scripts.size() <= 1) { Toasts.push("Нельзя удалить последний скрипт"); return; }
        int cnt = graph.nodeCount(s.id);
        if (cnt > 0 && armedPrev != s.id) {
            delScriptArm = s.id;
            Toasts.push("В «" + s.name + "» блоков: " + cnt + ". Нажми × ещё раз, чтобы удалить");
            return;
        }
        boolean was = s.id == curScript;
        graph.removeScript(s.id);
        pans.remove(s.id);
        if (was) { curScript = -1; switchScript(graph.scripts.get(0).id); }
        changed(true);
    }

    private void addVariable() {
        Var v = graph.addVar(graph.freshVarName(), "number");
        changed(true);
        renameVar(v);
        editBuf = "";
    }

    private void renameVar(Var v) {
        String old = v.name;
        startEdit("vn:" + old, old, 40, nm -> {
            if (nm.isBlank() || nm.strip().equals(old)) return;
            if (graph.renameVar(old, nm)) changed(true);
            else Toasts.push("Такое имя уже занято");
        });
    }

    private void deleteVar(Var v) {
        int used = 0;
        for (Node n : graph.nodes) {
            Type t = n.def();
            if (t == null) continue;
            for (Param p : t.params) if (p.type.equals("var") && n.param(p.id).strip().equals(v.name)) used++;
        }
        if (used > 0) { Toasts.push("«" + v.name + "» используется в блоках: " + used + ". Сначала убери их"); return; }
        graph.removeVar(v.name);
        changed(true);
    }

    private void cycleVarType(Var v, boolean back) {
        List<String> types = Arrays.asList(NodeGraph.VAR_TYPES);
        int i = types.indexOf(v.type);
        i = (i + (back ? types.size() - 1 : 1) + types.size()) % types.size();
        v.type = types.get(i);
        v.init = NodeGraph.defaultInit(v.type);
        changed(true);
    }

    private void editVarInit(Var v) {
        switch (v.type) {
            case "bool":
                v.init = v.init.strip().equals("true") ? "false" : "true";
                changed(true);
                break;
            case "list":
            case "map":
                break;
            default:
                startEdit("vi:" + v.name, v.init, 60, s -> { v.init = s; changed(true); });
        }
    }

    // ---------------- правка текста ----------------
    private boolean editing() { return editParam != null || editName || editApply != null; }

    private void startEdit(String key, String initial, int max, Consumer<String> apply) {
        cancelEdit();
        editKey = key;
        editBuf = initial;
        editMax = max;
        editApply = apply;
    }

    private void cancelEdit() {
        editParam = null;
        editName = false;
        editNode = null;
        editKey = null;
        editApply = null;
    }

    private void commitEdit() {
        if (editApply != null) {
            Consumer<String> a = editApply;
            String s = editBuf;
            editApply = null;
            editKey = null;
            a.accept(s);
            return;
        }
        if (editName) {
            graph.name = editBuf.isBlank() ? graph.name : editBuf.strip();
            changed(true);
        } else if (editParam != null && editNode != null) {
            String v = editParam.type.equals("var") || editParam.type.equals("fn") ? editBuf.strip() : editBuf;
            editNode.params.put(editParam.id, v);
            graph.syncVars();
            changed(true);
        }
        editName = false;
        editParam = null;
        editNode = null;
    }

    private boolean editingKey(String key) { return editApply != null && key.equals(editKey); }

    private String caret() { return System.currentTimeMillis() / 500 % 2 == 0 ? "|" : ""; }

    // ---------------- ввод ----------------
    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent oclChar) { char c = (char) oclChar.codepoint(); int mods = 0;
        if (menuOpen) {
            if (c >= 32 && c != 127 && menuQuery.length() < 40) { menuQuery += c; menuScroll = 0; }
            return true;
        }
        if (editing() && c >= 32 && c != 127) {
            if (editBuf.length() < editMax) editBuf += c;
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int key = oclKey.key(); int scan = 0; int mods = oclKey.modifiers();
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (menuOpen) {
            if (key == GLFW.GLFW_KEY_ESCAPE) menuOpen = false;
            else if (key == GLFW.GLFW_KEY_BACKSPACE && !menuQuery.isEmpty()) { menuQuery = menuQuery.substring(0, menuQuery.length() - 1); menuScroll = 0; }
            else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                List<Entry> list = !menuQuery.isBlank() ? entries(null, menuQuery) : menuCat != null ? entries(menuCat, "") : List.of();
                if (!list.isEmpty()) pick(list.get(0));
            }
            return true;
        }
        if (dropLabels != null && key == GLFW.GLFW_KEY_ESCAPE) { dropLabels = null; return true; }
        if (editing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { commitEdit(); return true; }
            if (key == GLFW.GLFW_KEY_ESCAPE) { cancelEdit(); return true; }
            if (key == GLFW.GLFW_KEY_BACKSPACE && !editBuf.isEmpty()) { editBuf = editBuf.substring(0, editBuf.length() - 1); return true; }
            if (ctrl && key == GLFW.GLFW_KEY_V) {
                String cb = minecraft.keyboardHandler.getClipboard();
                if (cb != null) {
                    String s = editBuf + cb.replace("\r", "").replace('\n', ' ');
                    editBuf = s.substring(0, Math.min(editMax, s.length()));
                }
                return true;
            }
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_S) { save(); return true; }
        if (ctrl && key == GLFW.GLFW_KEY_D && selected != null) { duplicate(selected); return true; }
        if (key == GLFW.GLFW_KEY_DELETE && selected != null) { removeNode(selected); return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (openList) { openList = false; return true; }
            if (dirty && !closeArmed) { closeArmed = true; Toasts.push("Есть несохранённые изменения. Esc ещё раз — выйти без сохранения"); return true; }
            onClose();
            return true;
        }
        return super.keyPressed(oclKey);
    }

    private void removeNode(Node n) {
        graph.remove(n);
        if (selected == n) selected = null;
        changed(true);
    }

    private void duplicate(Node n) {
        Node c = graph.duplicate(n);
        if (c != null) { selected = c; changed(true); }
    }

    /** Экран → координаты холста без масштаба (в них хранятся попадания по блокам, портам и полям). */
    private double zx(double sx) { return CX0 + (sx - CX0) / zoom; }
    private double zy(double sy) { return CY0 + (sy - CY0) / zoom; }
    /** Координаты холста без масштаба → экран. */
    private int toSx(double ux) { return (int) Math.round(CX0 + (ux - CX0) * zoom); }
    private int toSy(double uy) { return (int) Math.round(CY0 + (uy - CY0) * zoom); }
    /** Радиус попадания по порту: на экране не меньше базового даже при уменьшении. */
    private double portR(double base) { return Math.max(base, base / zoom); }

    private Node nodeAt(double mx, double my) {
        for (int i = nodeHits.size() - 1; i >= 0; i--) {
            NodeHit h = nodeHits.get(i);
            if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) return h.node;
        }
        return null;
    }

    private boolean onCanvas(double mx, double my) {
        int right = showCode ? width - codeW() : width;
        return mx >= PALETTE + 10 && mx < right - 6 && my >= TOP + 6 && my < height - 8;
    }

    private int codeW() { return Math.min(300, width / 3); }

    private static boolean in(double mx, double my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private boolean inMenu(double mx, double my) {
        return (menuBox1 != null && in(mx, my, menuBox1[0], menuBox1[1], menuBox1[2], menuBox1[3]))
                || (menuBox2 != null && in(mx, my, menuBox2[0], menuBox2[1], menuBox2[2], menuBox2[3]));
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        armedPrev = delScriptArm;
        delScriptArm = -1;
        if (editing()) commitEdit();

        if (dropLabels != null) {
            for (Btn b : dropHits) if (b.in(mx, my)) { dropLabels = null; b.left.run(); return true; }
            dropLabels = null;
            return true;
        }
        if (menuOpen) {
            for (Btn b : menuHits) if (b.in(mx, my)) { b.left.run(); return true; }
            if (inMenu(mx, my)) return true;
            menuOpen = false;
            if (button != 1) return true;
        }
        if (openList) {
            for (Btn b : btns) if (b.in(mx, my)) { b.left.run(); return true; }
            openList = false;
            return true;
        }
        for (Btn b : btns) if (b.in(mx, my)) { if (button == 1 && b.right != null) b.right.run(); else b.left.run(); return true; }
        for (Btn b : palette) if (b.in(mx, my)) {
            if (button == 1) { if (b.right != null) b.right.run(); } else b.left.run();
            return true;
        }
        if (!onCanvas(mx, my)) return super.mouseClicked(oclClick, oclDbl);
        // дальше работаем в координатах холста без масштаба; меню, которые открываются у курсора, — в экранных
        final double smx = mx, smy = my;
        mx = zx(smx);
        my = zy(smy);

        // удалить блок крестиком
        for (int i = 0; i < closeBoxes.size(); i++) {
            int[] c = closeBoxes.get(i);
            if (mx >= c[0] && mx < c[0] + 10 && my >= c[1] && my < c[1] + 10) {
                removeNode(closeNodes.get(i));
                return true;
            }
        }
        // порты
        for (int i = ports.size() - 1; i >= 0; i--) {
            PortHit p = ports.get(i);
            if (Math.abs(mx - p.x) <= portR(6) && Math.abs(my - p.y) <= portR(6)) {
                if (button == 1) {
                    graph.links.removeIf(l -> p.output ? (l.from == p.node.id && l.fromPort.equals(p.port.id)) : (l.to == p.node.id && l.toPort.equals(p.port.id)));
                    changed(true);
                    return true;
                }
                if (p.output) {
                    wireNode = p.node; wirePort = p.port; wireFromOutput = true;
                } else {
                    // взять провод за конец входа и перенести
                    Link l = graph.linkInto(p.node.id, p.port.id);
                    if (l != null) {
                        Node src = graph.node(l.from);
                        graph.links.remove(l);
                        wireNode = src; wirePort = src.def().outPort(l.fromPort); wireFromOutput = true;
                        changed(true);
                    } else { wireNode = p.node; wirePort = p.port; wireFromOutput = false; }
                }
                wireX = mx; wireY = my;
                return true;
            }
        }
        // поля
        for (int i = fields.size() - 1; i >= 0; i--) {
            FieldHit f = fields.get(i);
            if (mx >= f.x && mx < f.x + f.w && my >= f.y && my < f.y + ROW - 1) {
                selected = f.node;
                bringToFront(f.node);
                clickField(f, button);
                return true;
            }
        }
        Node n = nodeAt(mx, my);
        if (n != null) {
            selected = n;
            bringToFront(n);
            if (button == 1) { openNodeMenu(n, (int) smx, (int) smy); return true; }
            dragNode = n;
            dragDx = mx - (n.x + panX);
            dragDy = my - (n.y + panY);
            return true;
        }
        if (button == 1) {
            // ПКМ по пустому месту: меню добавления блока
            selected = null;
            menuOpen = true;
            menuX = (int) smx;
            menuY = (int) smy;
            menuWx = mx - panX;
            menuWy = my - panY;
            menuQuery = "";
            menuCat = null;
            menuScroll = 0;
            return true;
        }
        selected = null;
        panning = true;
        return true;
    }

    private void bringToFront(Node n) {
        if (graph.nodes.get(graph.nodes.size() - 1) != n) { graph.nodes.remove(n); graph.nodes.add(n); }
    }

    private void clickField(FieldHit f, int button) {
        Param p = f.param;
        String cur = f.node.param(p.id);
        switch (p.type) {
            case "enum": {
                int idx = Arrays.asList(p.options).indexOf(cur);
                idx = (idx + (button == 1 ? p.options.length - 1 : 1) + p.options.length) % p.options.length;
                f.node.params.put(p.id, p.options[idx]);
                changed(true);
                break;
            }
            case "bool":
                f.node.params.put(p.id, cur.equals("true") ? "false" : "true");
                changed(true);
                break;
            case "var":
                openVarPicker(f, cur);
                break;
            case "fn":
                openFnPicker(f, cur);
                break;
            default:
                editNode = f.node;
                editParam = p;
                editBuf = cur;
                editMax = p.type.equals("code") ? 400 : 120;
        }
    }

    private void openVarPicker(FieldHit f, String cur) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (Var v : graph.vars) {
            String name = v.name;
            labels.add((name.equals(cur) ? "● " : "") + name + "  (" + NodeGraph.varTypeLabel(v.type) + ")");
            acts.add(() -> { f.node.params.put(f.param.id, name); changed(true); });
        }
        labels.add("+ новая переменная…");
        acts.add(() -> {
            editNode = f.node;
            editParam = f.param;
            editBuf = "";
            editMax = 40;
        });
        openDrop(toSx(f.x), toSy(f.y + ROW), Math.max(f.w, 150), labels, acts);
    }

    private void openFnPicker(FieldHit f, String cur) {
        List<String> names = graph.functionNames();
        if (names.isEmpty()) { Toasts.push("Функций нет: добавь блок «Функция (определение)» (ПКМ → Функции)"); return; }
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (String name : names) {
            labels.add((name.equals(cur) ? "● " : "") + name);
            acts.add(() -> { f.node.params.put(f.param.id, name); changed(true); });
        }
        openDrop(toSx(f.x), toSy(f.y + ROW), Math.max(f.w, 130), labels, acts);
    }

    private void openNodeMenu(Node n, int x, int y) {
        List<String> labels = new ArrayList<>(List.of("Дублировать  Ctrl+D", "Отключить все провода", "Удалить  Del"));
        List<Runnable> acts = new ArrayList<>(List.of(
                () -> duplicate(n),
                () -> { graph.links.removeIf(l -> l.from == n.id || l.to == n.id); changed(true); },
                () -> removeNode(n)));
        openDrop(x, y, 150, labels, acts);
    }

    private void openDrop(int x, int y, int w, List<String> labels, List<Runnable> acts) {
        dropX = x;
        dropY = y;
        dropW = w;
        dropLabels = labels;
        dropActs = acts;
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent oclClick, double oclDx, double oclDy) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button(); double dx = oclDx; double dy = oclDy;
        if (dragNode != null) {
            dragNode.x = zx(mx) - dragDx - panX;
            dragNode.y = zy(my) - dragDy - panY;
            dirty = true;
            return true;
        }
        if (panning) { panX += dx / zoom; panY += dy / zoom; return true; }
        if (wireNode != null) { wireX = zx(mx); wireY = zy(my); return true; }
        return super.mouseDragged(oclClick, oclDx, oclDy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (wireNode != null) {
            double ux = zx(mx), uy = zy(my);
            for (int i = ports.size() - 1; i >= 0; i--) {
                PortHit p = ports.get(i);
                if (p.node == wireNode || Math.abs(ux - p.x) > portR(8) || Math.abs(uy - p.y) > portR(8)) continue;
                if (wireFromOutput && !p.output) {
                    if (graph.connect(wireNode.id, wirePort.id, p.node.id, p.port.id)) { changed(true); hint = ""; }
                    else hint = refuse(wireNode, wirePort, p.node, p.port);
                } else if (!wireFromOutput && p.output) {
                    if (graph.connect(p.node.id, p.port.id, wireNode.id, wirePort.id)) { changed(true); hint = ""; }
                    else hint = refuse(p.node, p.port, wireNode, wirePort);
                }
                break;
            }
        }
        wireNode = null;
        dragNode = null;
        panning = false;
        return super.mouseReleased(oclClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (menuOpen) { menuScroll = Math.max(0, menuScroll - v); return true; }
        if (dropLabels != null) return true;
        if (mx < PALETTE + 8) { paletteScroll = Math.max(0, paletteScroll - v * 20); return true; }
        // Shift + колесо — сдвиг вбок, Ctrl + колесо — вверх/вниз, просто колесо — масштаб вокруг курсора
        if (Compat.shiftDown()) { panX += v * 24 / zoom; return true; }
        if (Compat.ctrlDown()) { panY += v * 24 / zoom; return true; }
        if (!onCanvas(mx, my)) return true;
        double z0 = zoom, z1 = Math.max(ZMIN, Math.min(ZMAX, z0 * Math.pow(1.1, v)));
        if (z1 == z0) return true;
        double ux0 = zx(mx), uy0 = zy(my);
        zoom = z1;
        panX += zx(mx) - ux0;
        panY += zy(my) - uy0;
        return true;
    }

    // ---------------- меню добавления блока ----------------
    /** Блоки группы (cat == null — все) с учётом поиска. Переменные и функции графа идут первыми в своих группах. */
    private List<Entry> entries(String cat, String query) {
        String[] toks = query.toLowerCase(Locale.ROOT).strip().isEmpty() ? new String[0] : query.toLowerCase(Locale.ROOT).strip().split("\\s+");
        List<Entry> all = new ArrayList<>();
        if (cat == null || cat.equals(NodeTypes.VAR)) {
            for (Var v : graph.vars) {
                all.add(dyn("Получить «" + v.name + "»", NodeTypes.VAR, "var.get", v.name));
                all.add(dyn("Записать «" + v.name + "»", NodeTypes.VAR, "var.set", v.name));
                all.add(dyn("Изменить «" + v.name + "» на…", NodeTypes.VAR, "var.add", v.name));
            }
        }
        if (cat == null || cat.equals(NodeTypes.FUNC)) {
            for (String f : graph.functionNames()) {
                all.add(dyn("Вызвать «" + f + "»", NodeTypes.FUNC, "fn.call", f));
                all.add(dyn("Результат «" + f + "»", NodeTypes.FUNC, "fn.callv", f));
            }
        }
        for (Type t : NodeTypes.all()) {
            if (cat != null && !t.cat.equals(cat)) continue;
            all.add(new Entry(t.title, t.cat, t.id, Map.of(), t.searchText()));
        }
        if (toks.length == 0) return all;
        List<Entry> hit = new ArrayList<>(), titleHit = new ArrayList<>();
        for (Entry e : all) {
            boolean ok = true;
            for (String tk : toks) if (!e.search.contains(tk)) { ok = false; break; }
            if (!ok) continue;
            if (e.title.toLowerCase(Locale.ROOT).contains(toks[0])) titleHit.add(e); else hit.add(e);
        }
        titleHit.addAll(hit);
        return titleHit;
    }

    private Entry dyn(String title, String cat, String type, String name) {
        return new Entry(title, cat, type, Map.of("name", name), (title + " " + cat).toLowerCase(Locale.ROOT));
    }

    private void pick(Entry e) {
        Node n = graph.add(e.type, Math.round(menuWx / 4) * 4.0, Math.round(menuWy / 4) * 4.0, curScript);
        if (n != null) {
            n.params.putAll(e.preset);
            graph.syncVars();
            selected = n;
            changed(true);
        }
        menuOpen = false;
    }

    private void drawMenu(GuiGraphicsExtractor ctx, Font tr, int mx, int my) {
        menuHits.clear();
        menuBox1 = menuBox2 = null;
        if (!menuOpen) return;
        boolean searching = !menuQuery.isBlank();
        List<Entry> results = searching ? entries(null, menuQuery) : List.of();
        List<String> cats = new ArrayList<>();
        if (!searching) for (String c : NodeTypes.CATS) if (!entries(c, "").isEmpty()) cats.add(c);

        int w1 = searching ? 250 : MENU_W;
        int total = searching ? w1 : w1 + 2 + FLY_W;
        int x0 = Math.max(4, Math.min(menuX, width - total - 4));
        int maxRows = Math.max(4, Math.min(18, (height - 60) / ITEM_H));
        int rows1 = searching ? Math.max(1, Math.min(results.size(), maxRows)) : cats.size();
        int h1 = 26 + rows1 * ITEM_H + 4;
        int y0 = Math.max(4, Math.min(menuY, height - h1 - 4));
        menuBox1 = new int[]{x0, y0, w1, h1};

        Render2D.round(ctx, x0 - 1, y0 - 1, w1 + 2, h1 + 2, 0xFF3A3A46);
        Render2D.round(ctx, x0, y0, w1, h1, Theme.CARD);
        // поле поиска
        Render2D.round(ctx, x0 + 4, y0 + 4, w1 - 8, 15, 0xFF121217);
        if (searching) ctx.text(tr, tr.plainSubstrByWidth(menuQuery + caret(), w1 - 20), x0 + 8, y0 + 8, Theme.TEXT, false);
        else ctx.text(tr, "Поиск блока… (печатай)", x0 + 8, y0 + 8, Theme.TEXT_DIM, false);
        int ry0 = y0 + 24;

        if (searching) {
            if (results.isEmpty()) ctx.text(tr, "Ничего не найдено", x0 + 8, ry0 + 3, Theme.TEXT_DIM, false);
            menuScroll = Math.max(0, Math.min(menuScroll, Math.max(0, results.size() - rows1)));
            int first = (int) menuScroll;
            for (int k = 0; k < rows1 && first + k < results.size(); k++) {
                Entry e = results.get(first + k);
                int ry = ry0 + k * ITEM_H;
                boolean hov = in(mx, my, x0 + 2, ry, w1 - 4, ITEM_H);
                if (hov) ctx.fill(x0 + 2, ry, x0 + w1 - 2, ry + ITEM_H, Theme.CARD_HI);
                ctx.fill(x0 + 4, ry + 2, x0 + 6, ry + ITEM_H - 2, catColor(e.cat));
                int cw = tr.width(e.cat);
                ctx.text(tr, tr.plainSubstrByWidth(e.title, w1 - cw - 28), x0 + 10, ry + 3, Theme.TEXT, false);
                ctx.text(tr, e.cat, x0 + w1 - 6 - cw, ry + 3, Theme.TEXT_DIM, false);
                menuHits.add(new Btn(x0 + 2, ry, w1 - 4, ITEM_H, () -> pick(e), null));
            }
            scrollBar(ctx, x0 + w1 - 3, ry0, rows1 * ITEM_H, results.size(), rows1, (int) menuScroll);
            return;
        }

        // группы
        for (int k = 0; k < cats.size(); k++) {
            String c = cats.get(k);
            int ry = ry0 + k * ITEM_H;
            boolean hov = in(mx, my, x0 + 2, ry, w1 - 4, ITEM_H);
            if (hov && !c.equals(menuCat)) { menuCat = c; menuScroll = 0; }
            if (c.equals(menuCat)) ctx.fill(x0 + 2, ry, x0 + w1 - 2, ry + ITEM_H, Theme.CARD_HI);
            ctx.fill(x0 + 5, ry + 3, x0 + 9, ry + ITEM_H - 3, catColor(c));
            ctx.text(tr, c, x0 + 14, ry + 3, Theme.TEXT, false);
            String arrow = "▶";
            ctx.text(tr, arrow, x0 + w1 - 6 - tr.width(arrow), ry + 3, Theme.TEXT_DIM, false);
            menuHits.add(new Btn(x0 + 2, ry, w1 - 4, ITEM_H, () -> { menuCat = c; menuScroll = 0; }, null));
        }

        // выезжающий список группы
        if (menuCat == null) return;
        List<Entry> list = entries(menuCat, "");
        int fx = x0 + w1 + 2, fy = y0;
        int rows2 = Math.max(1, Math.min(list.size(), (height - fy - 14) / ITEM_H));
        int fh = rows2 * ITEM_H + 8;
        menuBox2 = new int[]{fx, fy, FLY_W, fh};
        Render2D.round(ctx, fx - 1, fy - 1, FLY_W + 2, fh + 2, 0xFF3A3A46);
        Render2D.round(ctx, fx, fy, FLY_W, fh, Theme.CARD);
        menuScroll = Math.max(0, Math.min(menuScroll, Math.max(0, list.size() - rows2)));
        int first = (int) menuScroll;
        for (int k = 0; k < rows2 && first + k < list.size(); k++) {
            Entry e = list.get(first + k);
            int ry = fy + 4 + k * ITEM_H;
            boolean hov = in(mx, my, fx + 2, ry, FLY_W - 4, ITEM_H);
            if (hov) ctx.fill(fx + 2, ry, fx + FLY_W - 2, ry + ITEM_H, Theme.CARD_HI);
            ctx.fill(fx + 4, ry + 2, fx + 6, ry + ITEM_H - 2, catColor(e.cat));
            ctx.text(tr, tr.plainSubstrByWidth(e.title, FLY_W - 22), fx + 10, ry + 3, Theme.TEXT, false);
            menuHits.add(new Btn(fx + 2, ry, FLY_W - 4, ITEM_H, () -> pick(e), null));
        }
        scrollBar(ctx, fx + FLY_W - 3, fy + 4, rows2 * ITEM_H, list.size(), rows2, (int) menuScroll);
    }

    private void scrollBar(GuiGraphicsExtractor ctx, int x, int y, int h, int total, int visible, int first) {
        if (total <= visible) return;
        int bh = Math.max(8, h * visible / total);
        int by = y + (h - bh) * first / Math.max(1, total - visible);
        ctx.fill(x, by, x + 2, by + bh, 0xFF5A5A66);
    }

    private void drawDrop(GuiGraphicsExtractor ctx, Font tr, int mx, int my) {
        dropHits.clear();
        if (dropLabels == null) return;
        int w = dropW, h = dropLabels.size() * ITEM_H + 6;
        int x = Math.max(4, Math.min(dropX, width - w - 4)), y = Math.max(4, Math.min(dropY, height - h - 4));
        Render2D.round(ctx, x - 1, y - 1, w + 2, h + 2, 0xFF3A3A46);
        Render2D.round(ctx, x, y, w, h, Theme.CARD);
        for (int i = 0; i < dropLabels.size(); i++) {
            int ry = y + 3 + i * ITEM_H;
            boolean hov = in(mx, my, x + 2, ry, w - 4, ITEM_H);
            if (hov) ctx.fill(x + 2, ry, x + w - 2, ry + ITEM_H, Theme.CARD_HI);
            ctx.text(tr, tr.plainSubstrByWidth(dropLabels.get(i), w - 12), x + 6, ry + 3, Theme.TEXT, false);
            dropHits.add(new Btn(x + 2, ry, w - 4, ITEM_H, dropActs.get(i), null));
        }
    }

    // ---------------- раскладка блока ----------------
    private record RowDef(Port left, Port right, Param field) {}

    private record PortPos(Port port, int dy) {}
    private static final class Layout {
        final List<RowDef> rows;
        final int h;
        /** Положение порта по вертикали от верха блока: ключ «>id» (выход) или «<id» (вход). */
        final Map<String, PortPos> pos = new HashMap<>();
        Layout(List<RowDef> rows) { this.rows = rows; this.h = HEAD + rows.size() * ROW + 6; }
    }

    private Layout layout(Node n) {
        Type t = n.def();
        Layout l = layouts.get(t);
        if (l == null) {
            l = new Layout(rows(n));
            int ry = HEAD + 2;
            for (RowDef r : l.rows) {
                int dy = ry + ROW / 2 - 1;
                if (r.left != null) l.pos.put("<" + r.left.id, new PortPos(r.left, dy));
                if (r.right != null) l.pos.put(">" + r.right.id, new PortPos(r.right, dy));
                ry += ROW;
            }
            layouts.put(t, l);
        }
        return l;
    }

    private List<RowDef> rows(Node n) {
        Type t = n.def();
        List<RowDef> r = new ArrayList<>();
        List<Port> outs = new ArrayList<>(t.out);
        Set<String> portParams = new HashSet<>();
        for (Port p : t.in) if (p.ptype != null) portParams.add(p.id);
        for (Port p : t.in) {
            if (p.flow) {
                Port o = outs.isEmpty() || !outs.get(0).flow ? null : outs.remove(0);
                r.add(new RowDef(p, o, null));
            }
        }
        for (Port p : t.in) if (!p.flow) r.add(new RowDef(p, null, t.param(p.id)));
        for (Param p : t.params) if (!portParams.contains(p.id)) r.add(new RowDef(null, null, p));
        for (Port o : outs) r.add(new RowDef(null, o, null));
        if (r.isEmpty()) r.add(new RowDef(null, null, null));
        return r;
    }

    private static int catColor(String cat) {
        switch (cat) {
            case NodeTypes.EVENT: return 0xFFE0A030;
            case NodeTypes.FLOW: return 0xFF9B7BFF;
            case NodeTypes.FUNC: return 0xFFF06EB0;
            case NodeTypes.VAR: return 0xFFFF8A5C;
            case NodeTypes.LOGIC: return 0xFF5CC8F0;
            case NodeTypes.MATH: return 0xFF6BD06B;
            case NodeTypes.TEXT: return 0xFFE6D45A;
            case NodeTypes.LIST: return 0xFF36C2AE;
            case NodeTypes.MAP: return 0xFFC0A070;
            case NodeTypes.GAME: return 0xFF8FA8FF;
            case NodeTypes.ACTION: return 0xFF4C8DFF;
            case NodeTypes.DRAW: return 0xFFB4E04C;
            case NodeTypes.ANIM: return 0xFFFF9F43;
            case NodeTypes.ITEM: return 0xFFFFA64D;
            case NodeTypes.ENTITY: return 0xFFFF6E6E;
            case NodeTypes.VEC: return 0xFFB38CFF;
            case NodeTypes.COLOR: return 0xFFFF7BD0;
            case NodeTypes.CONT: return 0xFF9AA7C0;
            case NodeTypes.SETTING: return 0xFF9AA0B0;
            case NodeTypes.CODE: return 0xFFFF6B6B;
            case NodeTypes.JAVA: return 0xFFE8A33D;
            default: return 0xFF7C8190;
        }
    }

    private static int typeColor(String type) {
        if (type.startsWith("list")) return 0xFF36C2AE;
        switch (type) {
            case "text": return 0xFFE6D45A;
            case "bool": return 0xFF5CC8F0;
            case "map": return 0xFFC0A070;
            case "item": return 0xFFFFA64D;
            case "entity": return 0xFFFF6E6E;
            case "vec3": case "blockpos": return 0xFFB38CFF;
            case "color": return 0xFFFF7BD0;
            case "container": return 0xFF9AA7C0;
            case "any": return 0xFFC8C8D0;
            default: return 0xFF6BD06B;
        }
    }

    /** Тип данных порта с учётом типа переменной и элементов списка. */
    private static boolean covered0(int x) { return x < -500; }

    private String portType(Node n, Port p) {
        if (p.flow) return "flow";
        // у большинства портов тип задан прямо в описании — обходить граф ради этого не нужно
        if (!p.dtype.startsWith("=") && !n.type.equals("var.get")) return p.dtype;
        String t = graph.outType(n, p);
        return t.startsWith("=") ? "any" : t;
    }

    private String refuse(Node fn, Port fp, Node tn, Port tp) {
        if (fp.flow != tp.flow) return "Поток соединяется только с потоком, значение — со значением";
        if (fp.flow) return "Эти порты потока не соединить";
        return "Тип не подходит: " + NodeGraph.typeLabel(portType(fn, fp)) + " → " + NodeGraph.typeLabel(portType(tn, tp));
    }

    // ---------------- отрисовка ----------------
    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        Font tr = font;
        btns.clear();
        palette.clear();
        ports.clear();
        fields.clear();
        nodeHits.clear();
        closeBoxes.clear();
        closeNodes.clear();
        if (codeResult == null) codeResult = graph.generate();
        // пока открыто меню, под ним ничего не подсвечивается и не нажимается
        boolean covered = menuOpen || dropLabels != null;
        int hmx = covered ? -1000 : mx, hmy = covered ? -1000 : my;
        // то же положение курсора в координатах холста без масштаба: по ним подсвечиваются блоки и порты
        int uhx = covered ? -1000 : (int) zx(mx), uhy = covered ? -1000 : (int) zy(my);

        ctx.fill(0, 0, width, height, 0xE00B0B0E);
        Render2D.round(ctx, 6, 6, width - 12, height - 12, Theme.bg());

        // ---- верхняя полоса ----
        String nameShown = editName ? editBuf + caret() : graph.name;
        int nw = Math.max(110, Math.min(220, tr.width(nameShown) + 16));
        Render2D.round(ctx, 16, 9, nw, 15, editName ? Theme.CARD_HI : Theme.CARD);
        ctx.text(tr, tr.plainSubstrByWidth(nameShown, nw - 10), 21, 13, Theme.TEXT, false);
        btns.add(new Btn(16, 9, nw, 15, () -> { editName = true; editBuf = graph.name; editMax = 60; }, null));
        if (dirty) ctx.text(tr, "●", 16 + nw + 6, 13, 0xFFFFC840, false);

        int x = width - 16;
        x = topBtn(ctx, tr, hmx, hmy, x, showCode ? "Код: вкл" : "Код: выкл", () -> showCode = !showCode);
        x = topBtn(ctx, tr, hmx, hmy, x, "Открыть", () -> openList = !openList);
        x = topBtn(ctx, tr, hmx, hmy, x, "Новый", this::fresh);
        x = topBtn(ctx, tr, hmx, hmy, x, "Сохранить  Ctrl+S", this::save);
        x = topBtn(ctx, tr, hmx, hmy, x, "Редактор кода", () -> {
            if (dirty) { Toasts.push("Сначала сохрани (Ctrl+S)"); return; }
            Mc26.setScreen(new ScriptEditorScreen(this, base == null ? null : base + ".js"));
        });

        // ---- левая панель: скрипты и переменные ----
        drawSidebar(ctx, tr, hmx, hmy);

        // ---- холст ----
        int cx0 = PALETTE + 16, cy0 = TOP + 6, cx1 = (showCode ? width - codeW() - 6 : width - 10), cy1 = height - 12;
        Render2D.round(ctx, cx0, cy0, cx1 - cx0, cy1 - cy0, 0xFF101015);
        ctx.enableScissor(cx0, cy0, cx1, cy1);
        // всё, что внутри холста, рисуем в масштабе; обрезка (scissor) уже задана в экранных координатах
        Compat.push(ctx);
        Compat.translate(ctx, cx0, cy0, 0);
        Compat.scale(ctx, zoom, zoom, 1);
        Compat.translate(ctx, -cx0, -cy0, 0);
        int ucx1 = cx0 + (int) Math.ceil((cx1 - cx0) / zoom), ucy1 = cy0 + (int) Math.ceil((cy1 - cy0) / zoom);
        viewX0 = cx0; viewY0 = cy0; viewX1 = ucx1; viewY1 = ucy1;
        lod = zoom < LOD_ZOOM;
        linkedIn.clear();
        for (Link lk : graph.links) linkedIn.add(lk.to + ":" + lk.toPort);
        nodeById.clear();
        for (Node nd : graph.nodes) nodeById.put(nd.id, nd);
        // сетка из точек
        // при отдалении точки реже (шаг растёт), иначе их тысячи и каждая — отдельный элемент отрисовки
        int step = zoom >= 0.8 ? 24 : 24 * (int) Math.ceil(36.0 / (24 * zoom));
        int dot = zoom >= 1 ? 1 : (int) Math.ceil(1 / zoom);
        int gx0 = (int) (((panX % step) + step) % step), gy0 = (int) (((panY % step) + step) % step);
        for (int gx = cx0 + gx0; gx < ucx1; gx += step) for (int gy = cy0 + gy0; gy < ucy1; gy += step) ctx.fill(gx, gy, gx + dot, gy + dot, 0xFF23232B);

        // блоки текущего скрипта (раскладка + провода считаются по тем же координатам)
        Map<Integer, int[]> heights = new HashMap<>();
        boolean any = false;
        for (Node n : graph.nodes) {
            if (n.script != curScript || n.def() == null) continue;
            any = true;
            drawNode(ctx, tr, n, uhx, uhy, heights);
        }
        // провода поверх блоков, но под курсором
        for (Link l : graph.links) {
            PortHit a = findPort(l.from, l.fromPort, true), b = findPort(l.to, l.toPort, false);
            if (a == null || b == null) continue;
            boolean flow = a.port.flow;
            wire(ctx, a.x, a.y, b.x, b.y, flow ? 0xFFE8E8EE : typeColor(portType(a.node, a.port)) | 0xFF000000);
        }
        if (wireNode != null) {
            PortHit a = findPort(wireNode.id, wirePort.id, wireFromOutput);
            if (a != null) wire(ctx, wireFromOutput ? a.x : (int) wireX, wireFromOutput ? a.y : (int) wireY, wireFromOutput ? (int) wireX : a.x, wireFromOutput ? (int) wireY : a.y, 0xFFFFC840);
        }
        Compat.pop(ctx);
        if (!any) {
            ctx.text(tr, "Пусто. Нажми ПРАВОЙ кнопкой по холсту — откроется меню блоков (группы и поиск).", cx0 + 16, cy0 + 24, Theme.TEXT_DIM, false);
            ctx.text(tr, "Начни с группы «Событие». Тяни от кружка к кружку, чтобы соединить. ПКМ по кружку — убрать провод.", cx0 + 16, cy0 + 38, Theme.TEXT_DIM, false);
        }
        Script cs = graph.script(curScript);
        if (cs != null) ctx.text(tr, "Скрипт: " + cs.name + "  ·  " + Math.round(zoom * 100) + "%", cx0 + 8, cy0 + 6, 0xFF5A5A66, false);
        ctx.disableScissor();

        // подсказка с типом порта
        if (!covered0(hmx) && onCanvas(hmx, hmy)) for (PortHit ph : ports) {
            if (ph.port.flow || Math.abs(uhx - ph.x) > portR(6) || Math.abs(uhy - ph.y) > portR(6)) continue;
            String tip = NodeGraph.typeLabel(portType(ph.node, ph.port)) + (ph.output ? " (выход)" : " (вход)");
            int tw = tr.width(tip) + 8, tx = Math.min(hmx + 10, cx1 - tw - 2);
            Render2D.round(ctx, tx, hmy - 16, tw, 13, 0xF0101015);
            ctx.text(tr, tip, tx + 4, hmy - 14, typeColor(portType(ph.node, ph.port)), false);
            break;
        }

        // ---- нижняя строка ----
        String status = hint;
        if (status.isEmpty() && codeResult != null && !codeResult.warnings.isEmpty()) status = "⚠ " + codeResult.warnings.get(0);
        if (!status.isEmpty()) ctx.text(tr, tr.plainSubstrByWidth(status, cx1 - cx0 - 16), cx0 + 8, cy1 - 12, 0xFFFFA860, false);

        // ---- код ----
        if (showCode) {
            int kx = width - codeW() - 2, kw = codeW() - 8;
            Render2D.round(ctx, kx, cy0, kw, cy1 - cy0, 0xFF0E0E12);
            ctx.enableScissor(kx, cy0, kx + kw, cy1);
            int ly = cy0 + 6;
            ctx.text(tr, "Получится такой скрипт:", kx + 8, ly, Theme.TEXT_DIM, false);
            ly += 14;
            for (String line : codeResult.code.split("\n")) {
                if (ly > cy1 - 10) break;
                ctx.text(tr, tr.plainSubstrByWidth(line, kw - 14), kx + 8, ly, 0xFFC8C8D0, false);
                ly += 10;
            }
            ctx.disableScissor();
        }

        // ---- список «Открыть» ----
        if (openList) {
            List<String> list = NodeGraphIO.list();
            int w = 190, hgt = 8 + Math.max(1, list.size()) * 15, ox = width - 16 - w, oy = 28;
            Render2D.round(ctx, ox, oy, w, hgt, Theme.CARD);
            if (list.isEmpty()) ctx.text(tr, "Сохранённых графов нет", ox + 8, oy + 8, Theme.TEXT_DIM, false);
            for (int i = 0; i < list.size(); i++) {
                String nm = list.get(i);
                int ry = oy + 4 + i * 15;
                boolean hov = mx >= ox && mx < ox + w && my >= ry && my < ry + 15;
                if (hov) ctx.fill(ox + 2, ry, ox + w - 2, ry + 15, Theme.CARD_HI);
                ctx.text(tr, tr.plainSubstrByWidth(nm, w - 16), ox + 8, ry + 4, Theme.TEXT, false);
                btns.add(0, new Btn(ox, ry, w, 15, () -> {
                    openList = false;
                    if (dirty) { Toasts.push("Сначала сохрани (Ctrl+S)"); return; }
                    load(nm);
                }, null));
            }
        }

        // ---- всплывающие меню поверх всего ----
        drawMenu(ctx, tr, mx, my);
        drawDrop(ctx, tr, mx, my);
        super.extractRenderState(ctx, mx, my, delta);
    }

    // ---------------- левая панель ----------------
    private void palHit(int x, int y, int w, int h, int top, int bottom, Runnable left, Runnable right) {
        int y0 = Math.max(y, top), y1 = Math.min(y + h, bottom);
        if (y1 > y0) palette.add(new Btn(x, y0, w, y1 - y0, left, right));
    }

    private int sideHeader(GuiGraphicsExtractor ctx, Font tr, String title, int y, int mx, int my, int top, int bottom, Runnable plus) {
        int x0 = 15, w = PALETTE - 10;
        ctx.text(tr, title, x0 + 2, y + 3, Theme.TEXT_DIM, false);
        int bx = x0 + w - 16;
        boolean hov = in(mx, my, bx, y, 16, 13) && my >= top && my < bottom;
        Render2D.round(ctx, bx, y, 16, 13, hov ? Theme.CARD_HI : Theme.CARD);
        ctx.text(tr, "+", bx + 5, y + 3, Theme.TEXT, false);
        palHit(bx, y, 16, 13, top, bottom, plus, null);
        return y + 16;
    }

    private void drawSidebar(GuiGraphicsExtractor ctx, Font tr, int mx, int my) {
        int px = 10, py = TOP + 6, bottom = height - 12;
        Render2D.round(ctx, px, py, PALETTE, bottom - py, Theme.sidebar());
        ctx.enableScissor(px, py, px + PALETTE, bottom);
        int viewH = bottom - py - 8;
        paletteScroll = Math.max(0, Math.min(paletteScroll, Math.max(0, sideContentH - viewH)));
        int startY = py + 4;
        int y = (int) (startY - paletteScroll);
        int x0 = px + 5, w = PALETTE - 10;

        // ---- скрипты внутри модуля ----
        y = sideHeader(ctx, tr, "СКРИПТЫ МОДУЛЯ", y, mx, my, py, bottom, this::addScript);
        boolean many = graph.scripts.size() > 1;
        for (Script s : new ArrayList<>(graph.scripts)) {
            int h = 15;
            boolean cur = s.id == curScript, hov = in(mx, my, x0, y, w, h) && my >= py && my < bottom;
            if (cur) Render2D.round(ctx, x0, y, w, h, Theme.CARD_HI);
            else if (hov) Render2D.round(ctx, x0, y, w, h, Theme.CARD);
            ctx.fill(x0 + 4, y + 5, x0 + 8, y + 9, cur ? Theme.ACCENT : 0xFF4A4A55);
            boolean ed = editingKey("script:" + s.id);
            String label = ed ? editBuf + caret() : s.name;
            ctx.text(tr, tr.plainSubstrByWidth(label, w - (many ? 44 : 28)), x0 + 13, y + 4, Theme.TEXT, false);
            String cnt = Integer.toString(graph.nodeCount(s.id));
            ctx.text(tr, cnt, x0 + w - (many ? 14 : 4) - tr.width(cnt), y + 4, Theme.TEXT_DIM, false);
            if (many) {
                boolean hx = in(mx, my, x0 + w - 12, y, 12, h);
                ctx.text(tr, "×", x0 + w - 10, y + 4, hx ? 0xFFFF6060 : 0xFF8A8A94, false);
                palHit(x0 + w - 12, y, 12, h, py, bottom, () -> deleteScript(s), null);
            }
            palHit(x0, y, w, h, py, bottom, () -> { if (cur) renameScript(s); else switchScript(s.id); }, () -> renameScript(s));
            y += h + 1;
        }
        ctx.text(tr, "Клик по текущему — переименовать", x0 + 2, y + 2, 0xFF5A5A66, false);
        y += 14;

        // ---- переменные ----
        y = sideHeader(ctx, tr, "ПЕРЕМЕННЫЕ", y, mx, my, py, bottom, this::addVariable);
        if (graph.vars.isEmpty()) {
            ctx.text(tr, "Пока нет. Нажми «+»", x0 + 2, y + 2, 0xFF5A5A66, false);
            y += 14;
        }
        for (Var v : new ArrayList<>(graph.vars)) y = drawVarRow(ctx, tr, v, x0, y, w, mx, my, py, bottom);
        y += 6;
        ctx.text(tr, "Блоки — ПКМ по холсту", x0 + 2, y + 2, 0xFF5A5A66, false);
        ctx.text(tr, "ПКМ по блоку — действия", x0 + 2, y + 13, 0xFF5A5A66, false);
        y += 28;
        sideContentH = y - (startY - paletteScroll);
        ctx.disableScissor();
    }

    private int drawVarRow(GuiGraphicsExtractor ctx, Font tr, Var v, int x0, int y, int w, int mx, int my, int top, int bottom) {
        int h = 28;
        boolean vis = my >= top && my < bottom;
        Render2D.round(ctx, x0, y, w, h, Theme.CARD);

        // строка 1: тип, имя, удалить
        String tl = NodeGraph.varTypeLabel(v.type);
        int bw = tr.width(tl) + 8;
        boolean hb = vis && in(mx, my, x0 + 3, y + 2, bw, 11);
        Render2D.round(ctx, x0 + 3, y + 2, bw, 11, hb ? 0xFF3A3A46 : 0xFF2A2A34);
        ctx.text(tr, tl, x0 + 7, y + 4, typeColor(v.type), false);
        palHit(x0 + 3, y + 2, bw, 11, top, bottom, () -> cycleVarType(v, false), () -> cycleVarType(v, true));

        int nx = x0 + 3 + bw + 5;
        boolean edName = editingKey("vn:" + v.name);
        String nm = edName ? editBuf + caret() : v.name;
        ctx.text(tr, tr.plainSubstrByWidth(nm, x0 + w - 14 - nx), nx, y + 4, Theme.TEXT, false);
        palHit(nx, y + 1, x0 + w - 14 - nx, 13, top, bottom, () -> renameVar(v), null);
        boolean hx = vis && in(mx, my, x0 + w - 12, y, 12, 14);
        ctx.text(tr, "×", x0 + w - 10, y + 4, hx ? 0xFFFF6060 : 0xFF8A8A94, false);
        palHit(x0 + w - 12, y, 12, 14, top, bottom, () -> deleteVar(v), null);

        // строка 2: начальное значение и кнопки «взять» / «задать»
        int y2 = y + 15;
        int sw = tr.width("задать") + 8, gw = tr.width("взять") + 8;
        int setX = x0 + w - 3 - sw, getX = setX - 3 - gw;
        int fx = x0 + 12, fw = getX - fx - 3;
        ctx.text(tr, "=", x0 + 4, y2 + 2, Theme.TEXT_DIM, false);
        boolean edVal = editingKey("vi:" + v.name);
        boolean editable = !v.type.equals("list") && !v.type.equals("map");
        boolean hv = vis && editable && in(mx, my, fx, y2, fw, 11);
        Render2D.round(ctx, fx, y2, fw, 11, edVal ? 0xFF2D2D38 : hv ? 0xFF24242D : 0xFF18181E);
        String val;
        switch (v.type) {
            case "list": val = "[ ]"; break;
            case "map": val = "{ }"; break;
            case "bool": val = v.init.strip().equals("true") ? "да" : "нет"; break;
            case "text": val = "\"" + v.init + "\""; break;
            default: val = v.init;
        }
        if (edVal) val = editBuf + caret();
        ctx.text(tr, tr.plainSubstrByWidth(val, fw - 6), fx + 3, y2 + 2, editable ? Theme.TEXT : Theme.TEXT_DIM, false);
        if (editable) palHit(fx, y2, fw, 11, top, bottom, () -> editVarInit(v), null);

        boolean hg = vis && in(mx, my, getX, y2, gw, 11), hs = vis && in(mx, my, setX, y2, sw, 11);
        Render2D.round(ctx, getX, y2, gw, 11, hg ? 0xFF3A3A46 : 0xFF2A2A34);
        ctx.text(tr, "взять", getX + 4, y2 + 2, Theme.TEXT, false);
        Render2D.round(ctx, setX, y2, sw, 11, hs ? 0xFF3A3A46 : 0xFF2A2A34);
        ctx.text(tr, "задать", setX + 4, y2 + 2, Theme.TEXT, false);
        palHit(getX, y2, gw, 11, top, bottom, () -> addNodeAtView("var.get", v.name), null);
        palHit(setX, y2, sw, 11, top, bottom, () -> addNodeAtView("var.set", v.name), null);
        return y + h + 2;
    }

    /** Кладёт блок в видимую часть холста (для кнопок «взять» / «задать»). */
    private void addNodeAtView(String type, String varName) {
        int cx0 = PALETTE + 16, cy0 = TOP + 6;
        int k = graph.nodeCount(curScript) % 6;
        double x = cx0 + 30 / zoom - panX + k * 22, y = cy0 + 30 / zoom - panY + k * 22;
        Node n = graph.add(type, Math.round(x / 4) * 4.0, Math.round(y / 4) * 4.0, curScript);
        if (n == null) return;
        n.params.put("name", varName);
        selected = n;
        changed(true);
    }

    private void addPort(Node n, Port p, boolean output, int x, int y) {
        ports.add(new PortHit(n, p, output, x, y));
    }

    /** Положение порта считается по раскладке типа и координатам блока — блок не обязан быть на экране. */
    private PortHit findPort(int nodeId, String portId, boolean output) {
        Node n = nodeById.get(nodeId);
        if (n == null || n.def() == null) return null;
        PortPos pp = layout(n).pos.get((output ? ">" : "<") + portId);
        if (pp == null) return null;
        return new PortHit(n, pp.port, output, (int) (n.x + panX) + (output ? NODE_W : 0), (int) (n.y + panY) + pp.dy);
    }

    private int topBtn(GuiGraphicsExtractor ctx, Font tr, int mx, int my, int right, String label, Runnable a) {
        int w = tr.width(label) + 14, x = right - w;
        Btn b = new Btn(x, 9, w, 15, a, null);
        btns.add(b);
        Render2D.round(ctx, x, 9, w, 15, b.in(mx, my) && !openList ? Theme.CARD_HI : Theme.CARD);
        ctx.text(tr, label, x + 7, 13, Theme.TEXT, false);
        return x - 6;
    }

    private void drawNode(GuiGraphicsExtractor ctx, Font tr, Node n, int mx, int my, Map<Integer, int[]> heights) {
        Type t = n.def();
        Layout lay = layout(n);
        List<RowDef> rows = lay.rows;
        int x = (int) (n.x + panX), y = (int) (n.y + panY);
        int h = lay.h;
        // блок за пределами видимой части: не рисуем (порты для проводов считаются по раскладке в findPort)
        if (x + NODE_W + 8 < viewX0 || x - 8 > viewX1 || y + h + 8 < viewY0 || y - 8 > viewY1) return;
        if (lod) {
            // упрощённый блок: меньше элементов отрисовки, но весь текст на месте
            int lc = catColor(t.cat) & 0x00FFFFFF | 0xFF000000;
            ctx.fill(x - 1, y - 1, x + NODE_W + 1, y + h + 1, n == selected ? 0xFFFFFFFF : 0xFF2A2A33);
            ctx.fill(x, y, x + NODE_W, y + h, Theme.CARD);
            ctx.fill(x, y, x + NODE_W, y + HEAD, lc);
            ctx.text(tr, tr.plainSubstrByWidth(t.title, NODE_W - 12), x + 5, y + 4, 0xFF111114, false);
            nodeHits.add(new NodeHit(n, x, y, NODE_W, h));
            boolean fieldBg = zoom >= 0.5;
            int sry = y + HEAD + 2;
            for (RowDef r : rows) {
                int scy = sry + ROW / 2 - 1;
                if (r.left != null) {
                    addPort(n, r.left, false, x, scy);
                    ctx.fill(x - 3, scy - 3, x + 3, scy + 3, r.left.flow ? 0xFFE8E8EE : 0xFF000000 | typeColor(portType(n, r.left)));
                    if (!r.left.flow) {
                        if (r.field != null && !linkedIn.contains(n.id + ":" + r.left.id)) lodField(ctx, tr, n, r.field, x + 10, sry, NODE_W - 20, fieldBg);
                        else ctx.text(tr, tr.plainSubstrByWidth(r.left.label, NODE_W - 24), x + 10, sry + 2, Theme.TEXT_DIM, false);
                    }
                } else if (r.field != null) {
                    lodField(ctx, tr, n, r.field, x + 8, sry, NODE_W - 16, fieldBg);
                }
                if (r.right != null) {
                    addPort(n, r.right, true, x + NODE_W, scy);
                    ctx.fill(x + NODE_W - 3, scy - 3, x + NODE_W + 3, scy + 3, r.right.flow ? 0xFFE8E8EE : 0xFF000000 | typeColor(portType(n, r.right)));
                    String lab = r.right.label;
                    if (!lab.isEmpty()) ctx.text(tr, lab, x + NODE_W - 10 - tr.width(lab), sry + 2, Theme.TEXT_DIM, false);
                }
                sry += ROW;
            }
            return;
        }
        int col = catColor(t.cat);
        boolean sel = n == selected;
        Render2D.round(ctx, x - 1, y - 1, NODE_W + 2, h + 2, sel ? 0xFFFFFFFF : 0xFF2A2A33);
        Render2D.round(ctx, x, y, NODE_W, h, Theme.CARD);
        ctx.fill(x + 2, y + 1, x + NODE_W - 2, y + HEAD, col & 0x00FFFFFF | 0xFF000000);
        ctx.text(tr, tr.plainSubstrByWidth(t.title, NODE_W - 24), x + 7, y + 4, 0xFF111114, false);
        // крестик
        ctx.text(tr, "×", x + NODE_W - 12, y + 4, 0xFF111114, false);
        closeBoxes.add(new int[]{x + NODE_W - 14, y + 3});
        closeNodes.add(n);
        nodeHits.add(new NodeHit(n, x, y, NODE_W, h));

        int ry = y + HEAD + 2;
        for (RowDef r : rows) {
            int cy = ry + ROW / 2 - 1;
            if (r.left != null) {
                boolean linked = linkedIn.contains(n.id + ":" + r.left.id);
                drawPort(ctx, x, cy, r.left, typeColor(portType(n, r.left)));
                addPort(n, r.left, false, x, cy);
                if (!r.left.flow) {
                    if (!linked && r.field != null) {
                        fields.add(new FieldHit(n, r.field, x + 10, ry, NODE_W - 20));
                        drawField(ctx, tr, n, r.field, x + 10, ry, NODE_W - 20, mx, my);
                    } else ctx.text(tr, tr.plainSubstrByWidth(r.left.label, NODE_W - 24), x + 10, ry + 2, Theme.TEXT_DIM, false);
                }
            } else if (r.field != null) {
                fields.add(new FieldHit(n, r.field, x + 8, ry, NODE_W - 16));
                drawField(ctx, tr, n, r.field, x + 8, ry, NODE_W - 16, mx, my);
            }
            if (r.right != null) {
                drawPort(ctx, x + NODE_W, cy, r.right, typeColor(portType(n, r.right)));
                addPort(n, r.right, true, x + NODE_W, cy);
                String lab = r.right.label;
                if (!lab.isEmpty()) ctx.text(tr, lab, x + NODE_W - 10 - tr.width(lab), ry + 2, Theme.TEXT_DIM, false);
            }
            ry += ROW;
        }
        heights.put(n.id, new int[]{h});
    }

    /** Поле в упрощённом режиме: одна подложка (или без неё) и одна строка текста «название: значение». */
    private void lodField(GuiGraphicsExtractor ctx, Font tr, Node n, Param p, int x, int y, int w, boolean bg) {
        if (bg) ctx.fill(x, y, x + w, y + ROW - 2, 0xFF1A1A21);
        String val = n.param(p.id);
        if (p.type.equals("bool")) val = val.equals("true") ? "да" : "нет";
        if (val.isEmpty()) val = p.type.equals("var") || p.type.equals("fn") ? "выбрать…" : "…";
        int vcol = p.type.equals("var") ? 0xFFFF8A5C : p.type.equals("fn") ? 0xFFF06EB0 : Theme.TEXT;
        ctx.text(tr, tr.plainSubstrByWidth(p.label + ": " + val, w - 8), x + 4, y + 2, vcol, false);
    }

    private void drawPort(GuiGraphicsExtractor ctx, int x, int y, Port p, int col) {
        if (p.flow) {
            // ромбик
            ctx.fill(x - 1, y - 4, x + 1, y + 4, 0xFFE8E8EE);
            ctx.fill(x - 3, y - 2, x + 3, y + 2, 0xFFE8E8EE);
            ctx.fill(x - 4, y - 1, x + 4, y + 1, 0xFFE8E8EE);
        } else {
            Render2D.round(ctx, x - 4, y - 4, 8, 8, 0xFF000000 | col);
            ctx.fill(x - 1, y - 1, x + 1, y + 1, 0xFF101015);
        }
    }

    private void drawField(GuiGraphicsExtractor ctx, Font tr, Node n, Param p, int x, int y, int w, int mx, int my) {
        boolean editing = editParam == p && editNode == n;
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + ROW - 1;
        Render2D.round(ctx, x, y, w, ROW - 2, editing ? 0xFF2D2D38 : hov ? 0xFF24242D : 0xFF1A1A21);
        String val = editing ? editBuf + caret() : n.param(p.id);
        if (p.type.equals("bool")) val = val.equals("true") ? "да" : "нет";
        if (val.isEmpty() && !editing) val = p.type.equals("var") || p.type.equals("fn") ? "выбрать…" : "…";
        String label = p.label + ": ";
        int lw = tr.width(label);
        ctx.text(tr, tr.plainSubstrByWidth(label, w - 30), x + 4, y + 2, Theme.TEXT_DIM, false);
        int vcol = p.type.equals("var") ? 0xFFFF8A5C : p.type.equals("fn") ? 0xFFF06EB0 : Theme.TEXT;
        ctx.text(tr, tr.plainSubstrByWidth(val, Math.max(10, w - lw - 8)), x + 4 + lw, y + 2, vcol, false);
    }

    private void wire(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int color) {
        double dx = Math.max(40, Math.abs(x2 - x1) * 0.5);
        // провод целиком за пределами видимой части холста — не рисуем
        if (Math.max(x1, x2) + dx < viewX0 || Math.min(x1, x2) - dx > viewX1
                || Math.max(y1, y2) + 4 < viewY0 || Math.min(y1, y2) - 4 > viewY1) return;
        double c1x = x1 + dx, c2x = x2 - dx;
        int dist = Math.abs(x2 - x1) + Math.abs(y2 - y1);
        if (lod) {
            // при отдалении точность выше экранного пикселя не нужна: шаг и толщина привязаны к масштабу,
            // а каждый кусок провода — один прямоугольник вместо длинной «лесенки» из fill
            int th = (int) Math.max(2, Math.round(1.2 / zoom));
            int n = (int) Math.max(6, Math.min(40, dist * zoom / 4));
            int px = x1, py = y1;
            for (int i = 1; i <= n; i++) {
                double t = i / (double) n, u = 1 - t;
                int qx = (int) (u * u * u * x1 + 3 * u * u * t * c1x + 3 * u * t * t * c2x + t * t * t * x2);
                int qy = (int) (u * u * u * y1 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y2);
                ctx.fill(Math.min(px, qx), Math.min(py, qy), Math.max(px, qx) + th, Math.max(py, qy) + th, color);
                px = qx;
                py = qy;
            }
            return;
        }
        int steps = (int) Math.max(8, Math.min(60, dist / 6));
        int px = x1, py = y1;
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps, u = 1 - t;
            int qx = (int) (u * u * u * x1 + 3 * u * u * t * c1x + 3 * u * t * t * c2x + t * t * t * x2);
            int qy = (int) (u * u * u * y1 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y2);
            line(ctx, px, py, qx, qy, color);
            px = qx;
            py = qy;
        }
    }

    /** Линия толщиной 2: соседние пиксели с одной координатой сливаются в один fill (раньше — по fill на каждый пиксель). */
    private void line(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int color) {
        int adx = Math.abs(x2 - x1), ady = Math.abs(y2 - y1);
        if (adx == 0 && ady == 0) { ctx.fill(x1, y1, x1 + 2, y1 + 2, color); return; }
        if (adx >= ady) {
            int dir = x2 >= x1 ? 1 : -1, curY = y1, runStart = x1;
            for (int i = 1; i <= adx; i++) {
                int x = x1 + dir * i, y = y1 + (int) Math.round((double) (y2 - y1) * i / adx);
                if (y != curY) {
                    ctx.fill(Math.min(runStart, x - dir), curY, Math.max(runStart, x - dir) + 2, curY + 2, color);
                    runStart = x;
                    curY = y;
                }
            }
            ctx.fill(Math.min(runStart, x2), curY, Math.max(runStart, x2) + 2, curY + 2, color);
        } else {
            int dir = y2 >= y1 ? 1 : -1, curX = x1, runStart = y1;
            for (int i = 1; i <= ady; i++) {
                int y = y1 + dir * i, x = x1 + (int) Math.round((double) (x2 - x1) * i / ady);
                if (x != curX) {
                    ctx.fill(curX, Math.min(runStart, y - dir), curX + 2, Math.max(runStart, y - dir) + 2, color);
                    runStart = y;
                    curX = x;
                }
            }
            ctx.fill(curX, Math.min(runStart, y2), curX + 2, Math.max(runStart, y2) + 2, color);
        }
    }
}
