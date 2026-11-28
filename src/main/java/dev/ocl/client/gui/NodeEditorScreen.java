package dev.ocl.client.gui;

import dev.ocl.client.script.ScriptManager;
import dev.ocl.client.script.nodes.NodeGraph;
import dev.ocl.client.script.nodes.NodeGraph.Link;
import dev.ocl.client.script.nodes.NodeGraph.Node;
import dev.ocl.client.script.nodes.NodeGraphIO;
import dev.ocl.client.script.nodes.NodeTypes;
import dev.ocl.client.script.nodes.NodeTypes.Param;
import dev.ocl.client.script.nodes.NodeTypes.Port;
import dev.ocl.client.script.nodes.NodeTypes.Type;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Редактор нод: блоки соединяются проводами, на сохранении превращаются в обычный .js-скрипт.
 * Белые ромбики — порядок выполнения, цветные кружки — значения.
 */
public class NodeEditorScreen extends Screen {
    private static final int TOP = 30, PALETTE = 154, NODE_W = 172, ROW = 14, HEAD = 16;

    private final Screen parent;
    private NodeGraph graph = new NodeGraph();
    private String base;
    private boolean dirty, closeArmed, showCode;
    private double panX = 20, panY = 20;
    private double paletteScroll;
    private Node selected;
    private String hint = "";

    // перетаскивание
    private Node dragNode;
    private double dragDx, dragDy;
    private boolean panning;
    private Node wireNode;
    private Port wirePort;
    private boolean wireFromOutput;
    private double wireX, wireY;

    // правка поля
    private Node editNode;
    private Param editParam;
    private String editBuf = "";
    private boolean editName;

    private boolean openList;
    private NodeGraph.Result codeResult;

    private record Btn(int x, int y, int w, int h, Runnable left, Runnable right) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private record PortHit(Node node, Port port, boolean output, int x, int y) {}
    private record FieldHit(Node node, Param param, int x, int y, int w) {}
    private record NodeHit(Node node, int x, int y, int w, int h) {}

    private final List<Btn> btns = new ArrayList<>(), palette = new ArrayList<>();
    private final List<PortHit> ports = new ArrayList<>();
    private final List<FieldHit> fields = new ArrayList<>();
    private final List<NodeHit> nodeHits = new ArrayList<>();
    private final List<int[]> closeBoxes = new ArrayList<>();
    private final List<Node> closeNodes = new ArrayList<>();

