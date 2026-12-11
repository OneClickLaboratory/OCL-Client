package dev.ocl.client.gui;

import dev.ocl.client.ui.UiGraph;
import dev.ocl.client.ui.UiManager;
import dev.ocl.client.ui.UiNodeTypes;
import dev.ocl.client.ui.UiNodeTypes.Kind;
import dev.ocl.client.ui.UiNodeTypes.Prop;
import dev.ocl.client.ui.UiRuntime;
import dev.ocl.client.ui.UiScreens;
import dev.ocl.client.ui.UiVars;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Редактор интерфейса: блоки-графы, как в Graphs, но вместо кода они описывают вид окна.
 * Слева — набор блоков, в центре — холст, справа — свойства выбранного блока.
 */
public final class UiEditorScreen extends OclScreen {
    private static final int TOP = 26, PAL = 116, INS = 206, NW = 128, NH = 34;

    private record Hit(int x, int y, int w, int h, Runnable run, Runnable alt) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Screen parent;
    private final String id;
    private final UiGraph g;
    private final List<Hit> hits = new ArrayList<>();

    private UiGraph.Node selected, dragNode;
    private double panX = 30, panY = 20, dragDx, dragDy, palScroll, insScroll;
    private boolean panning;
    private UiGraph.Node linkFrom;          // тянем связь от выхода этого блока
    private UiGraph.Node linkToChild;       // тянем связь от входа этого блока (к родителю)
    private int mx, my;
    private String editKey;
    private final StringBuilder buf = new StringBuilder();
    private boolean preview;
    private final UiRuntime.State previewState = new UiRuntime.State();

    public UiEditorScreen(Screen parent, String id) {
        super(Component.literal("Интерфейс"));
        this.parent = parent;
        this.id = id;
        this.g = UiManager.graphOrCreate(id);
        this.selected = g.root();
    }

    // ------------------------------------------------------------------ служебное

    private void save() { UiManager.save(g); }

    @Override
    public void removed() { save(); }

