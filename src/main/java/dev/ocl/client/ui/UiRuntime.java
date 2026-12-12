package dev.ocl.client.ui;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.text.Text;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Движок интерфейса: раскладывает граф {@link UiGraph} по экрану и рисует его.
 * Положение считается каждый кадр, так что интерфейс сам подстраивается под размер окна и значения переменных.
 */
public final class UiRuntime {
    private UiRuntime() {}

    /** Источник значений для текста, полос и условий. */
    public interface Vars {
        double num(String name);
        String text(String name);
    }

    public static final class Env {
        public int sw, sh, mx, my;
        public Vars vars;
        public ToIntFunction<String> textW = s -> s.length() * 6;
        /** Сколько слотов в каждой группе (hotbar, main, …). */
        public Map<String, Integer> counts = new HashMap<>();
        /** Режим превью в редакторе: слоты рисуются как макеты, игровые кнопки — как рамки. */
        public boolean preview;
        /** Рисовать общее затемнение фона (для экранов, где его нет само). */
        public boolean dim;
        /** Ширина текста с учётом шрифта и жирности; null — считать обычным шрифтом. */
        public StyledWidth styledW;
        /** В превью рисовать синие метки на слотах (редактор рисует вместо них настоящие предметы). */
        public boolean slotMarks = true;
        /** Подсказка блока под курсором, которую надо нарисовать поверх всего. */
        public String tooltip;
    }

    public interface StyledWidth { int width(String text, String font, boolean bold); }

    public static final class Item {
        public UiGraph.Node n;
        public int x, y, w, h;
        public boolean visible = true;
        /** Для блока «Слоты»: сколько слотов он показывает и с какого начинает. */
        public int slotFrom, slotCount, cols, size, gap;
        public boolean in(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    public static final class Layout {
        public final List<Item> items = new ArrayList<>();
        public final Map<Integer, Item> byNode = new HashMap<>();
    }

    /** Прокрутка списков функций по id блока (живёт между кадрами). */
    public static final class State {
        public final Map<Integer, Double> scroll = new HashMap<>();
        /** Блоки, для которых уже сработало «открыто», и блоки под курсором в прошлом кадре. */
        public final java.util.Set<Integer> opened = new java.util.HashSet<>(), hovered = new java.util.HashSet<>();
    }

    /** Прозрачность, с которой сейчас рисуется блок: применяется ко всем цветам внутри draw(). */
    private static double alphaMul = 1.0;

    // ------------------------------------------------------------------ значения и условия

    public static boolean eval(String expr, Vars v) {
        if (expr == null) return true;
        String s = expr.trim();
        if (s.isEmpty() || s.equalsIgnoreCase("true")) return true;
        if (s.equalsIgnoreCase("false")) return false;
        if (s.contains("||")) {
            for (String part : s.split("\\|\\|")) if (eval(part, v)) return true;
            return false;
        }
        if (s.contains("&&")) {
            for (String part : s.split("&&")) if (!eval(part, v)) return false;
            return true;
        }
        if (s.startsWith("!")) return !eval(s.substring(1), v);
        for (String op : new String[]{">=", "<=", "==", "!=", ">", "<"}) {
            int i = s.indexOf(op);
            if (i > 0) {
                double a = value(s.substring(0, i), v), b = value(s.substring(i + op.length()), v);
                switch (op) {
                    case ">=": return a >= b;
                    case "<=": return a <= b;
                    case "==": return Math.abs(a - b) < 1e-9;
                    case "!=": return Math.abs(a - b) >= 1e-9;
                    case ">": return a > b;
                    default: return a < b;
                }
            }
        }
        return value(s, v) != 0;
    }

    public static double value(String tok, Vars v) {
        String t = tok.trim();
        if (t.isEmpty()) return 0;
        try { return Double.parseDouble(t); } catch (Exception ignored) {}
        return v == null ? 0 : v.num(t);
    }

    public static String template(String text, Vars v) {
        if (text == null || text.indexOf('{') < 0 || v == null) return text == null ? "" : text;
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int a = text.indexOf('{', i);
            int b = a < 0 ? -1 : text.indexOf('}', a);
            if (a < 0 || b < 0) { sb.append(text, i, text.length()); break; }
            sb.append(text, i, a).append(v.text(text.substring(a + 1, b).trim()));
            i = b + 1;
        }
        return sb.toString();
    }