    public NodeEditorScreen(Screen parent, String initial) {
        super(Text.literal("Редактор нод"));
        this.parent = parent;
        if (initial != null) load(initial);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void close() { client.setScreen(parent); }

    // ---------------- файлы ----------------
    private void load(String name) {
        NodeGraph g = NodeGraphIO.load(name);
        if (g == null) { Toasts.push("Не удалось открыть " + name); return; }
        graph = g;
        base = name;
        dirty = false;
        selected = null;
        panX = 20;
        panY = 20;
        changed(false);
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
        selected = null;
        changed(false);
    }

    private void changed(boolean markDirty) {
        if (markDirty) { dirty = true; closeArmed = false; }
        codeResult = graph.generate();
    }

    // ---------------- ввод ----------------
    @Override
    public boolean charTyped(char c, int mods) {
        if ((editParam != null || editName) && c >= 32 && c != 127) {
            if (editBuf.length() < 120) editBuf += c;
            return true;
        }
        return false;
    }

    private void commitEdit() {
        if (editName) { graph.name = editBuf.isBlank() ? graph.name : editBuf.strip(); changed(true); }
        else if (editParam != null && editNode != null) { editNode.params.put(editParam.id, editBuf); changed(true); }
        editName = false;
        editParam = null;
        editNode = null;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (editParam != null || editName) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { commitEdit(); return true; }
            if (key == GLFW.GLFW_KEY_ESCAPE) { editParam = null; editName = false; editNode = null; return true; }
            if (key == GLFW.GLFW_KEY_BACKSPACE && !editBuf.isEmpty()) { editBuf = editBuf.substring(0, editBuf.length() - 1); return true; }
            if (ctrl && key == GLFW.GLFW_KEY_V) { String cb = client.keyboard.getClipboard(); if (cb != null) editBuf = (editBuf + cb.replace("\n", " ")).substring(0, Math.min(120, editBuf.length() + cb.length())); return true; }
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_S) { save(); return true; }
        if (key == GLFW.GLFW_KEY_DELETE && selected != null) { graph.remove(selected); selected = null; changed(true); return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (openList) { openList = false; return true; }
            if (dirty && !closeArmed) { closeArmed = true; Toasts.push("Есть несохранённые изменения. Esc ещё раз — выйти без сохранения"); return true; }
            close();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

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

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (editParam != null || editName) commitEdit();
        if (openList) {
            for (Btn b : btns) if (b.in(mx, my)) { b.left.run(); return true; }
            openList = false;
            return true;
        }
        for (Btn b : btns) if (b.in(mx, my)) { if (button == 1 && b.right != null) b.right.run(); else b.left.run(); return true; }
        for (Btn b : palette) if (b.in(mx, my)) { b.left.run(); return true; }
        if (!onCanvas(mx, my)) return super.mouseClicked(mx, my, button);

        // удалить блок крестиком
        for (int i = 0; i < closeBoxes.size(); i++) {
            int[] c = closeBoxes.get(i);
            if (mx >= c[0] && mx < c[0] + 10 && my >= c[1] && my < c[1] + 10) {
                Node n = closeNodes.get(i);
                graph.remove(n);
                if (selected == n) selected = null;
                changed(true);
                return true;
            }
        }
        // порты
        for (int i = ports.size() - 1; i >= 0; i--) {
            PortHit p = ports.get(i);
            if (Math.abs(mx - p.x) <= 6 && Math.abs(my - p.y) <= 6) {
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
            dragNode = n;
            dragDx = mx - (n.x + panX);
            dragDy = my - (n.y + panY);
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
            default:
                editNode = f.node;
                editParam = p;
                editBuf = cur;
        }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragNode != null) {
            dragNode.x = mx - dragDx - panX;
            dragNode.y = my - dragDy - panY;
            dirty = true;
            return true;
        }
        if (panning) { panX += dx; panY += dy; return true; }
        if (wireNode != null) { wireX = mx; wireY = my; return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (wireNode != null) {
            for (int i = ports.size() - 1; i >= 0; i--) {
                PortHit p = ports.get(i);
                if (p.node == wireNode || Math.abs(mx - p.x) > 8 || Math.abs(my - p.y) > 8) continue;
                if (wireFromOutput && !p.output) {
                    if (graph.connect(wireNode.id, wirePort.id, p.node.id, p.port.id)) { changed(true); hint = ""; }
                    else hint = "Эти порты не соединить (поток — с потоком, значение — со значением)";
                } else if (!wireFromOutput && p.output) {
                    if (graph.connect(p.node.id, p.port.id, wireNode.id, wirePort.id)) { changed(true); hint = ""; }
                    else hint = "Эти порты не соединить (поток — с потоком, значение — со значением)";
                }
                break;
            }
        }
        wireNode = null;
        dragNode = null;
        panning = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (mx < PALETTE + 8) { paletteScroll = Math.max(0, paletteScroll - v * 20); return true; }
        panY += v * 24;
        return true;
    }

    // ---------------- раскладка блока ----------------
    private record RowDef(Port left, Port right, Param field) {}

    private List<RowDef> rows(Node n) {
        Type t = n.def();
        List<RowDef> r = new ArrayList<>();
        List<Port> outs = new ArrayList<>(t.out);
        Set<String> portParams = new HashSet<>();
        for (Port p : t.in) if (p.ptype != null) portParams.add(p.id);
        boolean mergedFirst = false;
        for (Port p : t.in) {
            if (p.flow) {
                Port o = outs.isEmpty() || !outs.get(0).flow ? null : outs.remove(0);
                r.add(new RowDef(p, o, null));
                mergedFirst = true;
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
            case NodeTypes.LOGIC: return 0xFF9B7BFF;
            case NodeTypes.ACTION: return 0xFF4C8DFF;
            case NodeTypes.DRAW: return 0xFF3CC8A0;
            default: return 0xFF7C8190;
        }
    }

    // ---------------- отрисовка ----------------
    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        TextRenderer tr = textRenderer;
        btns.clear();
        palette.clear();
        ports.clear();
        fields.clear();
        nodeHits.clear();
        closeBoxes.clear();
        closeNodes.clear();
        if (codeResult == null) codeResult = graph.generate();

        ctx.fill(0, 0, width, height, 0xE00B0B0E);
        Render2D.round(ctx, 6, 6, width - 12, height - 12, Theme.bg());

        // ---- верхняя полоса ----
        String nameShown = editName ? editBuf + (System.currentTimeMillis() / 500 % 2 == 0 ? "|" : "") : graph.name;
        int nw = Math.max(110, Math.min(220, tr.getWidth(nameShown) + 16));
        Render2D.round(ctx, 16, 9, nw, 15, editName ? Theme.CARD_HI : Theme.CARD);
        ctx.drawText(tr, tr.trimToWidth(nameShown, nw - 10), 21, 13, Theme.TEXT, false);
        btns.add(new Btn(16, 9, nw, 15, () -> { editName = true; editBuf = graph.name; }, null));
        if (dirty) ctx.drawText(tr, "●", 16 + nw + 6, 13, 0xFFFFC840, false);

        int x = width - 16;
        x = topBtn(ctx, tr, mx, my, x, showCode ? "Код: вкл" : "Код: выкл", () -> showCode = !showCode);
        x = topBtn(ctx, tr, mx, my, x, "Открыть", () -> openList = !openList);
        x = topBtn(ctx, tr, mx, my, x, "Новый", this::fresh);
        x = topBtn(ctx, tr, mx, my, x, "Сохранить  Ctrl+S", this::save);
        x = topBtn(ctx, tr, mx, my, x, "Редактор кода", () -> {
            if (dirty) { Toasts.push("Сначала сохрани (Ctrl+S)"); return; }
            client.setScreen(new ScriptEditorScreen(this, base == null ? null : base + ".js"));
        });

        // ---- палитра ----
        int py = TOP + 6;
        Render2D.round(ctx, 10, py, PALETTE, height - py - 12, Theme.sidebar());
        ctx.enableScissor(10, py, 10 + PALETTE, height - 12);
        int yy = (int) (py + 4 - paletteScroll);
        String lastCat = "";
        for (Type t : NodeTypes.all()) {
            if (!t.cat.equals(lastCat)) {
                lastCat = t.cat;
                yy += 4;
                ctx.fill(16, yy + 3, 20, yy + 7, catColor(t.cat));
                ctx.drawText(tr, t.cat.toUpperCase(Locale.ROOT), 25, yy, Theme.TEXT_DIM, false);
                yy += 12;
            }
            boolean hov = mx >= 12 && mx < 10 + PALETTE - 2 && my >= yy && my < yy + 13 && my >= py && my < height - 12;
            if (hov) ctx.fill(12, yy, 10 + PALETTE - 2, yy + 13, Theme.CARD_HI);
            ctx.drawText(tr, tr.trimToWidth(t.title, PALETTE - 22), 20, yy + 3, Theme.TEXT, false);
            Type tt = t;
            palette.add(new Btn(12, Math.max(yy, py), PALETTE - 4, 13, () -> addNode(tt), null));
            yy += 14;
        }
        ctx.disableScissor();

        // ---- холст ----
        int cx0 = PALETTE + 16, cy0 = TOP + 6, cx1 = (showCode ? width - codeW() - 6 : width - 10), cy1 = height - 12;
        Render2D.round(ctx, cx0, cy0, cx1 - cx0, cy1 - cy0, 0xFF101015);
        ctx.enableScissor(cx0, cy0, cx1, cy1);
        // сетка из точек
        int step = 24;
        int gx0 = (int) (((panX % step) + step) % step), gy0 = (int) (((panY % step) + step) % step);
        for (int gx = cx0 + gx0; gx < cx1; gx += step) for (int gy = cy0 + gy0; gy < cy1; gy += step) ctx.fill(gx, gy, gx + 1, gy + 1, 0xFF23232B);

        // блоки (раскладка + провода считаются по тем же координатам)
        Map<Integer, int[]> heights = new HashMap<>();
        for (Node n : graph.nodes) drawNode(ctx, tr, n, mx, my, heights);
        // провода поверх блоков, но под курсором
        for (Link l : graph.links) {
            PortHit a = findPort(l.from, l.fromPort, true), b = findPort(l.to, l.toPort, false);
            if (a == null || b == null) continue;
            boolean flow = a.port.flow;
            wire(ctx, a.x, a.y, b.x, b.y, flow ? 0xFFE8E8EE : catColor(a.node.def().cat) | 0xFF000000);
        }
        if (wireNode != null) {
            PortHit a = findPort(wireNode.id, wirePort.id, wireFromOutput);
            if (a != null) wire(ctx, wireFromOutput ? a.x : (int) wireX, wireFromOutput ? a.y : (int) wireY, wireFromOutput ? (int) wireX : a.x, wireFromOutput ? (int) wireY : a.y, 0xFFFFC840);
        }
        if (graph.nodes.isEmpty()) {
            ctx.drawText(tr, "Пусто. Выбери блок слева — начни с «Событие».", cx0 + 16, cy0 + 16, Theme.TEXT_DIM, false);
            ctx.drawText(tr, "Тяни от кружка к кружку, чтобы соединить. ПКМ по кружку — убрать провод.", cx0 + 16, cy0 + 30, Theme.TEXT_DIM, false);
        }
        ctx.disableScissor();

        // ---- нижняя строка ----
        String status = hint;
        if (status.isEmpty() && codeResult != null && !codeResult.warnings.isEmpty()) status = "⚠ " + codeResult.warnings.get(0);
        if (!status.isEmpty()) ctx.drawText(tr, tr.trimToWidth(status, cx1 - cx0 - 16), cx0 + 8, cy1 - 12, 0xFFFFA860, false);

        // ---- код ----
        if (showCode) {
            int kx = width - codeW() - 2, kw = codeW() - 8;
            Render2D.round(ctx, kx, cy0, kw, cy1 - cy0, 0xFF0E0E12);
            ctx.enableScissor(kx, cy0, kx + kw, cy1);
            int ly = cy0 + 6;
            ctx.drawText(tr, "Получится такой скрипт:", kx + 8, ly, Theme.TEXT_DIM, false);
            ly += 14;
            for (String line : codeResult.code.split("\n")) {
                if (ly > cy1 - 10) break;
                ctx.drawText(tr, tr.trimToWidth(line, kw - 14), kx + 8, ly, 0xFFC8C8D0, false);
                ly += 10;
            }
            ctx.disableScissor();
        }

        // ---- список «Открыть» ----
        if (openList) {
            List<String> list = NodeGraphIO.list();
            int w = 190, hgt = 8 + Math.max(1, list.size()) * 15, ox = width - 16 - w, oy = 28;
            Render2D.round(ctx, ox, oy, w, hgt, Theme.CARD);
            if (list.isEmpty()) ctx.drawText(tr, "Сохранённых графов нет", ox + 8, oy + 8, Theme.TEXT_DIM, false);
            for (int i = 0; i < list.size(); i++) {
                String nm = list.get(i);
                int ry = oy + 4 + i * 15;
                boolean hov = mx >= ox && mx < ox + w && my >= ry && my < ry + 15;
                if (hov) ctx.fill(ox + 2, ry, ox + w - 2, ry + 15, Theme.CARD_HI);
                ctx.drawText(tr, tr.trimToWidth(nm, w - 16), ox + 8, ry + 4, Theme.TEXT, false);
                btns.add(0, new Btn(ox, ry, w, 15, () -> {
                    openList = false;
                    if (dirty) { Toasts.push("Сначала сохрани (Ctrl+S)"); return; }
                    load(nm);
                }, null));
            }
        }
        super.render(ctx, mx, my, delta);
    }

    private PortHit findPort(int nodeId, String portId, boolean output) {
        for (PortHit p : ports) if (p.node.id == nodeId && p.port.id.equals(portId) && p.output == output) return p;
        return null;
    }

    private void addNode(Type t) {
        int cx0 = PALETTE + 16, cy0 = TOP + 6;
        double x = cx0 + 30 - panX + (graph.nodes.size() % 6) * 22, y = cy0 + 30 - panY + (graph.nodes.size() % 6) * 22;
        Node n = graph.add(t.id, Math.round(x / 4) * 4, Math.round(y / 4) * 4);
        selected = n;
        changed(true);
    }

    private int topBtn(DrawContext ctx, TextRenderer tr, int mx, int my, int right, String label, Runnable a) {
        int w = tr.getWidth(label) + 14, x = right - w;
        Btn b = new Btn(x, 9, w, 15, a, null);
        btns.add(b);
        Render2D.round(ctx, x, 9, w, 15, b.in(mx, my) && !openList ? Theme.CARD_HI : Theme.CARD);
        ctx.drawText(tr, label, x + 7, 13, Theme.TEXT, false);
        return x - 6;
    }

    private void drawNode(DrawContext ctx, TextRenderer tr, Node n, int mx, int my, Map<Integer, int[]> heights) {
        Type t = n.def();
        List<RowDef> rows = rows(n);
        int x = (int) (n.x + panX), y = (int) (n.y + panY);
        int h = HEAD + rows.size() * ROW + 6;
        int col = catColor(t.cat);
        boolean sel = n == selected;
        Render2D.round(ctx, x - 1, y - 1, NODE_W + 2, h + 2, sel ? 0xFFFFFFFF : 0xFF2A2A33);
        Render2D.round(ctx, x, y, NODE_W, h, Theme.CARD);
        ctx.fill(x + 2, y + 1, x + NODE_W - 2, y + HEAD, col & 0x00FFFFFF | 0xFF000000);
        ctx.drawText(tr, tr.trimToWidth(t.title, NODE_W - 24), x + 7, y + 4, 0xFF111114, false);
        // крестик
        ctx.drawText(tr, "×", x + NODE_W - 12, y + 4, 0xFF111114, false);
        closeBoxes.add(new int[]{x + NODE_W - 14, y + 3});
        closeNodes.add(n);
        nodeHits.add(new NodeHit(n, x, y, NODE_W, h));

        int ry = y + HEAD + 2;
        for (RowDef r : rows) {
            int cy = ry + ROW / 2 - 1;
            if (r.left != null) {
                Link l = graph.linkInto(n.id, r.left.id);
                drawPort(ctx, x, cy, r.left, col);
                ports.add(new PortHit(n, r.left, false, x, cy));
                if (!r.left.flow) {
                    if (l == null && r.field != null) {
                        fields.add(new FieldHit(n, r.field, x + 10, ry, NODE_W - 20));
                        drawField(ctx, tr, n, r.field, x + 10, ry, NODE_W - 20, mx, my);
                    } else ctx.drawText(tr, tr.trimToWidth(r.left.label, NODE_W - 24), x + 10, ry + 2, Theme.TEXT_DIM, false);
                }
            } else if (r.field != null) {
                fields.add(new FieldHit(n, r.field, x + 8, ry, NODE_W - 16));
                drawField(ctx, tr, n, r.field, x + 8, ry, NODE_W - 16, mx, my);
            }
            if (r.right != null) {
                drawPort(ctx, x + NODE_W, cy, r.right, col);
                ports.add(new PortHit(n, r.right, true, x + NODE_W, cy));
                String lab = r.right.label;
                if (!lab.isEmpty()) ctx.drawText(tr, lab, x + NODE_W - 10 - tr.getWidth(lab), ry + 2, Theme.TEXT_DIM, false);
            }
            ry += ROW;
        }
        heights.put(n.id, new int[]{h});
    }

    private void drawPort(DrawContext ctx, int x, int y, Port p, int col) {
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

    private void drawField(DrawContext ctx, TextRenderer tr, Node n, Param p, int x, int y, int w, int mx, int my) {
        boolean editing = editParam == p && editNode == n;
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + ROW - 1;
        Render2D.round(ctx, x, y, w, ROW - 2, editing ? 0xFF2D2D38 : hov ? 0xFF24242D : 0xFF1A1A21);
        String val = editing ? editBuf + (System.currentTimeMillis() / 500 % 2 == 0 ? "|" : "") : n.param(p.id);
        if (p.type.equals("bool")) val = val.equals("true") ? "да" : "нет";
        if (val.isEmpty() && !editing) val = "…";
        String label = p.label + ": ";
        int lw = tr.getWidth(label);
        ctx.drawText(tr, tr.trimToWidth(label, w - 30), x + 4, y + 2, Theme.TEXT_DIM, false);
        ctx.drawText(tr, tr.trimToWidth(val, Math.max(10, w - lw - 8)), x + 4 + lw, y + 2, Theme.TEXT, false);
    }

    private void wire(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        double dx = Math.max(40, Math.abs(x2 - x1) * 0.5);
        double c1x = x1 + dx, c2x = x2 - dx;
        int steps = (int) Math.max(12, (Math.abs(x2 - x1) + Math.abs(y2 - y1)) / 3);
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

    private void line(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        int n = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        if (n == 0) { ctx.fill(x1, y1, x1 + 2, y1 + 2, color); return; }
        for (int i = 0; i <= n; i++) {
            int x = x1 + (x2 - x1) * i / n, y = y1 + (y2 - y1) * i / n;
            ctx.fill(x, y, x + 2, y + 2, color);
        }
    }
}