    @Override
    public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }

    private int cx(UiGraph.Node n) { return PAL + (int) (n.ex + panX); }
    private int cy(UiGraph.Node n) { return TOP + (int) (n.ey + panY); }

    private void hit(int x, int y, int w, int h, Runnable run) { hits.add(new Hit(x, y, w, h, run, null)); }

    private boolean button(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String label, boolean accent, Runnable run) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, accent ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? Theme.CARD_HI : Theme.CARD);
        String t = font.plainSubstrByWidth(label, w - 6);
        ctx.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
        hit(x, y, w, h, run);
        return hov;
    }

    private static String summary(UiGraph.Node n) {
        switch (n.type) {
            case "text": return n.get("text");
            case "button": return n.get("label");
            case "slots": return n.get("group") + " ×" + n.get("cols");
            case "panel": return n.get("layout") + " " + n.get("w") + "×" + n.get("h");
            case "widget": return n.get("bind");
            case "image": return n.get("src");
            case "modules": return n.get("category");
            case "bar": return n.get("value") + "/" + n.get("max");
            default: return "";
        }
    }

    // ------------------------------------------------------------------ рисование

    @Override
    public void render(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        mx = mouseX; my = mouseY;
        hits.clear();
        if (preview) { renderPreview(ctx); return; }

        ctx.fill(0, 0, width, height, 0xFF0C0C10);
        drawCanvas(ctx);
        drawPalette(ctx);
        drawInspector(ctx);
        drawTopBar(ctx);
    }

    private void drawTopBar(GuiGraphicsExtractor ctx) {
        ctx.fill(0, 0, width, TOP, Theme.sidebar());
        UiScreens.Def d = UiScreens.def(id);
        ctx.text(font, "Интерфейс: " + (d == null ? id : d.title()), 8, 9, Theme.TEXT, true);
        int x = width - 6;
        x -= 70; button(ctx, x, 4, 70, 18, "Назад", false, this::onClose);
        x -= 74; button(ctx, x, 4, 70, 18, "Сохранить", false, () -> { save(); Toasts.push("Интерфейс сохранён"); });
        x -= 86; button(ctx, x, 4, 82, 18, "Просмотр", true, () -> preview = true);
        x -= 112; button(ctx, x, 4, 108, 18, "Расставить блоки", false, () -> g.autoLayout());
        x -= 66; button(ctx, x, 4, 62, 18, "Сброс", false, () -> { UiManager.reset(id); selected = null; Toasts.push("Скин сброшен"); onClose(); });
        boolean on = UiManager.isEnabled(id);
        x -= 96; button(ctx, x, 4, 92, 18, on ? "Скин: ВКЛ" : "Скин: ВЫКЛ", on, () -> UiManager.setEnabled(id, !UiManager.isEnabled(id)));
    }

    private void drawPalette(GuiGraphicsExtractor ctx) {
        ctx.fill(0, TOP, PAL, height, Theme.sidebar());
        ctx.text(font, "Блоки", 8, TOP + 6, Theme.TEXT_DIM, false);
        ctx.enableScissor(0, TOP + 18, PAL, height);
        int y = TOP + 20 - (int) palScroll;
        for (UiNodeTypes.Type t : UiNodeTypes.all()) {
            if (t.id.equals("screen")) continue;
            boolean hov = mx < PAL && my >= y && my < y + 20 && my >= TOP + 18;
            Render2D.round(ctx, 6, y, PAL - 12, 18, hov ? Theme.CARD_HI : Theme.CARD);
            ctx.fill(6, y + 2, 9, y + 16, t.color);
            ctx.text(font, font.plainSubstrByWidth(t.title, PAL - 30), 14, y + 5, Theme.TEXT, false);
            final UiNodeTypes.Type tt = t;
            if (my >= TOP + 18) hit(6, y, PAL - 12, 18, () -> addNode(tt.id));
            y += 21;
        }
        ctx.disableScissor();
    }

    private void drawCanvas(GuiGraphicsExtractor ctx) {
        int x1 = PAL, x2 = width - INS;
        ctx.enableScissor(x1, TOP, x2, height);
        // сетка
        int gs = 24;
        int ox = (int) (panX % gs), oy = (int) (panY % gs);
        for (int x = x1 + ox; x < x2; x += gs) ctx.fill(x, TOP, x + 1, height, 0x14FFFFFF);
        for (int y = TOP + oy; y < height; y += gs) ctx.fill(x1, y, x2, y + 1, 0x14FFFFFF);

        // связи
        for (UiGraph.Link l : g.links) {
            UiGraph.Node p = g.node(l.parent), c = g.node(l.child);
            if (p == null || c == null) continue;
            elbow(ctx, cx(p) + NW / 2, cy(p) + NH, cx(c) + NW / 2, cy(c), 0xFF5A5A68);
        }
        if (linkFrom != null) elbow(ctx, cx(linkFrom) + NW / 2, cy(linkFrom) + NH, mx, my, Theme.ACCENT);
        if (linkToChild != null) elbow(ctx, mx, my, cx(linkToChild) + NW / 2, cy(linkToChild), Theme.ACCENT);

        // блоки
        for (UiGraph.Node n : g.nodes) {
            UiNodeTypes.Type t = n.def();
            if (t == null) continue;
            int x = cx(n), y = cy(n);
            boolean sel = n == selected;
            Render2D.round(ctx, x, y, NW, NH, 0xFF1D1D23);
            ctx.fill(x + 1, y, x + NW - 1, y + 13, t.color & 0xFFCCCCCC | 0xFF000000);
            ctx.text(font, font.plainSubstrByWidth(t.title, NW - 8), x + 4, y + 3, 0xFF101014, false);
            ctx.text(font, font.plainSubstrByWidth(summary(n), NW - 8), x + 4, y + 19, Theme.TEXT_DIM, false);
            if (sel) Render2D.outline(ctx, x, y, NW, NH, Theme.ACCENT);
            if (!n.type.equals("screen")) port(ctx, x + NW / 2, y, parentHint(n));
            if (t.container) port(ctx, x + NW / 2, y + NH, true);
        }
        ctx.disableScissor();
    }

    private boolean parentHint(UiGraph.Node n) { return g.parentOf(n.id) != null; }

    private void port(GuiGraphicsExtractor ctx, int px, int py, boolean filled) {
        boolean hov = Math.abs(mx - px) < 6 && Math.abs(my - py) < 6;
        ctx.fill(px - 4, py - 4, px + 4, py + 4, hov ? Theme.ACCENT : 0xFF8A8A94);
        if (!filled) ctx.fill(px - 2, py - 2, px + 2, py + 2, 0xFF1D1D23);
    }

    private void elbow(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int color) {
        int ym = (y1 + y2) / 2;
        ctx.fill(x1, Math.min(y1, ym), x1 + 1, Math.max(y1, ym) + 1, color);
        ctx.fill(Math.min(x1, x2), ym, Math.max(x1, x2) + 1, ym + 1, color);
        ctx.fill(x2, Math.min(ym, y2), x2 + 1, Math.max(ym, y2) + 1, color);
    }

    private void drawInspector(GuiGraphicsExtractor ctx) {
        int x = width - INS;
        ctx.fill(x, TOP, width, height, Theme.sidebar());
        UiGraph.Node n = selected;
        if (n == null || n.def() == null) {
            ctx.text(font, "Выбери блок на холсте", x + 8, TOP + 10, Theme.TEXT_DIM, false);
            return;
        }
        UiNodeTypes.Type t = n.def();
        int y = TOP + 8;
        ctx.fill(x + 8, y, x + 11, y + 10, t.color);
        ctx.text(font, t.title + "  #" + n.id, x + 15, y + 1, Theme.TEXT, true);
        y += 16;
        for (FormattedCharSequence line : font.split(Component.literal(t.hint), INS - 16)) {
            ctx.text(font, line, x + 8, y, Theme.TEXT_DIM, false);
            y += 10;
        }
        y += 4;

        int listTop = y;
        ctx.enableScissor(x, listTop, width, height - 44);
        y -= (int) insScroll;
        for (Prop p : t.props) {
            drawProp(ctx, n, p, x + 8, y, INS - 16, listTop, height - 44);
            y += 26;
        }
        ctx.disableScissor();

        // нижние кнопки
        int by = height - 40;
        boolean notRoot = !n.type.equals("screen");
        if (notRoot) {
            button(ctx, x + 8, by, 44, 14, "▲", false, () -> moveOrder(n, -1));
            button(ctx, x + 56, by, 44, 14, "▼", false, () -> moveOrder(n, 1));
            button(ctx, x + 104, by, INS - 112, 14, "Отвязать", false, () -> g.unlink(n.id));
            button(ctx, x + 8, by + 18, INS - 16, 16, "Удалить блок", false, () -> { g.remove(n.id); selected = g.root(); });
        } else {
            ctx.text(font, "Корень удалить нельзя", x + 8, by + 4, Theme.TEXT_DIM, false);
        }
    }

    private void drawProp(GuiGraphicsExtractor ctx, UiGraph.Node n, Prop p, int x, int y, int w, int clipTop, int clipBottom) {
        if (y + 24 < clipTop || y > clipBottom) return;
        ctx.text(font, font.plainSubstrByWidth(p.label, w), x, y, Theme.TEXT_DIM, false);
        int by = y + 10;
        boolean editing = p.key.equals(editKey);
        boolean hov = mx >= x && mx < x + w && my >= by && my < by + 13 && my >= clipTop && my < clipBottom;
        Render2D.round(ctx, x, by, w, 13, editing ? 0xFF2C2C38 : hov ? Theme.CARD_HI : Theme.CARD);
        String v = editing ? buf + (System.currentTimeMillis() / 450 % 2 == 0 ? "_" : "") : n.get(p.key);
        int tx = x + 4;
        if (p.kind == Kind.COLOR) {
            ctx.fill(x + w - 14, by + 2, x + w - 3, by + 11, UiRuntime.color(editing ? buf.toString() : n.get(p.key), 0));
            Render2D.outline(ctx, x + w - 14, by + 2, 11, 9, 0xFF5A5A68);
        }
        if (p.kind == Kind.BOOL) {
            boolean on = n.bool(p.key);
            v = on ? "да" : "нет";
            Render2D.round(ctx, x, by, w, 13, on ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD);
        }
        ctx.text(font, font.plainSubstrByWidth(v, w - (p.kind == Kind.COLOR ? 22 : 8)), tx, by + 3, Theme.TEXT, false);
        if (my >= clipTop && my < clipBottom) hits.add(new Hit(x, by, w, 13, () -> propClick(n, p, 1), () -> propClick(n, p, -1)));
    }


    // ------------------------------------------------------------------ правки

    private void propClick(UiGraph.Node n, Prop p, int dir) {
        switch (p.kind) {
            case BOOL -> { n.p.put(p.key, n.bool(p.key) ? "0" : "1"); save(); }
            case ENUM -> {
                String[] o = p.options;
                if (o == null || o.length == 0) return;
                int i = 0;
                String cur = n.get(p.key);
                for (int k = 0; k < o.length; k++) if (o[k].equals(cur)) i = k;
                n.p.put(p.key, o[(i + dir + o.length) % o.length]);
                save();
            }
            default -> {
                editKey = p.key;
                buf.setLength(0);
                buf.append(n.get(p.key));
            }
        }
    }

    private void commitEdit() {
        if (editKey != null && selected != null) {
            selected.p.put(editKey, buf.toString());
            save();
        }
        editKey = null;
    }

    private void moveOrder(UiGraph.Node n, int dir) {
        UiGraph.Link mine = null;
        for (UiGraph.Link l : g.links) if (l.child == n.id) mine = l;
        if (mine == null) return;
        int i = g.links.indexOf(mine), j = i + dir;
        while (j >= 0 && j < g.links.size() && g.links.get(j).parent != mine.parent) j += dir;
        if (j < 0 || j >= g.links.size()) return;
        java.util.Collections.swap(g.links, i, j);
        save();
    }

    private void addNode(String type) {
        commitEdit();
        UiGraph.Node parentNode = selected != null && selected.def() != null && selected.def().container ? selected : g.root();
        int kids = g.children(parentNode.id).size();
        UiGraph.Node n = g.add(type, parentNode.ex + kids * 150, parentNode.ey + 74);
        g.link(parentNode.id, n.id);
        selected = n;
        save();
    }

    private UiGraph.Node nodeAt(double x, double y) {
        for (int i = g.nodes.size() - 1; i >= 0; i--) {
            UiGraph.Node n = g.nodes.get(i);
            if (x >= cx(n) && x < cx(n) + NW && y >= cy(n) && y < cy(n) + NH) return n;
        }
        return null;
    }

    // ------------------------------------------------------------------ превью

    private void renderPreview(GuiGraphicsExtractor ctx) {
        ctx.fill(0, 0, width, height, 0xFF202028);
        UiRuntime.Env env = new UiRuntime.Env();
        env.sw = width; env.sh = height; env.mx = mx; env.my = my;
        env.textW = font::width;
        env.vars = UiVars.sample("Название окна");
        env.counts = UiScreens.mockCounts(id);
        env.preview = true;
        env.dim = true;
        UiRuntime.Layout lay = UiRuntime.layout(g, env);
        UiRuntime.draw(ctx, font, g, lay, env, previewState);
        ctx.text(font, "Просмотр (слоты — синие метки). Esc или клик — назад к редактору", 8, 6, Theme.TEXT_DIM, true);
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double x = oclClick.x(); double y = oclClick.y(); int button = oclClick.button();
        if (preview) { preview = false; return true; }
        if (editKey != null) {
            // клик по другой строке сначала сохраняет введённое
            commitEdit();
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(x, y)) {
                (button == 1 && h.alt != null ? h.alt : h.run).run();
                return true;
            }
        }
        if (x < PAL || x >= width - INS || y < TOP) return super.mouseClicked(oclClick, oclDbl);

        UiGraph.Node hitNode = nodeAt(x, y);
        if (button == 0) {
            for (int i = g.nodes.size() - 1; i >= 0; i--) {
                UiGraph.Node n = g.nodes.get(i);
                if (n.def() == null) continue;
                if (n.def().container && Math.abs(x - (cx(n) + NW / 2)) < 7 && Math.abs(y - (cy(n) + NH)) < 7) { linkFrom = n; selected = n; return true; }
                if (!n.type.equals("screen") && Math.abs(x - (cx(n) + NW / 2)) < 7 && Math.abs(y - cy(n)) < 7) { linkToChild = n; selected = n; return true; }
            }
            if (hitNode != null) {
                selected = hitNode;
                dragNode = hitNode;
                dragDx = x - cx(hitNode);
                dragDy = y - cy(hitNode);
                insScroll = 0;
                return true;
            }
            panning = true;
            return true;
        }
        if (button == 1 && hitNode != null && !hitNode.type.equals("screen")) {
            g.remove(hitNode.id);
            if (selected == hitNode) selected = g.root();
            save();
            return true;
        }
        panning = true;
        return true;
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent oclClick, double oclDx, double oclDy) { double x = oclClick.x(); double y = oclClick.y(); int button = oclClick.button(); double dx = oclDx; double dy = oclDy;
        if (dragNode != null) {
            dragNode.ex = x - PAL - panX - dragDx;
            dragNode.ey = y - TOP - panY - dragDy;
            return true;
        }
        if (panning) { panX += dx; panY += dy; return true; }
        return super.mouseDragged(oclClick, oclDx, oclDy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double x = oclClick.x(); double y = oclClick.y(); int button = oclClick.button();
        if (linkFrom != null) {
            UiGraph.Node target = nodeAt(x, y);
            if (target != null && target != linkFrom) {
                if (g.link(linkFrom.id, target.id)) save();
                else Toasts.push("Так связать нельзя");
            }
            linkFrom = null;
        }
        if (linkToChild != null) {
            UiGraph.Node target = nodeAt(x, y);
            if (target != null && target != linkToChild) {
                if (g.link(target.id, linkToChild.id)) save();
                else Toasts.push("Так связать нельзя");
            }
            linkToChild = null;
        }
        if (dragNode != null) save();
        dragNode = null;
        panning = false;
        return super.mouseReleased(oclClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (preview) return true;
        if (x < PAL) { palScroll = Math.max(0, palScroll - v * 20); return true; }
        if (x >= width - INS) { insScroll = Math.max(0, insScroll - v * 20); return true; }
        panY += v * 24;
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int key = oclKey.key(); int scan = oclKey.scancode(); int mods = oclKey.modifiers();
        if (preview) {
            if (key == GLFW.GLFW_KEY_ESCAPE) preview = false;
            return true;
        }
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (editKey != null) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { commitEdit(); return true; }
            if (key == GLFW.GLFW_KEY_ESCAPE) { editKey = null; return true; }
            if (key == GLFW.GLFW_KEY_BACKSPACE) { if (buf.length() > 0) buf.setLength(buf.length() - 1); return true; }
            if (ctrl && key == GLFW.GLFW_KEY_V && minecraft != null) { buf.append(minecraft.keyboardHandler.getClipboard()); return true; }
            return true;   // пока вводим текст, остальные клавиши не трогаем
        }
        if (ctrl && key == GLFW.GLFW_KEY_S) { save(); Toasts.push("Интерфейс сохранён"); return true; }
        if (key == GLFW.GLFW_KEY_DELETE && selected != null && !selected.type.equals("screen")) {
            g.remove(selected.id);
            selected = g.root();
            save();
            return true;
        }
        return super.keyPressed(oclKey);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent oclChar) { char chr = (char) oclChar.codepoint(); int mods = oclChar.modifiers();
        if (editKey != null && chr >= 32 && chr != 127) { buf.append(chr); return true; }
        return super.charTyped(oclChar);
    }
}