    public static int color(String s, int def) {
        return mulAlpha(rawColor(s, def), alphaMul);
    }

    public static int rawColor(String s, int def) {
        if (s == null) return def;
        String t = s.trim();
        if (t.startsWith("#")) t = t.substring(1);
        try {
            long v = Long.parseLong(t, 16);
            if (t.length() <= 6) v |= 0xFF000000L;
            return (int) v;
        } catch (Exception e) {
            return def;
        }
    }

    public static int mulAlpha(int argb, double k) {
        if (k >= 0.999) return argb;
        int a = (int) Math.round(((argb >>> 24) & 255) * Math.max(0, k));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    // ------------------------------------------------------------------ раскладка

    private record Box(int x, int y, int w, int h) {}

    private static final int AUTO = Integer.MIN_VALUE;

    private static int dim(String s, int parent, int def) {
        String t = s == null ? "" : s.trim();
        if (t.equalsIgnoreCase("fill")) return parent;
        if (t.equalsIgnoreCase("auto")) return AUTO;
        try {
            if (t.endsWith("%")) return (int) Math.round(parent * Double.parseDouble(t.substring(0, t.length() - 1)) / 100.0);
            return (int) Math.round(Double.parseDouble(t));
        } catch (Exception e) {
            return def;
        }
    }

    public static int cellCols(Item it) { return Math.max(1, Math.min(it.cols, Math.max(1, it.slotCount))); }
    public static int cellX(Item it, int k) { return it.x + (k % cellCols(it)) * (it.size + it.gap); }
    public static int cellY(Item it, int k) { return it.y + (k / cellCols(it)) * (it.size + it.gap); }

    private static int slotRows(Item it) {
        return it.slotCount <= 0 ? 0 : (it.slotCount + it.cols - 1) / it.cols;
    }

    /** Размер блока внутри box (box — внутренняя область родителя). */
    private static int[] measure(UiGraph g, UiGraph.Node n, Box box, Env env, Layout out, int depth) {
        String type = n.type;
        if (type.equals("slots")) {
            Item tmp = slotItem(n, env);
            int rows = slotRows(tmp);
            int cols = Math.max(1, Math.min(tmp.cols, Math.max(1, tmp.slotCount)));
            return new int[]{cols * tmp.size + (cols - 1) * tmp.gap, rows * tmp.size + Math.max(0, rows - 1) * tmp.gap};
        }
        if (type.equals("text")) {
            double sc = Math.max(0.1, n.num("scale", 1));
            String txt = template(n.get("text"), env.vars);
            int w = dim(n.get("w"), box.w, 0);
            if (w <= 0) w = (int) Math.ceil(textWidth(env, n, txt) * sc);
            int h = dim(n.get("h"), box.h, 0);
            if (h <= 0) h = (int) Math.ceil(9 * sc);
            return new int[]{w, h};
        }
        int w = dim(n.get("w"), box.w, 100), h = dim(n.get("h"), box.h, 20);
        if (w == AUTO || h == AUTO) {
            int[] c = contentSize(g, n, box, env, depth);
            if (w == AUTO) w = c[0];
            if (h == AUTO) h = c[1];
        }
        return new int[]{w, h};
    }

    /** Размер по содержимому панели: для row/column/grid — сумма детей, для none — охват. */
    private static int[] contentSize(UiGraph g, UiGraph.Node n, Box box, Env env, int depth) {
        if (depth > 32) return new int[]{0, 0};
        int pad = (int) n.num("pad", 6), gap = (int) n.num("gap", 4);
        String lay = n.get("layout");
        int sw = 0, sh = 0, mw = 0, mh = 0, count = 0;
        int cols = Math.max(1, (int) n.num("cols", 3));
        int rowW = 0, rowH = 0, totalW = 0, totalH = 0, ci = 0;
        for (UiGraph.Node c : g.children(n.id)) {
            if (!eval(c.get("visible"), env.vars)) continue;
            int[] s = measure(g, c, new Box(0, 0, Math.max(0, box.w - 2 * pad), Math.max(0, box.h - 2 * pad)), env, null, depth + 1);
            int cw = s[0] == AUTO ? 0 : s[0], ch = s[1] == AUTO ? 0 : s[1];
            count++;
            sw += cw; sh += ch; mw = Math.max(mw, cw); mh = Math.max(mh, ch);
            if (lay.equals("grid")) {
                rowW += cw + (ci > 0 ? gap : 0); rowH = Math.max(rowH, ch); ci++;
                if (ci == cols) { totalW = Math.max(totalW, rowW); totalH += rowH + (totalH > 0 ? gap : 0); rowW = 0; rowH = 0; ci = 0; }
            } else if (lay.equals("none")) {
                int ox = (int) c.num("x", 0), oy = (int) c.num("y", 0);
                totalW = Math.max(totalW, ox + cw); totalH = Math.max(totalH, oy + ch);
            }
        }
        if (lay.equals("grid") && ci > 0) { totalW = Math.max(totalW, rowW); totalH += rowH + (totalH > 0 ? gap : 0); }
        int w, h;
        switch (lay) {
            case "row": w = sw + Math.max(0, count - 1) * gap; h = mh; break;
            case "column": w = mw; h = sh + Math.max(0, count - 1) * gap; break;
            default: w = totalW; h = totalH;
        }
        return new int[]{w + 2 * pad, h + 2 * pad};
    }

    static int textWidth(Env env, UiGraph.Node n, String txt) {
        String font = n.get("font");
        boolean bold = n.bool("bold");
        if (env.styledW != null && !UiText.plain(font, bold)) return env.styledW.width(txt, font, bold);
        return env.textW.applyAsInt(txt);
    }

    private static Item slotItem(UiGraph.Node n, Env env) {
        Item it = new Item();
        it.n = n;
        String group = n.get("group");
        int avail = env.counts.getOrDefault(group, 0);
        it.slotFrom = Math.max(0, (int) n.num("from", 0));
        int cnt = (int) n.num("count", -1);
        int left = Math.max(0, avail - it.slotFrom);
        it.slotCount = cnt < 0 ? left : Math.min(cnt, left);
        it.cols = Math.max(1, (int) n.num("cols", 9));
        it.size = Math.max(16, (int) n.num("size", 18));
        it.gap = Math.max(0, (int) n.num("gap", 0));
        return it;
    }

    private static int anchorX(String a, int pw, int w) {
        switch (a) {
            case "t": case "c": case "b": return (pw - w) / 2;
            case "tr": case "r": case "br": return pw - w;
            default: return 0;
        }
    }

    private static int anchorY(String a, int ph, int h) {
        switch (a) {
            case "l": case "c": case "r": return (ph - h) / 2;
            case "bl": case "b": case "br": return ph - h;
            default: return 0;
        }
    }

    public static Layout layout(UiGraph g, Env env) {
        Layout out = new Layout();
        UiGraph.Node root = g.root();
        if (root == null) return out;
        Item ri = new Item();
        ri.n = root; ri.x = 0; ri.y = 0; ri.w = env.sw; ri.h = env.sh;
        ri.visible = eval(root.get("visible"), env.vars);
        out.items.add(ri);
        out.byNode.put(root.id, ri);
        if (ri.visible) placeChildren(g, root, new Box(0, 0, env.sw, env.sh), env, out, 0);
        return out;
    }

    private static void placeChildren(UiGraph g, UiGraph.Node parent, Box box, Env env, Layout out, int depth) {
        if (depth > 32) return;
        boolean isPanel = parent.type.equals("panel");
        int pad = isPanel ? (int) parent.num("pad", 6) : 0;
        Box inner = new Box(box.x + pad, box.y + pad, Math.max(0, box.w - 2 * pad), Math.max(0, box.h - 2 * pad));
        String lay = isPanel ? parent.get("layout") : "none";
        int gap = (int) parent.num("gap", 4);
        int cols = Math.max(1, (int) parent.num("cols", 3));
        int cx = inner.x, cy = inner.y, rowH = 0, ci = 0;

        for (UiGraph.Node c : g.children(parent.id)) {
            if (!eval(c.get("visible"), env.vars)) continue;
            if (c.type.equals("slots") && !env.preview && slotItem(c, env).slotCount == 0) continue;
            int[] s = measure(g, c, inner, env, out, depth);
            int w = s[0], h = s[1];
            int x, y;
            int ox = (int) c.num("x", 0), oy = (int) c.num("y", 0);
            switch (lay) {
                case "row":
                    x = cx + ox; y = inner.y + oy;
                    cx += w + gap;
                    break;
                case "column":
                    x = inner.x + ox; y = cy + oy;
                    cy += h + gap;
                    break;
                case "grid":
                    x = cx + ox; y = cy + oy;
                    rowH = Math.max(rowH, h);
                    cx += w + gap;
                    if (++ci == cols) { ci = 0; cx = inner.x; cy += rowH + gap; rowH = 0; }
                    break;
                default: {
                    String a = c.get("anchor");
                    x = inner.x + anchorX(a, inner.w, w) + ox;
                    y = inner.y + anchorY(a, inner.h, h) + oy;
                }
            }
            Item it = c.type.equals("slots") ? slotItem(c, env) : new Item();
            it.n = c; it.x = x; it.y = y; it.w = w; it.h = h;
            out.items.add(it);
            out.byNode.put(c.id, it);
            if (c.def() != null && c.def().container) placeChildren(g, c, new Box(x, y, w, h), env, out, depth + 1);
        }
    }

    // ------------------------------------------------------------------ рисование

    private static void rect(DrawContext ctx, int x, int y, int w, int h, int color, boolean round) {
        if ((color >>> 24) == 0) return;
        if (round && w > 3 && h > 3) Render2D.round(ctx, x, y, w, h, color);
        else ctx.fill(x, y, x + w, y + h, color);
    }

    /** Закрашенный круг: строками. */
    private static void circle(DrawContext ctx, int cx, int cy, int r, int color) {
        if ((color >>> 24) == 0 || r <= 0) return;
        for (int dy = -r; dy < r; dy++) {
            double yy = dy + 0.5;
            int half = (int) Math.round(Math.sqrt(Math.max(0, (double) r * r - yy * yy)));
            ctx.fill(cx - half, cy + dy, cx + half, cy + dy + 1, color);
        }
    }

    private static void disc(DrawContext ctx, Item it, int fill, int border) {
        int r = Math.min(it.w, it.h) / 2, cx = it.x + it.w / 2, cy = it.y + it.h / 2;
        if ((border >>> 24) != 0) { circle(ctx, cx, cy, r, border); circle(ctx, cx, cy, r - 1, fill); }
        else circle(ctx, cx, cy, r, fill);
    }

    private static boolean isCircle(UiGraph.Node n) {
        return (n.type.equals("panel") || n.type.equals("button")) && n.get("shape").equals("circle");
    }

    private static List<Module> modulesOf(String cat) {
        List<Module> r = new ArrayList<>();
        for (Module m : ModuleManager.all()) {
            if (cat.equals("ALL") || m.category.name().equals(cat)) r.add(m);
        }
        return r;
    }

    public static void draw(DrawContext ctx, TextRenderer tr, UiGraph g, Layout lay, Env env, State st) {
        UiGraph.Node root = g.root();
        if (root != null && root.bool("dim") && env.dim) {
            ctx.fill(0, 0, env.sw, env.sh, 0x90000000);
        }
        env.tooltip = null;
        try {
            for (Item it : lay.items) {
                UiGraph.Node n = it.n;
                if (n.type.equals("screen")) continue;
                if (!env.preview) triggers(n, it, env, st);
                UiAnim.Fx fx = UiAnim.fx(n);
                double op = Math.max(0, Math.min(1, n.num("opacity", 100) / 100.0 + fx.alpha()));
                if (op <= 0.003) continue;
                alphaMul = op;
                boolean moved = !fx.identity();
                if (moved) {
                    double cx = it.x + it.w / 2.0, cy = it.y + it.h / 2.0;
                    Compat.push(ctx);
                    Compat.translate(ctx, cx + fx.dx(), cy + fx.dy(), 0);
                    Compat.scale(ctx, fx.scale(), fx.scale(), 1);
                    Compat.translate(ctx, -cx, -cy, 0);
                }
                drawItem(ctx, tr, n, it, env, st);
                if (moved) Compat.pop(ctx);
                alphaMul = 1.0;
            }
        } finally {
            alphaMul = 1.0;
        }
        if (env.tooltip != null && !env.preview) Render2D.tooltip(ctx, tr, env.tooltip, env.mx, env.my, env.sw);
    }

    /** События блока без кликов: «окно открыто», «наведён», «по кругу». */
    private static void triggers(UiGraph.Node n, Item it, Env env, State st) {
        boolean hov = it.in(env.mx, env.my);
        if (hov) {
            String tip = n.get("tooltip");
            if (!tip.isEmpty()) env.tooltip = template(tip, env.vars);
        }
        if (!UiAnim.wired(n)) return;
        if (st.opened.add(n.id)) UiAnim.fire(n, "open");
        if (hov) { if (st.hovered.add(n.id)) UiAnim.fire(n, "hover"); }
        else st.hovered.remove(n.id);
        UiAnim.keepLooping(n);
    }

    private static void drawItem(DrawContext ctx, TextRenderer tr, UiGraph.Node n, Item it, Env env, State st) {
        switch (n.type) {
            case "panel" -> {
                UiAssets.Tex tx = UiAssets.resolve(n.get("tex"));
                if (tx != null) {
                    UiAssets.drawNine(ctx, tx, it.x, it.y, it.w, it.h, (int) n.num("slice", 0), color(n.get("tint"), 0xFFFFFFFF));
                } else if (isCircle(n)) {
                    disc(ctx, it, color(n.get("color"), 0xF0141418), color(n.get("border"), 0));
                    return;
                } else {
                    rect(ctx, it.x, it.y, it.w, it.h, color(n.get("color"), 0xF0141418), n.bool("round"));
                }
                int bc = color(n.get("border"), 0);
                if ((bc >>> 24) != 0) Render2D.outline(ctx, it.x, it.y, it.w, it.h, bc);
            }
            case "text" -> {
                String txt = template(n.get("text"), env.vars);
                double sc = Math.max(0.1, n.num("scale", 1));
                int tw = (int) (textWidth(env, n, txt) * sc);
                int tx = it.x;
                String al = n.get("align");
                if (al.equals("c")) tx = it.x + (it.w - tw) / 2;
                else if (al.equals("r")) tx = it.x + it.w - tw;
                int col = color(n.get("color"), 0xFFFFFFFF);
                if ((col >>> 24) < 4) return;       // игра считает почти прозрачный текст непрозрачным
                boolean sh = n.bool("shadow");
                String font = n.get("font");
                boolean bold = n.bool("bold");
                if (sc == 1.0) {
                    drawStr(ctx, tr, txt, font, bold, tx, it.y, col, sh);
                } else {
                    Compat.push(ctx);
                    Compat.translate(ctx, tx, it.y, 0);
                    Compat.scale(ctx, sc, sc, 1);
                    drawStr(ctx, tr, txt, font, bold, 0, 0, col, sh);
                    Compat.pop(ctx);
                }
            }
            case "image" -> drawImage(ctx, n, it);
            case "bar" -> {
                double v = value(n.get("value"), env.vars), mx = Math.max(1e-6, value(n.get("max"), env.vars));
                double f = Math.max(0, Math.min(1, v / mx));
                rect(ctx, it.x, it.y, it.w, it.h, color(n.get("bg"), 0xFF26262E), true);
                int col = color(n.get("color"), 0xFFE04050);
                if (n.bool("vertical")) {
                    int fh = (int) (it.h * f);
                    rect(ctx, it.x, it.y + it.h - fh, it.w, fh, col, true);
                } else {
                    rect(ctx, it.x, it.y, (int) (it.w * f), it.h, col, true);
                }
            }
            case "button" -> {
                boolean hov = it.in(env.mx, env.my);
                UiAssets.Tex tx = UiAssets.resolve(n.get(hov && !n.get("texHover").isEmpty() ? "texHover" : "tex"));
                if (tx != null) {
                    UiAssets.drawNine(ctx, tx, it.x, it.y, it.w, it.h, (int) n.num("slice", 0), color("#FFFFFFFF", 0xFFFFFFFF));
                } else {
                    boolean active = eval(n.get("activeWhen"), env.vars) && !n.get("activeWhen").equals("false");
                    int fill = active ? color(n.get("onColor"), 0xFF4C8DFF) : color(n.get(hov ? "hover" : "color"), hov ? 0xFF26262E : 0xFF1D1D23);
                    if (isCircle(n)) disc(ctx, it, fill, 0);
                    else rect(ctx, it.x, it.y, it.w, it.h, fill, n.bool("round"));
                }
                String label = template(n.get("label"), env.vars);
                String t = tr.trimToWidth(label, Math.max(4, it.w - 6));
                int tc = color(n.get("textColor"), 0xFFFFFFFF);
                if ((tc >>> 24) >= 4) ctx.drawText(tr, t, it.x + (it.w - tr.getWidth(t)) / 2, it.y + (it.h - 8) / 2, tc, false);
            }
            case "slots" -> drawSlots(ctx, tr, n, it, env);
            case "widget" -> {
                if (env.preview) {
                    Render2D.outline(ctx, it.x, it.y, it.w, it.h, 0xFF8A8A94);
                    String t = tr.trimToWidth("[" + n.get("bind") + "]", Math.max(4, it.w - 6));
                    ctx.drawText(tr, t, it.x + 3, it.y + (it.h - 8) / 2, 0xFF8A8A94, false);
                }
            }
            case "modules" -> drawModules(ctx, tr, n, it, env, st);
            default -> {}
        }
    }

    private static void drawStr(DrawContext ctx, TextRenderer tr, String txt, String font, boolean bold, int x, int y, int col, boolean shadow) {
        if (UiText.plain(font, bold)) ctx.drawText(tr, txt, x, y, col, shadow);
        else ctx.drawText(tr, UiText.make(txt, font, bold), x, y, col, shadow);
    }

    private static void drawImage(DrawContext ctx, UiGraph.Node n, Item it) {
        String src = n.get("src").trim();
        int tint = color(n.get("tint"), 0xFFFFFFFF);
        if (src.startsWith("icon:")) {
            Icons.draw(ctx, src.substring(5), it.x, it.y, Math.min(it.w, it.h), tint);
            return;
        }
        UiAssets.Tex tx = UiAssets.resolve(src);
        if (tx == null) {
            ctx.fill(it.x, it.y, it.x + it.w, it.y + it.h, mulAlpha(0xFF3A3A44, alphaMul));
            return;
        }
        UiAssets.draw(ctx, tx, it.x, it.y, it.w, it.h, tint);
    }

    private static void drawSlots(DrawContext ctx, TextRenderer tr, UiGraph.Node n, Item it, Env env) {
        int bg = color(n.get("color"), 0xFF1D1D23), br = color(n.get("border"), 0xFF3A3A44);
        for (int i = 0; i < it.slotCount; i++) {
            int cx = cellX(it, i), cy = cellY(it, i);
            rect(ctx, cx, cy, it.size, it.size, bg, false);
            if ((br >>> 24) != 0) Render2D.outline(ctx, cx, cy, it.size, it.size, br);
            if (env.preview && env.slotMarks) {
                int mark = (it.size - 8) / 2;
                ctx.fill(cx + mark, cy + mark, cx + mark + 8, cy + mark + 8, 0xFF4C8DFF);
            }
        }
        if (env.preview && it.slotCount == 0) {
            ctx.drawText(tr, n.get("group") + ": нет слотов", it.x, it.y, 0xFFE04050, false);
        }
    }

    private static void drawModules(DrawContext ctx, TextRenderer tr, UiGraph.Node n, Item it, Env env, State st) {
        List<Module> list = modulesOf(n.get("category"));
        int rowH = Math.max(10, (int) n.num("rowH", 16));
        double scroll = clampScroll(st, n.id, list.size() * rowH, it.h);
        int row = color(n.get("color"), 0xFF1D1D23), on = color(n.get("onColor"), 0xFF4C8DFF);
        ctx.enableScissor(it.x, it.y, it.x + it.w, it.y + it.h);
        int y = it.y - (int) scroll;
        for (Module m : list) {
            if (y + rowH > it.y && y < it.y + it.h) {
                boolean hov = env.mx >= it.x && env.mx < it.x + it.w && env.my >= y && env.my < y + rowH && it.in(env.mx, env.my);
                int c = m.isEnabled() ? on : hov ? Theme.CARD_HI : row;
                ctx.fill(it.x, y, it.x + it.w, y + rowH - 1, c);
                ctx.drawText(tr, tr.trimToWidth(m.name, it.w - 6), it.x + 3, y + (rowH - 8) / 2, Theme.TEXT, false);
            }
            y += rowH;
        }
        ctx.disableScissor();
    }

    private static double clampScroll(State st, int id, int contentH, int viewH) {
        double max = Math.max(0, contentH - viewH);
        double v = Math.max(0, Math.min(max, st.scroll.getOrDefault(id, 0.0)));
        st.scroll.put(id, v);
        return v;
    }

    // ------------------------------------------------------------------ ввод

    /** Что под курсором: кнопка или строка списка функций. Возвращает true, если клик обработан. */
    public static boolean click(UiGraph g, Layout lay, Env env, State st, double mx, double my, int button,
                                java.util.function.Consumer<String> actions) {
        boolean fired = false;
        for (int i = lay.items.size() - 1; i >= 0; i--) {
            Item it = lay.items.get(i);
            if (!it.in(mx, my)) continue;
            UiGraph.Node n = it.n;
            if (isCircle(n)) {
                double r = Math.min(it.w, it.h) / 2.0, ddx = mx - (it.x + it.w / 2.0), ddy = my - (it.y + it.h / 2.0);
                if (ddx * ddx + ddy * ddy > r * r) continue;
            }
            if (!fired && button == 0 && UiAnim.wired(n)) { fired = true; UiAnim.fire(n, "click"); }
            if (n.type.equals("button") && button == 0) {
                actions.accept(n.get("action"));
                return true;
            }
            if (n.type.equals("modules") && button == 0) {
                List<Module> list = modulesOf(n.get("category"));
                int rowH = Math.max(10, (int) n.num("rowH", 16));
                int idx = (int) ((my - it.y + st.scroll.getOrDefault(n.id, 0.0)) / rowH);
                if (idx >= 0 && idx < list.size()) { list.get(idx).toggle(); return true; }
            }
        }
        return false;
    }

    public static boolean scroll(Layout lay, State st, double mx, double my, double amount) {
        for (int i = lay.items.size() - 1; i >= 0; i--) {
            Item it = lay.items.get(i);
            if (it.n.type.equals("modules") && it.in(mx, my)) {
                int rowH = Math.max(10, (int) it.n.num("rowH", 16));
                st.scroll.merge(it.n.id, -amount * rowH * 2, Double::sum);
                return true;
            }
        }
        return false;
    }
}
