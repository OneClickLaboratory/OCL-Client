package dev.ocl.client.gui;

import dev.ocl.client.anim.AnimDef;
import dev.ocl.client.anim.AnimEngine;
import dev.ocl.client.gui.maker.MakerScreen;
import dev.ocl.client.ui.UiAssets;
import dev.ocl.client.ui.UiGraph;
import dev.ocl.client.ui.UiManager;
import dev.ocl.client.ui.UiNodeTypes;
import dev.ocl.client.ui.UiNodeTypes.Kind;
import dev.ocl.client.ui.UiNodeTypes.Prop;
import dev.ocl.client.ui.UiRuntime;
import dev.ocl.client.ui.UiScreens;
import dev.ocl.client.ui.UiTemplates;
import dev.ocl.client.ui.UiText;
import dev.ocl.client.ui.UiVars;
import dev.ocl.client.ui.edit.LineEdit;
import dev.ocl.client.ui.edit.UiEdit;
import dev.ocl.client.ui.edit.UiSlotPlan;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Визуальный редактор интерфейса (WYSIWYG). Холст показывает окно ровно так, как его построит игра: тот же расчёт
 * раскладки и те же точки слотов. Блоки таскаются мышью, растягиваются за ручки, правятся справа; слои — слева.
 * Слоты настоящие: создавать и удалять их нельзя, двигать и растягивать — можно.
 */
public final class UiDesignerScreen extends OclScreen {
    private static final int TOP = 24, LEFT = 142, RIGHT = 214;
    private static final int[][] SIZES = {{0, 0}, {427, 240}, {320, 240}, {640, 360}, {854, 480}};
    private static final String[] SWATCH = {"#FFFFFFFF", "#FF000000", "#FF8B8B8B", "#FFC6C6C6", "#FF373737", "#FF4C8DFF", "#FFE04050",
            "#FF6FF0A8", "#FFE0A030", "#FFB388FF", "#F0141418", "#00000000"};

    private record Hit(int x, int y, int w, int h, Runnable run, Runnable alt) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Screen parent;
    private final String id;
    private final UiGraph g;
    private final UiEdit edit;
    private final UiRuntime.Env env = new UiRuntime.Env();
    private final UiRuntime.State st = new UiRuntime.State();
    private final List<Hit> hits = new ArrayList<>();

    private int sizeIdx = 0, vw, vh;
    private double zoom = 1, panX, panY;
    private boolean fitted;
    private int mx, my;
    private double insScroll, layScroll;

    // жесты на холсте
    private boolean panning, marquee;
    private double mqX, mqY, mqX2, mqY2;
    private long lastClickAt;
    private int lastClickId = -1;

    // ввод в поле свойства
    private String editKey;
    private final LineEdit line = new LineEdit();
    private List<UiEdit.Problem> problems = List.of();

    public UiDesignerScreen(Screen parent, String id) {
        super(Text.literal("Редактор интерфейса"));
        this.parent = parent;
        this.id = id;
        this.g = UiManager.graphOrCreate(id);
        this.edit = new UiEdit(g, this::layout);
        env.preview = true;
        env.slotMarks = false;
        env.dim = false;
    }

    // ------------------------------------------------------------------ служебное

    private UiRuntime.Layout layout() {
        env.sw = vw; env.sh = vh;
        env.textW = textRenderer::getWidth;
        env.styledW = UiText::width;
        UiScreens.Def d = UiScreens.def(id);
        env.vars = UiVars.sample(d == null ? id : d.title());
        env.counts = UiScreens.mockCounts(id);
        return UiRuntime.layout(g, env);
    }

    private void updateSize() {
        int[] s = SIZES[sizeIdx];
        vw = s[0] == 0 ? width : s[0];
        vh = s[1] == 0 ? height : s[1];
    }

    private void fit() {
        updateSize();
        double aw = width - LEFT - RIGHT - 24, ah = height - TOP - 24;
        zoom = Math.max(0.2, Math.min(4, Math.min(aw / vw, ah / vh)));
        panX = LEFT + 12 + (aw - vw * zoom) / 2;
        panY = TOP + 12 + (ah - vh * zoom) / 2;
        fitted = true;
    }

    private double vx(double sx) { return (sx - panX) / zoom; }
    private double vy(double sy) { return (sy - panY) / zoom; }

    private void save() { UiManager.save(g); }

    @Override
    public void init() { fitted = false; }

    @Override
    public void removed() { save(); }

    @Override
    public void close() { if (client != null) client.setScreen(parent); }

    @Override
    public boolean shouldPause() { return false; }

    private void hit(int x, int y, int w, int h, Runnable run) { hits.add(new Hit(x, y, w, h, run, null)); }

    private boolean button(DrawContext ctx, int x, int y, int w, int h, String label, boolean on, Runnable run) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, on ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? Theme.CARD_HI : Theme.CARD);
        String t = textRenderer.trimToWidth(label, w - 4);
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
        hit(x, y, w, h, run);
        return hov;
    }

    // ------------------------------------------------------------------ рисование

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        mx = mouseX; my = mouseY;
        hits.clear();
        if (!fitted) fit();
        updateSize();
        ctx.fill(0, 0, width, height, 0xFF0C0C10);
        drawStage(ctx);
        problems = edit.validate(env.counts, vw, vh);
        drawLeft(ctx);
        drawRight(ctx);
        drawTop(ctx);
        if (!edit.denied.isEmpty()) { Toasts.push(edit.denied); edit.denied = ""; }
    }

    private void drawStage(DrawContext ctx) {
        ctx.enableScissor(LEFT, TOP, width - RIGHT, height);
        Compat.push(ctx);
        Compat.translate(ctx, panX, panY, 0);
        Compat.scale(ctx, zoom, zoom, 1);

        ctx.fill(0, 0, vw, vh, 0xFF202028);
        int gs = edit.grid > 0 ? edit.grid : 0;
        if (gs > 0) for (int x = 0; x < vw; x += gs) ctx.fill(x, 0, x + 1, vh, 0x10FFFFFF);
        if (gs > 0) for (int y = 0; y < vh; y += gs) ctx.fill(0, y, vw, y + 1, 0x10FFFFFF);

        UiRuntime.Layout lay = layout();
        env.mx = (int) vx(mx); env.my = (int) vy(my);
        UiRuntime.draw(ctx, textRenderer, g, lay, env, st);
        drawSlotItems(ctx, lay);

        // выделение и ручки
        for (int idn : edit.sel) {
            UiRuntime.Item it = lay.byNode.get(idn);
            if (it == null || it.n.type.equals("screen")) continue;
            Render2D.outline(ctx, it.x - 1, it.y - 1, it.w + 2, it.h + 2, Theme.ACCENT);
        }
        UiGraph.Node p = edit.primary();
        if (p != null && edit.sel.size() == 1 && edit.resizable(p) && lay.byNode.get(p.id) != null) {
            UiEdit.Rect r = UiEdit.rectOf(lay.byNode.get(p.id));
            int[][] pts = {{r.x(), r.y()}, {r.x() + r.w() / 2, r.y()}, {r.r(), r.y()}, {r.r(), r.y() + r.h() / 2},
                    {r.r(), r.b()}, {r.x() + r.w() / 2, r.b()}, {r.x(), r.b()}, {r.x(), r.y() + r.h() / 2}};
            int hs = Math.max(2, (int) Math.round(3 / zoom));
            for (int[] q : pts) { ctx.fill(q[0] - hs, q[1] - hs, q[0] + hs, q[1] + hs, 0xFFFFFFFF); ctx.fill(q[0] - hs + 1, q[1] - hs + 1, q[0] + hs - 1, q[1] + hs - 1, Theme.ACCENT); }
        }
        for (UiEdit.Guide gd : edit.guides) {
            if (gd.vertical()) ctx.fill(gd.pos(), 0, gd.pos() + 1, vh, 0xFFFF4DA6);
            else ctx.fill(0, gd.pos(), vw, gd.pos() + 1, 0xFFFF4DA6);
        }
        if (marquee) {
            int x1 = (int) Math.min(mqX, mqX2), y1 = (int) Math.min(mqY, mqY2), x2 = (int) Math.max(mqX, mqX2), y2 = (int) Math.max(mqY, mqY2);
            ctx.fill(x1, y1, x2, y2, 0x304C8DFF);
            Render2D.outline(ctx, x1, y1, x2 - x1, y2 - y1, Theme.ACCENT);
        }
        Render2D.outline(ctx, -1, -1, vw + 2, vh + 2, 0xFF5A5A68);
        Compat.pop(ctx);
        ctx.disableScissor();
        ctx.drawText(textRenderer, vw + "×" + vh + "   " + (int) Math.round(zoom * 100) + "%", LEFT + 6, height - 12, Theme.TEXT_DIM, false);
    }

    /** Предметы рисуются в тех же точках, куда игра поставит настоящие слоты, — так видно, что всё совпадает. */
    private void drawSlotItems(DrawContext ctx, UiRuntime.Layout lay) {
        MinecraftClient mc = MinecraftClient.getInstance();
        for (UiSlotPlan.Cell c : UiSlotPlan.cells(lay)) {
            ItemStack s = sample(mc, c.group(), c.index());
            if (!s.isEmpty()) ctx.drawItem(s, c.slotX(), c.slotY());
        }
    }

    private static ItemStack sample(MinecraftClient mc, String group, int i) {
        if (mc.player != null) {
            if (group.equals("hotbar") && i < 9) return mc.player.getInventory().getStack(i);
            if (group.equals("main") && i < 27) return mc.player.getInventory().getStack(9 + i);
        }
        switch (group) {
            case "armor": return new ItemStack(new net.minecraft.item.Item[]{Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS}[Math.floorMod(i, 4)]);
            case "craft": return i % 2 == 0 ? new ItemStack(Items.OAK_PLANKS) : ItemStack.EMPTY;
            case "output": return new ItemStack(Items.CRAFTING_TABLE);
            case "container": return i % 3 == 0 ? new ItemStack(Items.COBBLESTONE) : ItemStack.EMPTY;
            default: return ItemStack.EMPTY;
        }
    }

    private void drawTop(DrawContext ctx) {
        ctx.fill(0, 0, width, TOP, Theme.sidebar());
        UiScreens.Def d = UiScreens.def(id);
        ctx.drawText(textRenderer, "Интерфейс: " + (d == null ? id : d.title()), 8, 8, Theme.TEXT, true);
        int x = width - 4;
        x -= 56; button(ctx, x, 3, 54, 18, "Назад", false, this::close);
        x -= 78; button(ctx, x, 3, 76, 18, "Сохранить", false, () -> { save(); Toasts.push("Интерфейс сохранён"); });
        boolean on = UiManager.isEnabled(id);
        x -= 90; button(ctx, x, 3, 88, 18, on ? "Скин: ВКЛ" : "Скин: ВЫКЛ", on, () -> {
            if (!on && problems.stream().anyMatch(UiEdit.Problem::error)) { Toasts.push("Сначала исправь ошибки (красный счётчик слева сверху)"); return; }
            save();
            UiManager.setEnabled(id, !on);
        });
        x -= 96; button(ctx, x, 3, 94, 18, SIZES[sizeIdx][0] == 0 ? "Размер: окно" : "Размер: " + SIZES[sizeIdx][0] + "×" + SIZES[sizeIdx][1], false, () -> { sizeIdx = (sizeIdx + 1) % SIZES.length; fit(); });
        x -= 66; button(ctx, x, 3, 64, 18, edit.grid == 0 ? "Сетка: нет" : "Сетка: " + edit.grid, false, () -> edit.grid = edit.grid == 0 ? 4 : edit.grid == 4 ? 8 : 0);
        x -= 74; button(ctx, x, 3, 72, 18, edit.snapObjects ? "Магнит: да" : "Магнит: нет", edit.snapObjects, () -> edit.snapObjects = !edit.snapObjects);
        if (id.equals("clickgui")) {
            x -= 104; button(ctx, x, 3, 102, 18, "Шаблон: круг", false, () -> { edit.replaceWith(UiTemplates.radialClickGui()); save(); Toasts.push("Круговое меню вставлено (Ctrl+Z — отмена)"); });
        }
        x -= 24; button(ctx, x, 3, 22, 18, "↷", false, edit::redo);
        x -= 24; button(ctx, x, 3, 22, 18, "↶", false, edit::undo);
        long errs = problems.stream().filter(UiEdit.Problem::error).count();
        String pl = errs > 0 ? "Ошибок: " + errs : problems.isEmpty() ? "Всё в порядке" : "Замечаний: " + problems.size();
        int pw = textRenderer.getWidth(pl) + 10;
        x -= pw + 4;
        Render2D.round(ctx, x, 3, pw, 18, errs > 0 ? 0xFF8A2A36 : problems.isEmpty() ? 0xFF1E5A3A : 0xFF6A5A1E);
        ctx.drawText(textRenderer, pl, x + 5, 8, Theme.TEXT, false);
        hit(x, 3, pw, 18, () -> { for (UiEdit.Problem p : problems) { Toasts.push(p.msg()); if (p.nodeId() > 0) edit.selectOnly(p.nodeId()); } });
    }

    // ------------------------------------------------------------------ левая панель: блоки и слои

    private void drawLeft(DrawContext ctx) {
        ctx.fill(0, TOP, LEFT, height, Theme.sidebar());
        ctx.drawText(textRenderer, "Добавить", 8, TOP + 6, Theme.TEXT_DIM, false);
        int y = TOP + 18, x = 6, col = 0;
        for (UiNodeTypes.Type t : UiNodeTypes.all()) {
            if (!t.addable) continue;
            final String tid = t.id;
            int bw = (LEFT - 18) / 2;
            button(ctx, x + col * (bw + 6), y, bw, 16, t.title, false, () -> addAtCenter(tid));
            if (++col == 2) { col = 0; y += 19; }
        }
        if (col != 0) y += 19;
        ctx.drawText(textRenderer, "Слоты — настоящие: не создаются", 6, y + 1, 0xFF6A6A74, false);
        y += 14;

        ctx.drawText(textRenderer, "Слои", 8, y, Theme.TEXT_DIM, false);
        y += 12;
        int top = y;
        ctx.enableScissor(0, top, LEFT, height);
        int ry = top - (int) layScroll;
        for (UiGraph.Node n : g.drawOrder()) {
            int depth = 0;
            for (UiGraph.Node p = g.parentOf(n.id); p != null; p = g.parentOf(p.id)) depth++;
            boolean sel = edit.isSelected(n);
            if (ry + 14 > top && ry < height) {
                int lx = 4 + depth * 8;
                if (sel) Render2D.round(ctx, 3, ry, LEFT - 6, 13, 0x884C8DFF);
                UiNodeTypes.Type t = n.def();
                if (t != null) ctx.fill(lx, ry + 2, lx + 3, ry + 11, t.color);
                String nm = n.p.getOrDefault("name", "");
                String label = (t == null ? n.type : t.title) + (nm.isEmpty() ? "" : " · " + nm);
                if (n.type.equals("slots")) label = "🔒 " + n.get("group");
                ctx.drawText(textRenderer, textRenderer.trimToWidth(label, LEFT - lx - 12), lx + 6, ry + 3, sel ? Theme.TEXT : 0xFFB4B4BE, false);
                final UiGraph.Node nn = n;
                if (my >= top) hit(3, ry, LEFT - 6, 13, () -> edit.select(nn, Compat.shiftDown()));
            }
            ry += 14;
        }
        ctx.disableScissor();
    }

    private void addAtCenter(String type) {
        UiGraph.Node par = edit.primary();
        int pid = par != null && par.def() != null && par.def().container ? par.id : g.root().id;
        UiRuntime.Item pi = layout().byNode.get(pid);
        int cx = pi == null ? vw / 2 : pi.x + pi.w / 2 - 40, cy = pi == null ? vh / 2 : pi.y + pi.h / 2 - 10;
        edit.add(type, pid, cx, cy);
    }

    // ------------------------------------------------------------------ правая панель: свойства

    private void drawRight(DrawContext ctx) {
        int x0 = width - RIGHT;
        ctx.fill(x0, TOP, width, height, Theme.sidebar());
        UiGraph.Node n = edit.primary();
        if (n == null || n.def() == null) return;
        UiNodeTypes.Type t = n.def();
        int y = TOP + 6;
        ctx.fill(x0 + 8, y, x0 + 11, y + 10, t.color);
        ctx.drawText(textRenderer, t.title + (edit.sel.size() > 1 ? "  (+" + (edit.sel.size() - 1) + ")" : ""), x0 + 15, y + 1, Theme.TEXT, true);
        y += 14;

        int bw = (RIGHT - 24) / 4;
        if (!n.type.equals("screen")) {
            button(ctx, x0 + 8, y, bw, 14, "▲", false, () -> edit.reorder(n, 1));
            button(ctx, x0 + 10 + bw, y, bw, 14, "▼", false, () -> edit.reorder(n, -1));
            button(ctx, x0 + 12 + bw * 2, y, bw, 14, "Копия", false, edit::duplicateSelected);
            button(ctx, x0 + 14 + bw * 3, y, bw, 14, "Удалить", false, edit::deleteSelected);
            y += 17;
            String[] al = {"⇤", "↔", "⇥", "⤒", "↕", "⤓"};
            int aw = (RIGHT - 16) / 6;
            for (int i = 0; i < 6; i++) { final int m = i; button(ctx, x0 + 8 + i * aw, y, aw - 2, 13, al[i], false, () -> edit.align(m)); }
            y += 16;
            // привязка 3×3
            ctx.drawText(textRenderer, "Привязка", x0 + 8, y + 2, Theme.TEXT_DIM, false);
            for (int i = 0; i < 9; i++) {
                final String a = UiNodeTypes.ANCHORS[i];
                int ax = x0 + 90 + (i % 3) * 14, ay = y + (i / 3) * 10;
                boolean cur = n.get("anchor").equals(a);
                Render2D.round(ctx, ax, ay, 12, 8, cur ? Theme.ACCENT : Theme.CARD);
                hit(ax, ay, 12, 8, () -> edit.setAnchor(n, a));
            }
            y += 34;
        }
        int listTop = y;
        ctx.enableScissor(x0, listTop, width, height - 34);
        y -= (int) insScroll;
        for (Prop p : t.props) {
            if (p.key.equals("anchor")) continue;
            y = drawProp(ctx, n, p, x0 + 8, y, RIGHT - 16, listTop);
        }
        y = drawLinks(ctx, n, x0 + 8, y, RIGHT - 16);
        ctx.disableScissor();
        int maxScroll = Math.max(0, y + (int) insScroll - (height - 34));
        if (insScroll > maxScroll) insScroll = maxScroll;
        ctx.drawText(textRenderer, "Shift — без магнита · Ctrl+Z/Y · Del · стрелки", x0 + 8, height - 22, 0xFF6A6A74, false);
        ctx.drawText(textRenderer, "ПКМ/колесо по полю — листать значения", x0 + 8, height - 11, 0xFF6A6A74, false);
    }

    private int drawProp(DrawContext ctx, UiGraph.Node n, Prop p, int x, int y, int w, int clipTop) {
        boolean locked = edit.isLocked(n, p.key);
        ctx.drawText(textRenderer, textRenderer.trimToWidth(p.label + (locked ? " 🔒" : ""), w), x, y, Theme.TEXT_DIM, false);
        int by = y + 10;
        boolean editing = p.key.equals(editKey);
        boolean vis = my >= clipTop && my < height - 34;
        boolean hov = vis && mx >= x && mx < x + w && my >= by && my < by + 13;
        int bg = locked ? 0xFF16161C : editing ? 0xFF2C2C38 : hov ? Theme.CARD_HI : Theme.CARD;
        Render2D.round(ctx, x, by, w, 13, bg);
        String v = n.get(p.key);
        if (p.kind == Kind.BOOL) {
            boolean on = n.bool(p.key);
            Render2D.round(ctx, x, by, w, 13, on ? Theme.ACCENT : bg);
            v = on ? "да" : "нет";
        }
        if (p.kind == Kind.COLOR) {
            ctx.fill(x + w - 14, by + 2, x + w - 3, by + 11, UiRuntime.rawColor(editing ? line.text() : n.get(p.key), 0));
            Render2D.outline(ctx, x + w - 14, by + 2, 11, 9, 0xFF5A5A68);
        }
        int tw = w - (p.kind == Kind.COLOR ? 22 : 8);
        if (editing) {
            String s = line.text();
            int cx = x + 4 + textRenderer.getWidth(s.substring(0, line.caret()));
            if (line.hasSelection()) {
                int a = x + 4 + textRenderer.getWidth(s.substring(0, line.selStart())), b = x + 4 + textRenderer.getWidth(s.substring(0, line.selEnd()));
                ctx.fill(a, by + 2, b, by + 11, 0x884C8DFF);
            }
            ctx.drawText(textRenderer, textRenderer.trimToWidth(s, tw), x + 4, by + 3, Theme.TEXT, false);
            if (System.currentTimeMillis() / 450 % 2 == 0 && cx < x + w - 4) ctx.fill(cx, by + 2, cx + 1, by + 11, Theme.TEXT);
        } else {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(v, tw), x + 4, by + 3, locked ? 0xFF6A6A74 : Theme.TEXT, false);
        }
        if (vis && !locked) hits.add(new Hit(x, by, w, 13, () -> propClick(n, p, 1), () -> propClick(n, p, -1)));
        int ny = by + 17;
        if (editing && p.kind == Kind.COLOR) {
            int sw = (w - 4) / SWATCH.length;
            for (int i = 0; i < SWATCH.length; i++) {
                final String c = SWATCH[i];
                int sx = x + i * sw;
                ctx.fill(sx, ny, sx + sw - 1, ny + 9, UiRuntime.rawColor(c, 0));
                Render2D.outline(ctx, sx, ny, sw - 1, 9, 0xFF5A5A68);
                hit(sx, ny, sw - 1, 9, () -> { line.set(c); applyLive(n, p); });
            }
            ny += 13;
        }
        return ny;
    }

    /** Кнопки перехода в другие редакторы движка: анимации, граф логики, Maker. */
    private int drawLinks(DrawContext ctx, UiGraph.Node n, int x, int y, int w) {
        if (n.type.equals("screen")) return y;
        y += 4;
        ctx.drawText(textRenderer, "Подключить", x, y, Theme.TEXT_DIM, false);
        y += 11;
        int bw = (w - 4) / 2;
        button(ctx, x, y, bw, 15, "Анимации…", false, () -> {
            save();
            AnimDef.Anim cur = AnimEngine.store().find(n.p.getOrDefault("anim", ""));
            if (client != null) client.setScreen(new AnimEditorScreen(this, cur));
        });
        button(ctx, x + bw + 4, y, bw, 15, "Граф кнопки…", false, () -> {
            save();
            if (n.p.getOrDefault("name", "").isEmpty()) edit.set(n, "name", n.type + n.id);
            if (n.type.equals("button")) edit.set(n, "action", "event:" + n.p.get("name"));
            Toasts.push("В графе возьми блок «Кнопка интерфейса» с именем «" + n.p.get("name") + "»");
            if (client != null) client.setScreen(new NodeEditorScreen(this, null));
        });
        y += 18;
        button(ctx, x, y, bw, 15, "Нарисовать…", false, () -> {
            save();
            if (client != null) client.setScreen(new MakerScreen(this, MakerScreen.Mode.TEXTURE, null));
        });
        button(ctx, x + bw + 4, y, bw, 15, "▶ Тест анимации", false, () -> {
            String a = n.p.getOrDefault("anim", "");
            if (a.isEmpty()) Toasts.push("Сначала выбери анимацию блока");
            else if (!AnimEngine.playByName(a, 1)) Toasts.push("Анимация не запустилась (включена ли она и модуль анимаций?)");
        });
        return y + 22;
    }

    // ------------------------------------------------------------------ правка свойств

    private void applyLive(UiGraph.Node n, Prop p) {
        if (edit.isLocked(n, p.key)) return;
        n.p.put(p.key, line.text());
    }

    private void commit() {
        UiGraph.Node n = edit.primary();
        if (editKey != null && n != null) n.p.put(editKey, line.text());
        editKey = null;
        save();
    }

    private void startEdit(UiGraph.Node n, Prop p) {
        edit.checkpoint();
        editKey = p.key;
        line.set(n.get(p.key));
        line.selectAll();
    }

    private static String cycle(List<String> list, String cur, int dir) {
        if (list.isEmpty()) return cur;
        int i = list.indexOf(cur);
        return list.get(Math.floorMod(i + dir, list.size()));
    }

    private void propClick(UiGraph.Node n, Prop p, int dir) {
        switch (p.kind) {
            case BOOL -> edit.set(n, p.key, n.bool(p.key) ? "0" : "1");
            case ENUM -> {
                String[] o = p.options;
                if (o == null || o.length == 0) return;
                int i = 0;
                for (int k = 0; k < o.length; k++) if (o[k].equals(n.get(p.key))) i = k;
                edit.set(n, p.key, o[Math.floorMod(i + dir, o.length)]);
            }
            case ANIM -> {
                List<String> names = new ArrayList<>();
                names.add("");
                for (AnimDef.Anim a : AnimEngine.store().anims) names.add(a.name);
                edit.set(n, p.key, cycle(names, n.get(p.key), dir));
            }
            case FONT -> {
                List<String> fs = new ArrayList<>(UiText.available());
                fs.add(0, "");
                edit.set(n, p.key, cycle(fs, n.get(p.key), dir));
            }
            case IMAGE -> {
                // колесо/ПКМ листают: пусто → иконки → текстуры Maker → файлы из config/oclclient/ui
                if (editKey == null && dir < 0 || Compat.shiftDown()) {
                    List<String> all = new ArrayList<>();
                    all.add("");
                    all.add("icon:home");
                    all.addAll(UiAssets.makerTextures());
                    all.addAll(UiAssets.files());
                    edit.set(n, p.key, cycle(all, n.get(p.key), dir));
                } else startEdit(n, p);
            }
            default -> startEdit(n, p);
        }
    }

    // ------------------------------------------------------------------ мышь

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (editKey != null) commit();
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(x, y)) { (button == 1 && h.alt != null ? h.alt : h.run).run(); return true; }
        }
        if (x < LEFT || x >= width - RIGHT || y < TOP) return super.mouseClicked(x, y, button);
        if (button == 2 || button == 1 && !edit.isDragging()) { panning = true; return true; }
        if (button != 0) return true;

        double vxp = vx(x), vyp = vy(y);
        UiRuntime.Layout lay = layout();
        UiGraph.Node p = edit.primary();
        if (p != null && edit.sel.size() == 1 && edit.resizable(p) && lay.byNode.get(p.id) != null) {
            int h = UiEdit.handleAt(UiEdit.rectOf(lay.byNode.get(p.id)), vxp, vyp, Math.max(3, 5 / zoom));
            if (h != UiEdit.H_NONE) { edit.beginResize(p, h, vxp, vyp); return true; }
        }
        UiGraph.Node hitN = edit.pick(lay, vxp, vyp);
        if (hitN == null) {
            if (!Compat.shiftDown()) edit.sel.clear();
            marquee = true;
            mqX = mqX2 = vxp; mqY = mqY2 = vyp;
            return true;
        }
        long now = System.currentTimeMillis();
        boolean dbl = hitN.id == lastClickId && now - lastClickAt < 350;
        lastClickAt = now; lastClickId = hitN.id;
        if (Compat.shiftDown()) edit.select(hitN, true);
        else if (!edit.isSelected(hitN)) edit.selectOnly(hitN.id);
        if (dbl) {
            // двойной клик по тексту/кнопке — сразу править надпись
            String key = hitN.type.equals("text") ? "text" : hitN.type.equals("button") ? "label" : null;
            UiNodeTypes.Prop pr = key == null ? null : UiNodeTypes.prop(hitN.type, key);
            if (pr != null) startEdit(hitN, pr);
            return true;
        }
        edit.beginMove(vxp, vyp);
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (panning) { panX += dx; panY += dy; return true; }
        if (marquee) { mqX2 = vx(x); mqY2 = vy(y); return true; }
        if (edit.isDragging()) {
            boolean shift = Compat.shiftDown();
            edit.dragMove(vx(x), vy(y), shift);
            edit.dragResize(vx(x), vy(y), Compat.ctrlDown(), Compat.keyDown(GLFW.GLFW_KEY_LEFT_ALT), shift);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (marquee) {
            UiEdit.Rect r = new UiEdit.Rect((int) Math.min(mqX, mqX2), (int) Math.min(mqY, mqY2), (int) Math.abs(mqX2 - mqX), (int) Math.abs(mqY2 - mqY));
            if (r.w() > 2 || r.h() > 2) for (UiGraph.Node n : edit.pickRect(layout(), r)) edit.sel.add(n.id);
            if (edit.sel.isEmpty() && g.root() != null) edit.sel.add(g.root().id);
            marquee = false;
        }
        if (edit.isDragging()) { edit.endDrag(); save(); }
        panning = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (x >= width - RIGHT) {
            // над полем перечисления колесо листает значения, иначе прокручивает список
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hh = hits.get(i);
                if (hh.in(x, y) && hh.alt != null) { (v > 0 ? hh.alt : hh.run).run(); return true; }
            }
            insScroll = Math.max(0, insScroll - v * 20);
            return true;
        }
        if (x < LEFT) { layScroll = Math.max(0, layScroll - v * 20); return true; }
        double old = zoom;
        zoom = Math.max(0.2, Math.min(6, zoom * (v > 0 ? 1.1 : 1 / 1.1)));
        panX = x - (x - panX) * zoom / old;
        panY = y - (y - panY) * zoom / old;
        return true;
    }

    // ------------------------------------------------------------------ клавиатура

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0, shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (editKey != null) {
            UiGraph.Node n = edit.primary();
            Prop p = n == null ? null : n.def().prop(editKey);
            switch (key) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> { commit(); return true; }
                case GLFW.GLFW_KEY_ESCAPE -> { editKey = null; return true; }
                case GLFW.GLFW_KEY_BACKSPACE -> line.backspace();
                case GLFW.GLFW_KEY_DELETE -> line.delete();
                case GLFW.GLFW_KEY_LEFT -> line.move(-1, shift);
                case GLFW.GLFW_KEY_RIGHT -> line.move(1, shift);
                case GLFW.GLFW_KEY_HOME -> line.home(shift);
                case GLFW.GLFW_KEY_END -> line.end(shift);
                default -> {
                    if (ctrl && key == GLFW.GLFW_KEY_A) line.selectAll();
                    else if (ctrl && key == GLFW.GLFW_KEY_V && client != null) line.insert(client.keyboard.getClipboard());
                    else if (ctrl && key == GLFW.GLFW_KEY_C && client != null) client.keyboard.setClipboard(line.selected());
                    else if (ctrl && key == GLFW.GLFW_KEY_X && client != null) client.keyboard.setClipboard(line.cut());
                }
            }
            if (n != null && p != null) applyLive(n, p);
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_Z) { if (shift) edit.redo(); else edit.undo(); return true; }
        if (ctrl && key == GLFW.GLFW_KEY_Y) { edit.redo(); return true; }
        if (ctrl && key == GLFW.GLFW_KEY_S) { save(); Toasts.push("Интерфейс сохранён"); return true; }
        if (ctrl && key == GLFW.GLFW_KEY_D) { edit.duplicateSelected(); return true; }
        if (ctrl && key == GLFW.GLFW_KEY_A) { for (UiGraph.Node n : g.nodes) if (!n.type.equals("screen")) edit.sel.add(n.id); return true; }
        if (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) { edit.deleteSelected(); save(); return true; }
        int step = shift ? 10 : 1;
        if (key == GLFW.GLFW_KEY_LEFT) { edit.nudge(-step, 0); return true; }
        if (key == GLFW.GLFW_KEY_RIGHT) { edit.nudge(step, 0); return true; }
        if (key == GLFW.GLFW_KEY_UP) { edit.nudge(0, -step); return true; }
        if (key == GLFW.GLFW_KEY_DOWN) { edit.nudge(0, step); return true; }
        if (key == GLFW.GLFW_KEY_F) { fit(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (editKey != null && chr >= 32 && chr != 127) {
            line.insert(String.valueOf(chr));
            UiGraph.Node n = edit.primary();
            Prop p = n == null ? null : n.def().prop(editKey);
            if (n != null && p != null) applyLive(n, p);
            return true;
        }
        return super.charTyped(chr, mods);
    }
}
