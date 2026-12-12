package dev.ocl.client.gui;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.ocl.client.anim.AnimChannels;
import dev.ocl.client.anim.AnimDef;
import dev.ocl.client.anim.AnimEngine;
import dev.ocl.client.anim.AnimEvents;
import dev.ocl.client.anim.AnimExpr;
import dev.ocl.client.anim.AnimPresets;
import dev.ocl.client.anim.Easing;
import dev.ocl.client.module.misc.AnimationsModule;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Полноэкранный редактор анимаций (Game engine → Анимации → «Открыть редактор»).
 *
 * Слева — библиотека анимаций, в центре — дорожки и таймлайн в двух видах: «График» (кривые со значениями, ручки Безье)
 * и «Лист» (ключи по дорожкам), справа — инспектор (анимация, дорожка, ключ, метки). Внизу — управление просмотром.
 * Всё видно в игре сразу: пока экран открыт, мир не на паузе, а бегунок «замораживает» анимацию на нужном моменте, так что
 * рука, камера и вспышка меняются под курсором. Кнопка «Просмотр» (Tab) прячет панели, чтобы увидеть результат целиком.
 * Отмена и повтор (Ctrl+Z, Ctrl+Y) работают для всей библиотеки. Всё сохраняется само.
 */
public class AnimEditorScreen extends OclScreen {
    private static final Gson GSON = new Gson();

    // цвета
    private static final int C_PANEL = 0xEE121217, C_PANEL2 = 0xEE1A1A21, C_CANVAS = 0xEA0C0C10, C_LINE = 0xFF2C2C36;
    private static final int C_DIM = 0xFF8A8A94, C_TEXT = 0xFFE8E8EE, C_PLAY = 0xFFFFD060, C_ACC = 0xFF4C8DFF, C_BAD = 0xFFFF6B6B;

    // ------------------------------------------------------------------ состояние
    private final Screen parent;
    private AnimDef.Anim cur;
    private AnimDef.Track selTrack;
    private final Map<AnimDef.Key, AnimDef.Track> selKeys = new IdentityHashMap<>();
    private AnimDef.Key primary;
    private final Map<AnimDef.Track, Boolean> hidden = new IdentityHashMap<>();
    private AnimDef.Track soloTrack;
    private AnimDef.Marker selMark;

    private int mode;                       // 0 график, 1 лист
    private int inspTab;                    // 0 анимация, 1 дорожка
    private boolean showLib = true, showInsp = true, preview, loopPrev = true, playing;
    private double playhead;                // доля 0..1
    private int snapMs = 10;
    private String libSearch = "";
    private final Map<String, Boolean> folderOpen = new java.util.HashMap<>();

    // вид (миллисекунды и значения)
    private double vx0, vxs = 1, vyc, vys = 4;
    private boolean viewInit;
    private double libScroll, inspScroll, rowScroll;

    // раскладка
    private TextRenderer tr;
    private int curMx, curMy;
    private int cvX, cvY, cvW, cvH;         // холст
    private int rulerY, markY, gutX, gutW, rowsTop, rowsH;
    private int libX, libW, inspX, inspW, topH = 22, botH = 22;

    // ------------------------------------------------------------------ зоны мыши
    private interface Press { void on(double mx, double my, int btn); }
    private interface Drag { void on(double mx, double my, double dx, double dy); }

    private static final class Zone {
        int x, y, w, h, cx, cy, cw, ch;
        Press press;
        Drag drag;
        Runnable rel;
        String tip;

        boolean in(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h && mx >= cx && mx < cx + cw && my >= cy && my < cy + ch;
        }
        Zone drag(Drag d) { drag = d; return this; }
        Zone rel(Runnable r) { rel = r; return this; }
        Zone tip(String t) { tip = t; return this; }
    }

    private final List<Zone> zones = new ArrayList<>();
    private Zone cap;
    private int[] clip;

    private Zone zone(int x, int y, int w, int h, Press p) {
        Zone z = new Zone();
        z.x = x; z.y = y; z.w = w; z.h = h; z.press = p;
        if (clip != null) { z.cx = clip[0]; z.cy = clip[1]; z.cw = clip[2]; z.ch = clip[3]; }
        else { z.cx = 0; z.cy = 0; z.cw = 100000; z.ch = 100000; }
        zones.add(z);
        return z;
    }

    private void setClip(DrawContext ctx, int x, int y, int w, int h) {
        clip = new int[]{x, y, w, h};
        ctx.enableScissor(x, y, x + w, y + h);
    }

    private void endClip(DrawContext ctx) {
        ctx.disableScissor();
        clip = null;
    }

    private boolean hover(int x, int y, int w, int h) {
        if (popup != null) return false;
        if (clip != null && (curMx < clip[0] || curMx >= clip[0] + clip[2] || curMy < clip[1] || curMy >= clip[1] + clip[3])) return false;
        return curMx >= x && curMx < x + w && curMy >= y && curMy < y + h;
    }

    // ------------------------------------------------------------------ жизнь экрана

    public AnimEditorScreen(Screen parent, AnimDef.Anim initial) {
        super(Text.literal("Редактор анимаций"));
        this.parent = parent;
        AnimDef.Store st = AnimEngine.store();
        if (initial != null && st.anims.contains(initial)) cur = initial;
        else if (!st.anims.isEmpty()) cur = st.anims.get(0);
        if (cur != null) selTrack = cur.tracks.isEmpty() ? null : cur.tracks.get(0);
        lastSnap = snapshot();
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void close() {
        commitEdit();
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    public void removed() {
        AnimEngine.clearScrub();
        AnimEngine.setSolo(null);
        if (cur != null) AnimEngine.kill(cur);
        AnimEngine.flush(true);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(): мир под редактором должен оставаться чётким — на нём видна анимация
    }

    // ------------------------------------------------------------------ отмена и повтор
    private String lastSnap;
    private final ArrayDeque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    private String snapshot() { return GSON.toJson(AnimEngine.store().anims); }

    /** Вызывается после каждого действия: если библиотека изменилась — запоминает шаг для отмены и сохраняет. */
    private void checkpoint() {
        String s = snapshot();
        if (s.equals(lastSnap)) return;
        undo.push(lastSnap);
        while (undo.size() > 120) undo.removeLast();
        redo.clear();
        lastSnap = s;
        AnimEngine.markDirty();
    }

    private void restore(String json) {
        String curId = cur == null ? "" : cur.id;
        int ti = cur == null || selTrack == null ? -1 : cur.tracks.indexOf(selTrack);
        List<AnimDef.Anim> list = GSON.fromJson(json, new TypeToken<List<AnimDef.Anim>>() {}.getType());
        AnimDef.Store st = AnimEngine.store();
        AnimEngine.stop("");
        st.anims.clear();
        st.anims.addAll(list);
        st.fix();
        cur = st.byId(curId);
        if (cur == null && !st.anims.isEmpty()) cur = st.anims.get(0);
        selTrack = cur == null || cur.tracks.isEmpty() ? null : cur.tracks.get(Math.max(0, Math.min(ti, cur.tracks.size() - 1)));
        selKeys.clear();
        primary = null;
        selMark = null;
        hidden.clear();
        soloTrack = null;
        AnimEngine.setSolo(null);
        lastSnap = snapshot();
        AnimEngine.markDirty();
    }

    private void doUndo() {
        commitEdit();
        if (undo.isEmpty()) { Toasts.push("Больше нечего отменять"); return; }
        redo.push(snapshot());
        restore(undo.pop());
    }

    private void doRedo() {
        commitEdit();
        if (redo.isEmpty()) { Toasts.push("Нечего повторять"); return; }
        undo.push(snapshot());
        restore(redo.pop());
    }

    // ------------------------------------------------------------------ текстовый ввод
    private String editKey;
    private StringBuilder editBuf = new StringBuilder();
    private boolean editFresh, editNum;
    private int editMax = 40;
    private Consumer<String> editApply;

    private void beginEdit(String key, String init, boolean num, int max, Consumer<String> apply) {
        commitEdit();
        editKey = key;
        editBuf = new StringBuilder(init == null ? "" : init);
        editFresh = true;
        editNum = num;
        editMax = max;
        editApply = apply;
    }

    private void commitEdit() {
        if (editKey == null) return;
        Consumer<String> a = editApply;
        String v = editBuf.toString();
        editKey = null;
        editApply = null;
        if (a != null) a.accept(v);
        checkpoint();
    }

    private void cancelEdit() { editKey = null; editApply = null; }

    private void typeChar(char c) {
        if (editKey == null || c < 32 || c == 127) return;
        if (editNum && "0123456789-+.,".indexOf(c) < 0) return;
        if (editFresh) { editBuf.setLength(0); editFresh = false; }
        if (editBuf.length() < editMax) editBuf.append(c);
    }

    // ------------------------------------------------------------------ рисование: примитивы

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    private static String fmt(double v, int dec) {
        if (dec <= 0) return String.valueOf((long) Math.rint(v));
        String s = String.format(Locale.ROOT, "%." + dec + "f", v);
        if (s.indexOf('.') >= 0) { s = s.replaceAll("0+$", ""); if (s.endsWith(".")) s = s.substring(0, s.length() - 1); }
        return s.equals("-0") ? "0" : s;
    }

    private void text(DrawContext ctx, String s, int x, int y, int color) { ctx.drawText(tr, s, x, y, color, false); }

    private void textTrim(DrawContext ctx, String s, int x, int y, int w, int color) { ctx.drawText(tr, tr.trimToWidth(s, Math.max(0, w)), x, y, color, false); }

    private void line(DrawContext ctx, double x1, double y1, double x2, double y2, int color) {
        double dx = x2 - x1, dy = y2 - y1;
        int n = (int) Math.max(Math.abs(dx), Math.abs(dy));
        if (n == 0) { ctx.fill((int) x1, (int) y1, (int) x1 + 1, (int) y1 + 1, color); return; }
        n = Math.min(n, 4000);
        for (int i = 0; i <= n; i++) {
            int x = (int) Math.round(x1 + dx * i / n), y = (int) Math.round(y1 + dy * i / n);
            ctx.fill(x, y, x + 1, y + 1, color);
        }
    }

    private void btn(DrawContext ctx, int x, int y, int w, int h, String label, boolean on, String tip, Runnable act) {
        boolean hov = hover(x, y, w, h);
        Render2D.round(ctx, x, y, w, h, on ? C_ACC : hov ? Theme.CARD_HI : Theme.CARD);
        String t = tr.trimToWidth(label, w - 4);
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2, on || hov ? 0xFFFFFFFF : 0xFFB4B4BE, false);
        zone(x, y, w, h, (mx, my, b) -> { if (b == 0) act.run(); }).tip(tip);
    }

    private void textField(DrawContext ctx, int x, int y, int w, int h, String key, String value, String hint, int max, Consumer<String> apply) {
        boolean ed = key.equals(editKey);
        Render2D.round(ctx, x, y, w, h, ed ? Theme.CARD_HI : Theme.CARD);
        if (ed) Render2D.outline(ctx, x, y, w, h, C_ACC);
        String shown = ed ? editBuf.toString() : value;
        if (shown.isEmpty() && !ed) textTrim(ctx, hint, x + 4, y + (h - 8) / 2, w - 8, 0xFF5E5E68);
        else {
            String s = tr.trimToWidth(shown, w - 10, true);
            text(ctx, s, x + 4, y + (h - 8) / 2, C_TEXT);
            if (ed && (System.currentTimeMillis() / 500) % 2 == 0) ctx.fill(x + 5 + tr.getWidth(s), y + 2, x + 6 + tr.getWidth(s), y + h - 2, C_TEXT);
        }
        zone(x, y, w, h, (mx, my, b) -> { if (b == 0 && !key.equals(editKey)) beginEdit(key, value, false, max, apply); });
    }

    /** Число: тяни мышью, чтобы менять; клик без движения — ввод с клавиатуры (Shift при тяге — точнее). */
    private void numBox(DrawContext ctx, int x, int y, int w, int h, String key, double v, double min, double max, double perPx, int dec, String suffix, DoubleConsumer set) {
        boolean ed = key.equals(editKey);
        boolean hov = hover(x, y, w, h);
        Render2D.round(ctx, x, y, w, h, ed ? Theme.CARD_HI : hov ? 0xFF22222A : Theme.CARD);
        if (ed) Render2D.outline(ctx, x, y, w, h, C_ACC);
        else if (max > min && max - min < 1e8) {
            double f = clamp((v - min) / (max - min), 0, 1);
            ctx.fill(x + 1, y + h - 2, x + 1 + (int) ((w - 2) * f), y + h - 1, 0x884C8DFF);
        }
        String shown = ed ? editBuf.toString() : fmt(v, dec) + (suffix.isEmpty() ? "" : " " + suffix);
        shown = tr.trimToWidth(shown, w - 4, ed);
        text(ctx, shown, x + (w - tr.getWidth(shown)) / 2, y + (h - 8) / 2, C_TEXT);
        if (ed && (System.currentTimeMillis() / 500) % 2 == 0) { int cxp = x + (w + tr.getWidth(shown)) / 2; ctx.fill(cxp + 1, y + 2, cxp + 2, y + h - 2, C_TEXT); }
        final double[] st = new double[3];
        zone(x, y, w, h, (mx, my, b) -> {
            if (b != 0) return;
            commitEdit();
            st[0] = mx; st[1] = v; st[2] = 0;
        }).drag((mx, my, dx, dy) -> {
            if (Math.abs(mx - st[0]) > 2) st[2] = 1;
            if (st[2] > 0) {
                double nv = clamp(st[1] + (mx - st[0]) * perPx * (Compat.shiftDown() ? 0.1 : 1), min, max);
                double p10 = Math.pow(10, Math.max(0, dec));
                set.accept(Math.rint(nv * p10) / p10);
            }
        }).rel(() -> {
            if (st[2] == 0) beginEdit(key, fmt(v, dec), true, 12, s -> {
                try { set.accept(clamp(Double.parseDouble(s.replace(',', '.')), min, max)); } catch (NumberFormatException ignored) {}
            });
        }).tip("Тяни влево/вправо или кликни и введи число");
    }

    private void toggle(DrawContext ctx, int x, int y, int w, int h, String label, boolean on, Consumer<Boolean> set) {
        btn(ctx, x, y, w, h, label, on, null, () -> set.accept(!on));
    }

    // ------------------------------------------------------------------ всплывающие списки
    private static final class Popup {
        int x, y, w;
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();
        boolean search;
        String q = "";
        double scroll;
        int rx, ry, rw, rh, rows;       // где нарисован в последний раз
        List<Integer> shown = new ArrayList<>();

        Popup item(String l, Runnable r) { labels.add(l); acts.add(r); colors.add(0); return this; }
        Popup item(String l, int color, Runnable r) { labels.add(l); acts.add(r); colors.add(color); return this; }
        Popup head(String l) { labels.add(l); acts.add(null); colors.add(0); return this; }
    }

    private Popup popup;

    private Popup openPopup(int x, int y, int w, boolean searchable) {
        commitEdit();
        Popup p = new Popup();
        p.x = x; p.y = y; p.w = w; p.search = searchable;
        popup = p;
        return p;
    }

    private void drawPopup(DrawContext ctx) {
        if (popup == null) return;
        Popup p = popup;
        p.shown.clear();
        String q = p.q.toLowerCase(Locale.ROOT);
        for (int i = 0; i < p.labels.size(); i++) {
            if (q.isEmpty() || (p.acts.get(i) != null && p.labels.get(i).toLowerCase(Locale.ROOT).contains(q))) p.shown.add(i);
        }
        int rowH = 13, head = p.search ? 16 : 0;
        int maxRows = Math.max(3, Math.min(18, (height - 20 - head) / rowH));
        p.rows = Math.min(maxRows, p.shown.size());
        int h = p.rows * rowH + 4 + head;
        int x = Math.max(2, Math.min(p.x, width - p.w - 2)), y = p.y;
        if (y + h > height - 2) y = Math.max(2, height - h - 2);
        p.scroll = clamp(p.scroll, 0, Math.max(0, p.shown.size() - p.rows));
        p.rx = x; p.ry = y; p.rw = p.w; p.rh = h;
        Render2D.round(ctx, x, y, p.w, h, 0xFF101014);
        Render2D.outline(ctx, x, y, p.w, h, C_ACC);
        if (p.search) {
            ctx.fill(x + 3, y + 3, x + p.w - 3, y + 14, 0xFF1D1D23);
            String s = p.q.isEmpty() ? "поиск…" : p.q;
            textTrim(ctx, s, x + 6, y + 5, p.w - 12, p.q.isEmpty() ? 0xFF5E5E68 : C_TEXT);
        }
        int start = (int) p.scroll;
        for (int i = 0; i < p.rows; i++) {
            int idx = start + i;
            if (idx >= p.shown.size()) break;
            int li = p.shown.get(idx);
            int ry = y + 2 + head + i * rowH;
            Runnable act = p.acts.get(li);
            boolean hov = act != null && curMx >= x && curMx < x + p.w && curMy >= ry && curMy < ry + rowH;
            if (hov) ctx.fill(x + 2, ry, x + p.w - 2, ry + rowH, 0x553A6BD0);
            int col = p.colors.get(li);
            if (act == null) textTrim(ctx, p.labels.get(li), x + 5, ry + 3, p.w - 10, 0xFF6FA8FF);
            else textTrim(ctx, p.labels.get(li), x + 9, ry + 3, p.w - 14, col != 0 ? col : hov ? 0xFFFFFFFF : 0xFFC8C8D0);
        }
        if (p.shown.size() > p.rows) {
            int bh = Math.max(10, (p.rh - 4 - head) * p.rows / p.shown.size());
            int by = y + 2 + head + (int) ((p.rh - 4 - head - bh) * (p.scroll / Math.max(1, p.shown.size() - p.rows)));
            ctx.fill(x + p.w - 3, by, x + p.w - 1, by + bh, 0x66FFFFFF);
        }
    }

    /** Возвращает true, если клик обработан попапом. */
    private boolean popupClick(double mx, double my) {
        Popup p = popup;
        if (p == null) return false;
        if (mx >= p.rx && mx < p.rx + p.rw && my >= p.ry && my < p.ry + p.rh) {
            int head = p.search ? 16 : 0;
            int row = (int) ((my - p.ry - 2 - head) / 13);
            if (row >= 0 && row < p.rows) {
                int idx = (int) p.scroll + row;
                if (idx < p.shown.size()) {
                    Runnable r = p.acts.get(p.shown.get(idx));
                    if (r != null) { popup = null; r.run(); checkpoint(); }
                }
            }
            return true;
        }
        popup = null;
        return true;
    }

    // ------------------------------------------------------------------ вид, цвета, выбор

    private double dur() { return cur == null ? 300 : cur.duration; }

    private double msToX(double ms) { return cvX + (ms - vx0) * vxs; }
    private double xToMs(double x) { return vx0 + (x - cvX) / vxs; }
    private double valToY(double v) { return cvY + cvH / 2.0 - (v - vyc) * vys; }
    private double yToVal(double y) { return vyc + (cvY + cvH / 2.0 - y) / vys; }
    private double snap(double ms) { return snapMs > 0 ? Math.rint(ms / snapMs) * snapMs : ms; }

    private static double niceStep(double raw) {
        if (raw <= 0 || Double.isNaN(raw)) return 1;
        double p = Math.pow(10, Math.floor(Math.log10(raw)));
        double f = raw / p;
        return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p;
    }

    private static int chColor(String ch) {
        if (ch == null) return 0xFFAAAAAA;
        if (ch.startsWith("vanilla")) return 0xFF8BE36B;
        if (ch.equals("flash")) return 0xFFFF7BC0;
        if (ch.equals("cam.yaw")) return 0xFFFFB347;
        if (ch.equals("cam.pitch")) return 0xFFFFD27A;
        if (ch.equals("cam.fov")) return 0xFFFF8A4A;
        String s = ch.substring(ch.lastIndexOf('.') + 1);
        switch (s) {
            case "x": case "rx": case "sx": case "px": return 0xFFFF6B6B;
            case "y": case "ry": case "sy": case "py": return 0xFF7BE06F;
            case "z": case "rz": case "sz": case "pz": return 0xFF6FA8FF;
            case "s": return 0xFFFFE066;
            default: return 0xFFCCCCCC;
        }
    }

    private static int alpha(int argb, int a) { return (a << 24) | (argb & 0xFFFFFF); }

    private String trackName(AnimDef.Track t) { return t.name != null && !t.name.isEmpty() ? t.name : AnimChannels.shortTitle(t.ch); }

    private boolean isHidden(AnimDef.Track t) { return hidden.containsKey(t); }

    // положение ключа на экране с учётом множителя, смещения, повторов и сдвига дорожки
    private double dispV(AnimDef.Track t, double v) { return v * t.mul + t.off; }
    private double rawV(AnimDef.Track t, double shown) { return (shown - t.off) / (Math.abs(t.mul) < 1e-6 ? 1 : t.mul); }
    private double keyMs(AnimDef.Track t, double keyT) { return (keyT / Math.max(1, t.cycles) + t.shift) * dur(); }
    private double msToKeyT(AnimDef.Track t, double ms) { return (ms / dur() - t.shift) * Math.max(1, t.cycles); }

    private void clearSel() { selKeys.clear(); primary = null; }

    private void selectKey(AnimDef.Track t, AnimDef.Key k, boolean add) {
        if (!add) selKeys.clear();
        if (add && selKeys.containsKey(k)) { selKeys.remove(k); if (primary == k) primary = null; return; }
        selKeys.put(k, t);
        primary = k;
        selTrack = t;
    }

    private void fitView() {
        double d = dur();
        vx0 = -d * 0.04;
        vxs = Math.max(0.005, Math.max(40, cvW) / (d * 1.08));
        double lo = 0, hi = 0;
        boolean any = false;
        if (cur != null) for (AnimDef.Track t : cur.tracks) {
            if (isHidden(t)) continue;
            for (int i = 0; i <= 48; i++) {
                double v = t.at(i / 48.0, d, 1);
                if (!any) { lo = hi = v; any = true; } else { lo = Math.min(lo, v); hi = Math.max(hi, v); }
            }
            for (AnimDef.Key k : t.keys) { double v = dispV(t, k.v); lo = Math.min(lo, v); hi = Math.max(hi, v); }
        }
        lo = Math.min(lo, 0);
        hi = Math.max(hi, 0);
        double minSpan = selTrack != null ? Math.max(2, Math.abs(AnimChannels.sample(selTrack.ch)) * 0.8) : 4;
        double span = Math.max(hi - lo, minSpan) * 1.3;
        vyc = (hi + lo) / 2;
        vys = Math.max(0.0001, Math.max(60, cvH) / span);
        viewInit = true;
    }

    private void selectAnim(AnimDef.Anim a) {
        commitEdit();
        if (cur != null) AnimEngine.kill(cur);
        cur = a;
        selTrack = a == null || a.tracks.isEmpty() ? null : a.tracks.get(0);
        clearSel();
        selMark = null;
        hidden.clear();
        soloTrack = null;
        AnimEngine.setSolo(null);
        playing = false;
        playhead = 0;
        viewInit = false;
        inspScroll = 0;
        rowScroll = 0;
        popup = null;
    }

    // ------------------------------------------------------------------ действия над библиотекой и дорожками

    private String uniqueName(String base) {
        String n = base;
        int k = 2;
        while (AnimEngine.store().find(n) != null) n = base + " " + (k++);
        return n;
    }

    private AnimDef.Anim addAnim(AnimDef.Anim a) {
        AnimDef.Store st = AnimEngine.store();
        a.id = st.newId();
        a.name = uniqueName(a.name);
        st.fixAnim(a);
        st.anims.add(a);
        selectAnim(a);
        AnimEngine.markDirty();
        return a;
    }

    private void newAnim() {
        AnimDef.Anim a = new AnimDef.Anim();
        a.name = "Новая анимация";
        a.tracks.add(new AnimDef.Track("hand.rx", "out", 0, 0, 0.3, AnimChannels.sample("hand.rx"), 1, 0));
        addAnim(a);
    }

    private void duplicateAnim(AnimDef.Anim src) {
        AnimDef.Anim c = src.copy();
        c.name = src.name + " копия";
        addAnim(c);
    }

    private void deleteAnim(AnimDef.Anim a) {
        AnimDef.Store st = AnimEngine.store();
        int i = st.anims.indexOf(a);
        AnimEngine.kill(a);
        st.anims.remove(a);
        if (a == cur) selectAnim(st.anims.isEmpty() ? null : st.anims.get(Math.max(0, Math.min(i, st.anims.size() - 1))));
        AnimEngine.markDirty();
    }

    private void exportAnim(AnimDef.Anim a) {
        try {
            MinecraftClient.getInstance().keyboard.setClipboard(GSON.toJson(a));
            Toasts.push("Анимация «" + a.name + "» скопирована в буфер обмена");
        } catch (Throwable t) {
            Toasts.push("Не удалось скопировать в буфер");
        }
    }

    private void importClipboard() {
        String cb;
        try { cb = MinecraftClient.getInstance().keyboard.getClipboard(); } catch (Throwable t) { cb = null; }
        if (cb == null || cb.isBlank()) { Toasts.push("В буфере обмена пусто"); return; }
        try {
            String s = cb.strip();
            List<AnimDef.Anim> list;
            if (s.startsWith("[")) list = GSON.fromJson(s, new TypeToken<List<AnimDef.Anim>>() {}.getType());
            else { list = new ArrayList<>(); list.add(GSON.fromJson(s, AnimDef.Anim.class)); }
            int n = 0;
            for (AnimDef.Anim a : list) {
                if (a == null || a.tracks == null || a.tracks.isEmpty()) continue;
                if (a.name == null || a.name.isBlank()) a.name = "Импорт";
                addAnim(a);
                n++;
            }
            Toasts.push(n == 0 ? "В буфере нет анимации" : "Импортировано анимаций: " + n);
        } catch (RuntimeException e) {
            Toasts.push("Буфер не похож на анимацию (JSON из «Экспорт»)");
        }
    }

    private void addTrack(String ch) {
        if (cur == null) return;
        double s = AnimChannels.sample(ch);
        AnimDef.Track t = new AnimDef.Track(ch, "out", 0, 0, 0.3, s, 1, 0);
        cur.tracks.add(t);
        selTrack = t;
        clearSel();
        viewInit = false;
    }

    private void deleteTrack(AnimDef.Track t) {
        if (cur == null) return;
        int i = cur.tracks.indexOf(t);
        cur.tracks.remove(t);
        hidden.remove(t);
        if (soloTrack == t) { soloTrack = null; AnimEngine.setSolo(null); }
        clearSel();
        selTrack = cur.tracks.isEmpty() ? null : cur.tracks.get(Math.max(0, Math.min(i, cur.tracks.size() - 1)));
    }

    private void moveTrack(AnimDef.Track t, int d) {
        int i = cur.tracks.indexOf(t), j = i + d;
        if (i < 0 || j < 0 || j >= cur.tracks.size()) return;
        java.util.Collections.swap(cur.tracks, i, j);
    }

    private void openChannelPopup(int x, int y, Consumer<String> pick) {
        Popup p = openPopup(x, y, 220, true);
        for (String g : AnimChannels.GROUPS) {
            p.head("— " + g);
            for (AnimChannels.Ch c : AnimChannels.ALL) {
                if (!c.group().equals(g)) continue;
                p.item(g + ": " + c.title(), () -> pick.accept(c.id()));
            }
        }
    }

    private void openEasePopup(int x, int y, boolean withSpecial, Consumer<String> pick) {
        Popup p = openPopup(x, y, 200, true);
        if (withSpecial) {
            p.head("— Режимы");
            p.item("Как у дорожки", () -> pick.accept(""));
            p.item("Ступенька (без перехода)", () -> pick.accept(Easing.HOLD));
            p.item("Кривая Безье (ручки)", () -> pick.accept(Easing.BEZIER));
        }
        p.head("— Плавности");
        for (int i = 0; i < Easing.IDS.length; i++) {
            String id = Easing.IDS[i];
            p.item(Easing.TITLES[i], () -> pick.accept(id));
        }
    }

    private void openTriggerPopup(int x, int y, boolean allowNone, Consumer<String> pick) {
        Popup p = openPopup(x, y, 220, true);
        if (allowNone) p.item("— нет —", () -> pick.accept(""));
        for (String g : AnimEvents.GROUPS) {
            p.head("— " + g);
            for (AnimEvents.Ev e : AnimEvents.ALL) if (e.group().equals(g)) p.item(e.title(), () -> pick.accept(e.id()));
        }
        List<String> custom = AnimEngine.store().events;
        p.head("— Свои события" + (custom.isEmpty() ? " (создай на странице «Анимации» → «События»)" : ""));
        for (String ev : custom) p.item(ev, () -> pick.accept(ev));
    }

    // ------------------------------------------------------------------ просмотр

    private void togglePlay() {
        if (cur == null) return;
        if (playing) { playing = false; AnimEngine.kill(cur); return; }
        if (!AnimEngine.isRunning()) { Toasts.push("Включи движок анимаций (кнопка сверху)"); return; }
        playing = true;
        AnimEngine.clearScrub();
        AnimEngine.kill(cur);
        AnimEngine.test(cur);
    }

    private void stopPlay() {
        playing = false;
        playhead = 0;
        if (cur != null) AnimEngine.kill(cur);
    }

    private void playbackTick() {
        if (cur == null) { AnimEngine.clearScrub(); return; }
        if (playing) {
            if (!AnimEngine.isRunning()) { playing = false; return; }
            double p = AnimEngine.progress(cur);
            if (p >= 0) playhead = p;
            else if (loopPrev) AnimEngine.test(cur);
            else { playing = false; playhead = 0; }
        } else {
            AnimEngine.scrub(cur, playhead);
        }
        AnimEngine.setSolo(soloTrack);
    }

    private void setPlayheadFromX(double mx) {
        if (cur == null) return;
        if (playing) { playing = false; AnimEngine.kill(cur); }
        double ms = snap(clamp(xToMs(mx), 0, dur()));
        playhead = clamp(ms / dur(), 0, 1);
    }

    // ------------------------------------------------------------------ главный рисунок

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        tr = textRenderer;
        curMx = mouseX;
        curMy = mouseY;
        zones.clear();
        clip = null;
        hoverInfo = null;
        AnimDef.Store st = AnimEngine.store();
        if (cur != null && !st.anims.contains(cur)) selectAnim(st.anims.isEmpty() ? null : st.anims.get(0));
        if (cur == null && !st.anims.isEmpty()) selectAnim(st.anims.get(0));
        if (selTrack != null && (cur == null || !cur.tracks.contains(selTrack))) selTrack = cur == null || cur.tracks.isEmpty() ? null : cur.tracks.get(0);

        topH = 22;
        botH = 22;
        if (preview) {
            renderPreview(ctx);
        } else {
            libW = showLib ? (width < 520 ? 100 : 126) : 0;
            inspW = showInsp ? (width < 520 ? 140 : 176) : 0;
            int cw0 = width - libW - inspW;
            gutX = libW;
            gutW = Math.max(70, Math.min(112, cw0 / 4));
            rulerY = topH;
            markY = rulerY + 14;
            cvX = gutX + gutW;
            cvY = markY + 10;
            cvW = Math.max(40, cw0 - gutW);
            cvH = Math.max(40, height - botH - cvY);
            if (!viewInit) fitView();
            playbackTick();

            ctx.fill(0, 0, width, topH, C_PANEL);
            ctx.fill(0, height - botH, width, height, C_PANEL);
            ctx.fill(0, topH, width, topH + 1, C_LINE);
            ctx.fill(0, height - botH - 1, width, height - botH, C_LINE);
            if (showLib) drawLibrary(ctx);
            drawGutter(ctx);
            ctx.fill(cvX, rulerY, cvX + cvW, cvY, C_PANEL2);
            if (cur == null) {
                ctx.fill(cvX, cvY, cvX + cvW, cvY + cvH, C_CANVAS);
                text(ctx, "Нет анимаций. Нажми «+ Новая» или выбери шаблон слева.", cvX + 10, cvY + 10, C_DIM);
            } else {
                if (mode == 0) drawGraph(ctx); else drawSheet(ctx);
                drawRuler(ctx);
            }
            if (showInsp) drawInspector(ctx);
        }
        drawTopBar(ctx);
        drawBottomBar(ctx);
        drawPopup(ctx);
        // подсказка под курсором
        if (popup == null) for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (z.tip != null && z.in(mouseX, mouseY)) { Render2D.tooltip(ctx, tr, z.tip, mouseX, mouseY, width); break; }
        }
    }

    private String hoverInfo;

    private void renderPreview(DrawContext ctx) {
        rulerY = height - botH - 16;
        cvX = 8;
        cvW = width - 16;
        cvY = rulerY;
        cvH = 16;
        vx0 = -dur() * 0.02;
        vxs = cvW / (dur() * 1.04);
        viewInit = false;
        playbackTick();
        ctx.fill(0, rulerY, width, height, C_PANEL);
        ctx.fill(0, rulerY, width, rulerY + 1, C_LINE);
        if (cur != null) drawRuler(ctx);
        text(ctx, "Просмотр: тяни по шкале внизу, Пробел — играть, Tab — вернуться к редактору", 8, topH + 6, 0xFFFFFFFF);
    }

    // ------------------------------------------------------------------ верхняя и нижняя панели

    private void drawTopBar(DrawContext ctx) {
        int y = 2, h = 18;
        int x = 4;
        btn(ctx, x, y, 40, h, "Назад", false, "Закрыть редактор (Esc)", this::close);
        x += 44;
        if (!preview) {
            btn(ctx, x, y, 38, h, "Библ.", showLib, "Показать или скрыть список анимаций", () -> { showLib = !showLib; viewInit = false; });
            x += 42;
        }
        int right = width - 4;
        if (!preview) {
            right -= 38; btn(ctx, right, y, 38, h, "Инсп.", showInsp, "Показать или скрыть панель свойств", () -> { showInsp = !showInsp; viewInit = false; });
            right -= 4;
        }
        right -= 58; btn(ctx, right, y, 58, h, "Просмотр", preview, "Спрятать панели и смотреть анимацию в игре (Tab)", () -> { preview = !preview; viewInit = false; });
        right -= 4;
        if (!preview) {
            right -= 54; btn(ctx, right, y, 54, h, snapMs == 0 ? "Шаг: нет" : "Шаг " + snapMs, snapMs > 0, "Привязка времени при перетаскивании ключей и бегунка", () -> {
                snapMs = snapMs == 0 ? 10 : snapMs == 10 ? 25 : snapMs == 25 ? 50 : snapMs == 50 ? 100 : 0;
            });
            right -= 4;
            right -= 32; btn(ctx, right, y, 32, h, "Лист", mode == 1, "Лист ключей по дорожкам", () -> mode = 1);
            right -= 40; btn(ctx, right, y, 40, h, "График", mode == 0, "Кривые со значениями и ручками Безье", () -> mode = 0);
            right -= 4;
            right -= 30; btn(ctx, right, y, 30, h, "Пов.", false, "Повторить (Ctrl+Y)", this::doRedo);
            right -= 30; btn(ctx, right, y, 30, h, "Отм.", false, "Отменить (Ctrl+Z)", this::doUndo);
            right -= 4;
        }
        // название или предупреждение о движке
        int room = right - x - 4;
        if (!AnimEngine.isRunning()) {
            if (room > 90) btn(ctx, x + 2, y, Math.min(room, 170), h, "Движок выключен — включить", true, "Без движка анимации не проигрываются и не видны в игре", () -> {
                AnimationsModule m = AnimationsModule.INSTANCE;
                if (m != null && !m.isEnabled()) m.toggle();
            });
        } else if (cur != null && room > 40) {
            textTrim(ctx, cur.name + (cur.on ? "" : "  (выключена)"), x + 4, y + 5, room, C_TEXT);
        }
    }

    private void drawBottomBar(DrawContext ctx) {
        int y = height - botH + 3, h = 16, x = 4;
        btn(ctx, x, y, 24, h, "|<", false, "В начало (Home)", () -> { setPlayheadFromX(msToX(0)); playhead = 0; });
        x += 28;
        btn(ctx, x, y, 34, h, playing ? "Пауза" : "Играть", playing, "Играть анимацию в игре (Пробел)", this::togglePlay);
        x += 38;
        btn(ctx, x, y, 24, h, "■", false, "Остановить и вернуться в начало", this::stopPlay);
        x += 28;
        btn(ctx, x, y, 44, h, loopPrev ? "Цикл: да" : "Цикл: нет", loopPrev, "Зацикливать просмотр", () -> loopPrev = !loopPrev);
        x += 48;
        String tl = cur == null ? "" : fmt(playhead * dur(), 0) + " / " + cur.duration + " мс";
        text(ctx, tl, x, y + 4, C_TEXT);
        x += tr.getWidth("00000 / 00000 мс") + 6;
        if (!preview) {
            btn(ctx, x, y, 50, h, "+ Ключ", false, "Добавить ключ на бегунке в выбранную дорожку (K)", this::addKeyAtPlayhead);
            x += 54;
            btn(ctx, x, y, 48, h, "Вписать", false, "Вписать всё в окно (F)", this::fitView);
            x += 52;
        }
        int right = width - 4;
        String info = hoverInfo != null ? hoverInfo : "";
        if (info.isEmpty() && cur != null && selTrack != null && primary != null) {
            info = "Ключ: " + fmt(primary.t * dur(), 0) + " мс · " + fmt(primary.v, 2) + " " + AnimChannels.unit(selTrack.ch);
        }
        if (!info.isEmpty()) textTrim(ctx, info, Math.max(x, right - 260), y + 4, Math.min(256, right - x), C_DIM);
    }

    private void addKeyAtPlayhead() {
        if (cur == null || selTrack == null) { Toasts.push("Сначала выбери дорожку"); return; }
        if (selTrack.lock) return;
        addKey(selTrack, msToKeyT(selTrack, playhead * dur()), selTrack.curve(msToKeyT(selTrack, playhead * dur())));
    }

    private AnimDef.Key addKey(AnimDef.Track t, double keyT, double v) {
        AnimDef.Key k = new AnimDef.Key(clamp(keyT, 0, 1), v);
        t.keys.add(k);
        t.sort();
        selKeys.clear();
        selKeys.put(k, t);
        primary = k;
        selTrack = t;
        return k;
    }

    private void deleteSelectedKeys() {
        int n = 0;
        for (Map.Entry<AnimDef.Key, AnimDef.Track> e : new ArrayList<>(selKeys.entrySet())) {
            AnimDef.Track t = e.getValue();
            if (t.lock || t.keys.size() <= 1) continue;
            t.keys.remove(e.getKey());
            n++;
        }
        clearSel();
        if (n == 0) Toasts.push("У дорожки должен остаться хотя бы один ключ");
    }

    // ------------------------------------------------------------------ библиотека

    private void drawLibrary(DrawContext ctx) {
        int x = 0, y = topH + 1, w = libW, h = height - topH - botH - 2;
        ctx.fill(x, y, x + w, y + h, C_PANEL);
        int bw = (w - 10) / 2;
        btn(ctx, x + 3, y + 3, bw, 14, "+ Новая", false, "Создать пустую анимацию", this::newAnim);
        final int px = x + 7 + bw, py = y + 19;
        btn(ctx, px, y + 3, bw, 14, "Шаблоны", false, "Готовые заготовки: берёшь и меняешь под себя", () -> openPresets(px, py));
        textField(ctx, x + 3, y + 20, w - 6, 14, "lib.search", libSearch, "поиск…", 24, s -> { libSearch = s; libScroll = 0; });
        int ly = y + 38, lh = h - 38 - 20;
        int hw = (w - 10) / 2;
        btn(ctx, x + 3, y + h - 17, hw, 14, "Импорт", false, "Вставить анимацию из буфера обмена (JSON)", this::importClipboard);
        btn(ctx, x + 7 + hw, y + h - 17, hw, 14, "Экспорт", false, "Скопировать выбранную анимацию в буфер обмена", () -> { if (cur != null) exportAnim(cur); });

        AnimDef.Store st = AnimEngine.store();
        String q = libSearch.toLowerCase(Locale.ROOT);
        java.util.LinkedHashMap<String, List<AnimDef.Anim>> groups = new java.util.LinkedHashMap<>();
        groups.put("", new ArrayList<>());
        for (AnimDef.Anim a : st.anims) {
            if (!q.isEmpty() && !a.name.toLowerCase(Locale.ROOT).contains(q) && !AnimEvents.title(a.trigger).toLowerCase(Locale.ROOT).contains(q)) continue;
            groups.computeIfAbsent(a.folder == null ? "" : a.folder, k -> new ArrayList<>()).add(a);
        }
        int total = 0;
        for (Map.Entry<String, List<AnimDef.Anim>> e : groups.entrySet()) {
            if (!e.getKey().isEmpty()) total += 13;
            if (e.getKey().isEmpty() || folderOpen.getOrDefault(e.getKey(), true)) total += e.getValue().size() * 21;
        }
        libScroll = clamp(libScroll, 0, Math.max(0, total - lh));
        setClip(ctx, x, ly, w, lh);
        int ry = ly - (int) libScroll;
        for (Map.Entry<String, List<AnimDef.Anim>> e : groups.entrySet()) {
            String folder = e.getKey();
            boolean open = folder.isEmpty() || folderOpen.getOrDefault(folder, true);
            if (!folder.isEmpty()) {
                text(ctx, (open ? "▾ " : "▸ ") + tr.trimToWidth(folder, w - 36) + " (" + e.getValue().size() + ")", x + 4, ry + 3, 0xFF6FA8FF);
                zone(x, ry, w, 13, (mx, my, b) -> { if (b == 0) folderOpen.put(folder, !open); });
                ry += 13;
            }
            if (!open) continue;
            for (AnimDef.Anim a : e.getValue()) {
                boolean sel = a == cur;
                Render2D.round(ctx, x + 2, ry, w - 4, 20, sel ? Theme.CARD_HI : Theme.CARD);
                if (sel) ctx.fill(x + 2, ry + 3, x + 4, ry + 17, C_ACC);
                ctx.fill(x + 8, ry + 6, x + 16, ry + 14, a.on ? 0xFF3FD07A : 0xFF55555E);
                textTrim(ctx, a.name, x + 20, ry + 3, w - 26, a.on ? C_TEXT : C_DIM);
                textTrim(ctx, AnimEvents.title(a.trigger), x + 20, ry + 12, w - 26, 0xFF6E6E78);
                zone(x + 2, ry, w - 4, 20, (mx, my, b) -> {
                    if (b == 0) { if (a != cur) selectAnim(a); }
                    else if (b == 1) { if (a != cur) selectAnim(a); openAnimMenu((int) mx, (int) my, a); }
                });
                zone(x + 6, ry + 4, 12, 12, (mx, my, b) -> { if (b == 0) a.on = !a.on; }).tip("Включить или выключить анимацию");
                ry += 21;
            }
        }
        endClip(ctx);
        if (st.anims.isEmpty()) text(ctx, "Пусто — создай или", x + 6, ly + 4, C_DIM);
        if (st.anims.isEmpty()) text(ctx, "возьми шаблон", x + 6, ly + 15, C_DIM);
    }

    private void openPresets(int x, int y) {
        Popup p = openPopup(x, y, 240, true);
        AnimDef.Store st = AnimEngine.store();
        for (AnimPresets.Preset pr : AnimPresets.all()) {
            p.item(pr.title(), () -> {
                for (String e : pr.events()) if (!st.events.contains(e)) st.events.add(e);
                addAnim(pr.anim().copy());
                Toasts.push("Добавлено: " + pr.title());
            });
        }
    }

    private void openAnimMenu(int x, int y, AnimDef.Anim a) {
        Popup p = openPopup(x, y, 150, false);
        p.item("Дублировать", () -> duplicateAnim(a));
        p.item(a.on ? "Выключить" : "Включить", () -> a.on = !a.on);
        p.item("Экспорт в буфер", () -> exportAnim(a));
        p.item("Удалить…", C_BAD, () -> {
            Popup c = openPopup(x, y, 170, false);
            c.item("Да, удалить «" + a.name + "»", C_BAD, () -> deleteAnim(a));
            c.item("Отмена", () -> {});
        });
    }

    // ------------------------------------------------------------------ список дорожек

    private static final int ROW = 15;

    private void miniBtn(DrawContext ctx, int x, int y, String label, boolean on, int onColor, String tip, Runnable act) {
        boolean hov = hover(x, y, 11, 11);
        Render2D.round(ctx, x, y, 11, 11, on ? onColor : hov ? Theme.CARD_HI : Theme.CARD);
        text(ctx, label, x + 3, y + 2, on ? 0xFF101014 : 0xFF9A9AA4);
        zone(x, y, 11, 11, (mx, my, b) -> { if (b == 0) act.run(); }).tip(tip);
    }

    private void drawGutter(DrawContext ctx) {
        ctx.fill(gutX, topH + 1, gutX + gutW, height - botH - 1, C_PANEL2);
        ctx.fill(gutX + gutW - 1, topH + 1, gutX + gutW, height - botH - 1, C_LINE);
        text(ctx, "Дорожки", gutX + 5, rulerY + 8, C_DIM);
        if (cur == null) return;
        btn(ctx, gutX + gutW - 20, rulerY + 5, 16, 13, "+", false, "Добавить дорожку: рука, камера, окно, вспышка, ванильные анимации", () -> openChannelPopup(gutX + gutW, rulerY + 18, this::addTrack));
        rowScroll = clamp(rowScroll, 0, Math.max(0, cur.tracks.size() * ROW - cvH));
        setClip(ctx, gutX, cvY, gutW - 1, cvH);
        for (int i = 0; i < cur.tracks.size(); i++) {
            AnimDef.Track t = cur.tracks.get(i);
            int ry = cvY + i * ROW - (int) rowScroll;
            if (ry + ROW < cvY || ry > cvY + cvH) continue;
            boolean sel = t == selTrack;
            ctx.fill(gutX, ry, gutX + gutW - 1, ry + ROW - 1, sel ? 0x444C8DFF : (i % 2 == 0 ? 0x10FFFFFF : 0));
            ctx.fill(gutX + 2, ry + 2, gutX + 5, ry + ROW - 3, alpha(chColor(t.ch), t.mute ? 0x55 : 0xFF));
            textTrim(ctx, (t.lock ? "# " : "") + trackName(t), gutX + 8, ry + 4, gutW - 8 - 38, t.mute || isHidden(t) ? 0xFF6E6E78 : sel ? 0xFFFFFFFF : 0xFFC8C8D0);
            zone(gutX, ry, gutW - 1, ROW - 1, (mx, my, b) -> {
                if (b == 0) { selTrack = t; clearSel(); }
                else if (b == 1) { selTrack = t; openTrackMenu((int) mx, (int) my, t); }
            });
            int bx = gutX + gutW - 38, by = ry + 2;
            miniBtn(ctx, bx, by, "V", !isHidden(t), 0xFF9AB4FF, "Показывать дорожку на графике (только в редакторе)", () -> { if (isHidden(t)) hidden.remove(t); else hidden.put(t, true); });
            miniBtn(ctx, bx + 12, by, "M", t.mute, C_BAD, "Заглушить дорожку: она не будет двигать канал", () -> t.mute = !t.mute);
            miniBtn(ctx, bx + 24, by, "S", t == soloTrack, C_PLAY, "Соло: в просмотре звучит только эта дорожка", () -> soloTrack = soloTrack == t ? null : t);
        }
        endClip(ctx);
        if (cur.tracks.isEmpty()) {
            text(ctx, "Нет дорожек.", gutX + 5, cvY + 4, C_DIM);
            text(ctx, "Нажми «+» выше", gutX + 5, cvY + 15, C_DIM);
        }
    }

    private final List<AnimDef.Key> kbuf = new ArrayList<>();
    private double kbufT0;

    private void copyKeys() {
        kbuf.clear();
        if (selKeys.isEmpty()) return;
        double t0 = 2;
        for (AnimDef.Key k : selKeys.keySet()) t0 = Math.min(t0, k.t);
        kbufT0 = t0;
        for (AnimDef.Key k : selKeys.keySet()) kbuf.add(k.copy());
        Toasts.push("Скопировано ключей: " + kbuf.size());
    }

    private void pasteKeys() {
        if (kbuf.isEmpty()) { Toasts.push("Буфер ключей пуст (Ctrl+C)"); return; }
        if (selTrack == null || selTrack.lock) { Toasts.push("Выбери дорожку, куда вставлять"); return; }
        double at = msToKeyT(selTrack, playhead * dur());
        clearSel();
        for (AnimDef.Key k : kbuf) {
            AnimDef.Key c = k.copy();
            c.t = clamp(at + (k.t - kbufT0), 0, 1);
            selTrack.keys.add(c);
            selKeys.put(c, selTrack);
            primary = c;
        }
        selTrack.sort();
    }

    private void openTrackMenu(int x, int y, AnimDef.Track t) {
        Popup p = openPopup(x, y, 170, false);
        p.item("Дублировать дорожку", () -> { AnimDef.Track c = t.copy(); cur.tracks.add(cur.tracks.indexOf(t) + 1, c); selTrack = c; clearSel(); });
        p.item("Вверх", () -> moveTrack(t, -1));
        p.item("Вниз", () -> moveTrack(t, 1));
        p.item(t.lock ? "Разблокировать" : "Заблокировать (ключи не двигаются)", () -> t.lock = !t.lock);
        p.item("Вставить ключи (Ctrl+V)", this::pasteKeys);
        p.item("Удалить дорожку", C_BAD, () -> deleteTrack(t));
    }

    // ------------------------------------------------------------------ шкала времени и метки

    private static int markColor(String kind) {
        return "play".equals(kind) ? 0xFF50D890 : "stop".equals(kind) ? 0xFFFF6B6B : 0xFFFFA040;
    }

    private boolean markDrag;

    private void drawRuler(DrawContext ctx) {
        double d = dur();
        setClip(ctx, cvX, rulerY, cvW, preview ? 16 : cvY - rulerY);
        ctx.fill(cvX, rulerY, cvX + cvW, rulerY + 14, 0xFF1A1A21);
        double step = Math.max(1, niceStep(64 / vxs));
        double first = Math.floor(vx0 / step) * step;
        for (double ms = first; msToX(ms) < cvX + cvW; ms += step) {
            int x = (int) Math.round(msToX(ms));
            if (x < cvX - 50) continue;
            ctx.fill(x, rulerY + 9, x + 1, rulerY + 14, 0xFF55555F);
            text(ctx, fmt(ms, 0), x + 2, rulerY + 2, C_DIM);
        }
        int x0 = (int) Math.round(msToX(0)), x1 = (int) Math.round(msToX(d));
        if (x0 > cvX) ctx.fill(cvX, rulerY, Math.min(x0, cvX + cvW), rulerY + 14, 0x66000000);
        if (x1 < cvX + cvW) ctx.fill(Math.max(x1, cvX), rulerY, cvX + cvW, rulerY + 14, 0x66000000);
        ctx.fill(x0, rulerY, x0 + 1, rulerY + 14, 0xFF9A9AA4);
        ctx.fill(x1, rulerY, x1 + 1, rulerY + 14, 0xFF9A9AA4);
        int px = (int) Math.round(msToX(playhead * d));
        for (int i = 0; i < 5; i++) ctx.fill(px - 4 + i, rulerY + i, px + 5 - i, rulerY + i + 1, C_PLAY);
        ctx.fill(px, rulerY + 5, px + 1, rulerY + 14, C_PLAY);
        zone(cvX, rulerY, cvW, 14, (mx, my, b) -> {
            if (b == 0) setPlayheadFromX(mx);
            else if (b == 2) { dragKind = 1; dragX0 = mx; dragVx0 = vx0; dragVyc = vyc; dragY0 = my; }
        }).drag((mx, my, dx, dy) -> {
            if (dragKind == 1) vx0 = dragVx0 - (mx - dragX0) / vxs;
            else setPlayheadFromX(mx);
        }).rel(() -> dragKind = 0).tip("Клик или тяни — переместить бегунок. Колесо — масштаб");
        if (!preview) {
            ctx.fill(cvX, markY, cvX + cvW, markY + 10, 0xFF15151B);
            for (AnimDef.Marker m : cur.marks) {
                int x = (int) Math.round(msToX(m.t * d));
                int c = markColor(m.kind);
                ctx.fill(x, markY + 1, x + 1, markY + 9, c);
                ctx.fill(x + 1, markY + 1, x + 6, markY + 5, c);
                if (m == selMark) Render2D.outline(ctx, x - 1, markY, 8, 10, 0xFFFFFFFF);
            }
            zone(cvX, markY, cvW, 10, (mx, my, b) -> {
                AnimDef.Marker hit = null;
                double best = 36;
                for (AnimDef.Marker m : cur.marks) {
                    double dx = msToX(m.t * dur()) + 2 - mx;
                    if (dx * dx < best) { best = dx * dx; hit = m; }
                }
                if (b == 0) {
                    if (hit != null) { selMark = hit; markDrag = true; inspTab = 0; }
                    else if (dbl(mx, my)) addMarker(snap(xToMs(mx)));
                    else selMark = null;
                } else if (b == 1) {
                    if (hit != null) { selMark = hit; openMarkMenu((int) mx, (int) my, hit); }
                    else { final double ms = snap(xToMs(mx)); Popup p = openPopup((int) mx, (int) my, 150, false); p.item("Добавить метку здесь", () -> addMarker(ms)); }
                }
            }).drag((mx, my, dx, dy) -> {
                if (markDrag && selMark != null) selMark.t = clamp(snap(xToMs(mx)) / dur(), 0, 1);
            }).rel(() -> { markDrag = false; if (cur != null) cur.marks.sort((a, b2) -> Double.compare(a.t, b2.t)); })
                    .tip("Метки: в этот момент запускают событие или другую анимацию. Двойной клик — добавить");
        }
        endClip(ctx);
    }

    private void addMarker(double ms) {
        AnimDef.Marker m = new AnimDef.Marker(clamp(ms / dur(), 0, 1), "fire", "");
        cur.marks.add(m);
        cur.marks.sort((a, b) -> Double.compare(a.t, b.t));
        selMark = m;
        inspTab = 0;
        showInsp = true;
    }

    private void openMarkMenu(int x, int y, AnimDef.Marker m) {
        Popup p = openPopup(x, y, 170, false);
        p.item("Вызвать событие", () -> m.kind = "fire");
        p.item("Запустить анимацию", () -> m.kind = "play");
        p.item("Остановить анимацию", () -> m.kind = "stop");
        p.item("Удалить метку", C_BAD, () -> { cur.marks.remove(m); if (selMark == m) selMark = null; });
    }

    private long lastClick;
    private double lastClickX, lastClickY;

    private boolean dbl(double mx, double my) {
        long now = System.currentTimeMillis();
        boolean r = now - lastClick < 380 && Math.abs(mx - lastClickX) < 6 && Math.abs(my - lastClickY) < 6;
        lastClick = r ? 0 : now;
        lastClickX = mx;
        lastClickY = my;
        return r;
    }

    // ------------------------------------------------------------------ холст: график и лист

    private int dragKind;                  // 0 нет, 1 сдвиг вида, 2 ключи, 3 ручка Безье, 4 рамка
    private double dragX0, dragY0, dragVx0, dragVyc, boxX2, boxY2;
    private boolean dragMoved, handleOut, handleFresh;
    private final Map<AnimDef.Key, double[]> dragStart = new IdentityHashMap<>();
    private AnimDef.Track handleTrack;
    private AnimDef.Key handleKey;

    private record Hit(AnimDef.Track track, AnimDef.Key key) {}

    private double[] keyPos(AnimDef.Track t, AnimDef.Key k, int row) {
        double x = msToX(keyMs(t, k.t));
        double y = mode == 0 ? valToY(dispV(t, k.v)) : cvY + row * ROW - rowScroll + ROW / 2.0;
        return new double[]{x, y};
    }

    private Hit findKey(double mx, double my) {
        if (cur == null) return null;
        Hit best = null;
        double bd = 64;
        for (int i = 0; i < cur.tracks.size(); i++) {
            AnimDef.Track t = cur.tracks.get(i);
            if (t.lock || (mode == 0 && isHidden(t))) continue;
            for (AnimDef.Key k : t.keys) {
                double[] p = keyPos(t, k, i);
                double d = (p[0] - mx) * (p[0] - mx) + (p[1] - my) * (p[1] - my);
                if (t == selTrack) d -= 6;
                if (selKeys.containsKey(k)) d -= 4;
                if (d < bd) { bd = d; best = new Hit(t, k); }
            }
        }
        return best;
    }

    /** Ручка Безье (выбранного ключа) под курсором; out — выходная. */
    private Hit findHandle(double mx, double my) {
        for (Map.Entry<AnimDef.Key, AnimDef.Track> e : selKeys.entrySet()) {
            AnimDef.Track t = e.getValue();
            AnimDef.Key k = e.getKey();
            int i = t.keys.indexOf(k);
            if (i < 0 || t.lock) continue;
            if (i < t.keys.size() - 1 && Easing.BEZIER.equals(k.ip)) {
                double[] h = handlePos(t, k, i, true);
                if ((h[0] - mx) * (h[0] - mx) + (h[1] - my) * (h[1] - my) < 36) { handleOut = true; return new Hit(t, k); }
            }
            if (i > 0 && Easing.BEZIER.equals(t.keys.get(i - 1).ip)) {
                double[] h = handlePos(t, k, i, false);
                if ((h[0] - mx) * (h[0] - mx) + (h[1] - my) * (h[1] - my) < 36) { handleOut = false; return new Hit(t, k); }
            }
        }
        return null;
    }

    private double[] handlePos(AnimDef.Track t, AnimDef.Key k, int i, boolean out) {
        double[] h = out ? t.outHandle(i) : t.inHandle(i);
        return new double[]{msToX(keyMs(t, k.t + h[0])), valToY(dispV(t, k.v + h[1]))};
    }

    private void canvasPress(double mx, double my, int btn) {
        dragX0 = mx; dragY0 = my; dragMoved = false; dragKind = 0;
        if (cur == null) return;
        if (btn == 2 || (btn == 0 && Compat.keyDown(GLFW.GLFW_KEY_LEFT_ALT))) { dragKind = 1; dragVx0 = vx0; dragVyc = vyc; return; }
        boolean shift = Compat.shiftDown();
        if (mode == 0 && btn == 0) {
            Hit h = findHandle(mx, my);
            if (h != null) { dragKind = 3; handleTrack = h.track(); handleKey = h.key(); handleFresh = true; return; }
        }
        Hit k = findKey(mx, my);
        if (btn == 1) {
            if (k != null) { if (!selKeys.containsKey(k.key())) selectKey(k.track(), k.key(), false); openKeyMenu((int) mx, (int) my); }
            else openCanvasMenu((int) mx, (int) my);
            return;
        }
        if (btn != 0) return;
        if (k != null) {
            if (shift) selectKey(k.track(), k.key(), true);
            else if (!selKeys.containsKey(k.key())) selectKey(k.track(), k.key(), false);
            else { primary = k.key(); selTrack = k.track(); }
            if (selKeys.containsKey(k.key())) startKeyDrag();
            return;
        }
        if (dbl(mx, my)) { addKeyAtMouse(mx, my); startKeyDrag(); return; }
        if (!shift) clearSel();
        if (mode == 1) { int r = (int) Math.floor((my - cvY + rowScroll) / ROW); if (r >= 0 && r < cur.tracks.size()) selTrack = cur.tracks.get(r); }
        dragKind = 4; boxX2 = mx; boxY2 = my;
    }

    private void startKeyDrag() {
        dragKind = 2;
        dragStart.clear();
        for (Map.Entry<AnimDef.Key, AnimDef.Track> e : selKeys.entrySet()) dragStart.put(e.getKey(), new double[]{e.getKey().t, e.getKey().v});
    }

    private void addKeyAtMouse(double mx, double my) {
        AnimDef.Track t;
        if (mode == 1) {
            int r = (int) Math.floor((my - cvY + rowScroll) / ROW);
            t = r >= 0 && r < cur.tracks.size() ? cur.tracks.get(r) : selTrack;
        } else {
            t = selTrack;
            double bd = 1e9;
            double ms = xToMs(mx);
            for (AnimDef.Track c : cur.tracks) {
                if (isHidden(c) || c.lock) continue;
                double d = Math.abs(valToY(c.at(clamp(ms / dur(), 0, 1), dur(), 1)) - my) - (c == selTrack ? 8 : 0);
                if (d < bd) { bd = d; t = c; }
            }
        }
        if (t == null || t.lock) return;
        double kt = msToKeyT(t, snap(xToMs(mx)));
        double v = mode == 0 ? rawV(t, yToVal(my)) : t.curve(clamp(kt, 0, 1));
        addKey(t, kt, v);
    }

    private void canvasDrag(double mx, double my, double dx, double dy) {
        if (Math.abs(mx - dragX0) + Math.abs(my - dragY0) > 2) dragMoved = true;
        if (!dragMoved && dragKind != 1) return;
        switch (dragKind) {
            case 1:
                vx0 = dragVx0 - (mx - dragX0) / vxs;
                if (mode == 0) vyc = dragVyc + (my - dragY0) / vys;
                break;
            case 2: moveKeys(mx, my); break;
            case 3: moveHandle(mx, my); break;
            case 4: boxX2 = mx; boxY2 = my; break;
            default: break;
        }
    }

    private void moveKeys(double mx, double my) {
        double dMs = (mx - dragX0) / vxs, dV = mode == 0 ? -(my - dragY0) / vys : 0;
        if (Compat.shiftDown() && mode == 0) { if (Math.abs(mx - dragX0) > Math.abs(my - dragY0)) dV = 0; else dMs = 0; }
        List<AnimDef.Track> owners = new ArrayList<>();
        for (Map.Entry<AnimDef.Key, double[]> e : dragStart.entrySet()) {
            AnimDef.Key k = e.getKey();
            AnimDef.Track t = selKeys.get(k);
            if (t == null) continue;
            if (!owners.contains(t)) owners.add(t);
            double[] s = e.getValue();
            double ms = snap(keyMs(t, s[0]) + dMs);
            k.t = clamp(msToKeyT(t, ms), 0, 1);
            if (mode == 0) {
                double v = s[1] + dV / (Math.abs(t.mul) < 1e-6 ? 1 : t.mul);
                AnimChannels.Ch ch = AnimChannels.get(t.ch);
                if (Compat.ctrlDown() && ch != null && ch.step() > 0) v = Math.rint(v / ch.step()) * ch.step();
                k.v = v;
            }
        }
        for (AnimDef.Track t : owners) t.sort();
    }

    private void moveHandle(double mx, double my) {
        AnimDef.Track t = handleTrack;
        AnimDef.Key k = handleKey;
        int i = t.keys.indexOf(k);
        if (i < 0) return;
        if (handleFresh) {
            double[] ih = t.inHandle(i), oh = t.outHandle(i);
            k.ix = ih[0]; k.iy = ih[1]; k.ox = oh[0]; k.oy = oh[1];
            k.auto = false;
            handleFresh = false;
        }
        double kt = msToKeyT(t, xToMs(mx));
        double val = rawV(t, yToVal(my));
        if (handleOut && i < t.keys.size() - 1) {
            double span = t.keys.get(i + 1).t - k.t;
            k.ox = clamp(kt - k.t, 0, span);
            k.oy = val - k.v;
        } else if (!handleOut && i > 0) {
            double span = k.t - t.keys.get(i - 1).t;
            k.ix = clamp(kt - k.t, -span, 0);
            k.iy = val - k.v;
        }
    }

    private void canvasRelease() {
        if (dragKind == 4 && dragMoved && cur != null) {
            double x1 = Math.min(dragX0, boxX2), x2 = Math.max(dragX0, boxX2), y1 = Math.min(dragY0, boxY2), y2 = Math.max(dragY0, boxY2);
            for (int i = 0; i < cur.tracks.size(); i++) {
                AnimDef.Track t = cur.tracks.get(i);
                if (t.lock || (mode == 0 && isHidden(t))) continue;
                for (AnimDef.Key k : t.keys) {
                    double[] p = keyPos(t, k, i);
                    if (p[0] >= x1 && p[0] <= x2 && p[1] >= y1 && p[1] <= y2) { selKeys.put(k, t); primary = k; selTrack = t; }
                }
            }
        }
        dragKind = 0;
        dragStart.clear();
    }

    private void setIp(String ip) { for (AnimDef.Key k : selKeys.keySet()) k.ip = ip; }

    private void openKeyMenu(int x, int y) {
        Popup p = openPopup(x, y, 190, false);
        p.head("— Ключей выбрано: " + selKeys.size());
        p.item("Переход: как у дорожки", () -> setIp(""));
        p.item("Переход: ступенька", () -> setIp(Easing.HOLD));
        p.item("Переход: кривая Безье", () -> setIp(Easing.BEZIER));
        p.item("Переход: плавность…", () -> openEasePopup(x, y, false, this::setIp));
        p.item("Вернуть авто-ручки Безье", () -> { for (AnimDef.Key k : selKeys.keySet()) k.auto = true; });
        p.item("Копировать (Ctrl+C)", this::copyKeys);
        p.item("Удалить (Del)", C_BAD, this::deleteSelectedKeys);
    }

    private void openCanvasMenu(int x, int y) {
        Popup p = openPopup(x, y, 180, false);
        p.item("Добавить ключ здесь", () -> addKeyAtMouse(x, y));
        p.item("Вставить ключи (Ctrl+V)", this::pasteKeys);
        p.item("Выделить все ключи дорожки (Ctrl+A)", this::selectAllKeys);
        p.item("Вписать в окно (F)", this::fitView);
    }

    private void selectAllKeys() {
        if (selTrack == null) return;
        clearSel();
        for (AnimDef.Key k : selTrack.keys) { selKeys.put(k, selTrack); primary = k; }
    }

    private void canvasZone() {
        zone(cvX, cvY, cvW, cvH, this::canvasPress).drag(this::canvasDrag).rel(this::canvasRelease);
    }

    private void drawBox(DrawContext ctx) {
        if (dragKind != 4 || !dragMoved) return;
        int x1 = (int) Math.min(dragX0, boxX2), x2 = (int) Math.max(dragX0, boxX2), y1 = (int) Math.min(dragY0, boxY2), y2 = (int) Math.max(dragY0, boxY2);
        ctx.fill(x1, y1, x2, y2, 0x224C8DFF);
        Render2D.outline(ctx, x1, y1, x2 - x1, y2 - y1, C_ACC);
    }

    private void drawKeySquare(DrawContext ctx, double x, double y, int color, boolean sel, boolean big) {
        int r = big ? 3 : 2;
        int cx = (int) Math.round(x), cy = (int) Math.round(y);
        ctx.fill(cx - r - 1, cy - r - 1, cx + r + 2, cy + r + 2, sel ? 0xFFFFFFFF : 0xFF000000);
        ctx.fill(cx - r, cy - r, cx + r + 1, cy + r + 1, sel ? 0xFFFFD060 : color);
    }

    private void drawPlayheadLine(DrawContext ctx) {
        int px = (int) Math.round(msToX(playhead * dur()));
        if (px >= cvX && px < cvX + cvW) ctx.fill(px, cvY, px + 1, cvY + cvH, alpha(C_PLAY, 0xAA));
    }

    private void drawGridTime(DrawContext ctx) {
        double d = dur();
        double step = Math.max(1, niceStep(64 / vxs));
        double first = Math.floor(vx0 / step) * step;
        for (double ms = first; msToX(ms) < cvX + cvW; ms += step) {
            int x = (int) Math.round(msToX(ms));
            if (x >= cvX) ctx.fill(x, cvY, x + 1, cvY + cvH, 0x16FFFFFF);
        }
        int x0 = (int) Math.round(msToX(0)), x1 = (int) Math.round(msToX(d));
        if (x0 > cvX) ctx.fill(cvX, cvY, Math.min(x0, cvX + cvW), cvY + cvH, 0x55000000);
        if (x1 < cvX + cvW) ctx.fill(Math.max(x1, cvX), cvY, cvX + cvW, cvY + cvH, 0x55000000);
        ctx.fill(x0, cvY, x0 + 1, cvY + cvH, 0x66FFFFFF);
        ctx.fill(x1, cvY, x1 + 1, cvY + cvH, 0x66FFFFFF);
    }

    private void drawCurve(DrawContext ctx, AnimDef.Track t, int color, boolean thick) {
        double d = dur();
        int x0 = (int) Math.max(cvX, Math.ceil(msToX(0))), x1 = (int) Math.min(cvX + cvW, Math.floor(msToX(d)) + 1);
        int prev = Integer.MIN_VALUE;
        for (int x = x0; x < x1; x++) {
            double ph = clamp(xToMs(x + 0.5) / d, 0, 1);
            int y = (int) clamp(Math.round(valToY(t.at(ph, d, 1))), cvY - 60, cvY + cvH + 60);
            int a = prev == Integer.MIN_VALUE ? y : Math.min(prev, y), b = prev == Integer.MIN_VALUE ? y : Math.max(prev, y);
            ctx.fill(x, a, x + 1, b + (thick ? 2 : 1), color);
            prev = y;
        }
    }

    private void drawGraph(DrawContext ctx) {
        ctx.fill(cvX, cvY, cvX + cvW, cvY + cvH, C_CANVAS);
        canvasZone();
        setClip(ctx, cvX, cvY, cvW, cvH);
        drawGridTime(ctx);
        double vstep = niceStep(38 / vys);
        double vfirst = Math.floor(yToVal(cvY + cvH) / vstep) * vstep;
        for (double v = vfirst; valToY(v) > cvY - 2; v += vstep) {
            int y = (int) Math.round(valToY(v));
            ctx.fill(cvX, y, cvX + cvW, y + 1, Math.abs(v) < vstep * 1e-6 ? 0x55FFFFFF : 0x14FFFFFF);
            text(ctx, fmt(v, vstep < 1 ? 2 : 0), cvX + 3, y - 9, 0xFF6E6E78);
        }
        AnimDef.Track soloOnly = soloTrack;
        for (AnimDef.Track t : cur.tracks) {
            if (t == selTrack || isHidden(t)) continue;
            int c = chColor(t.ch);
            drawCurve(ctx, t, alpha(c, t.mute || (soloOnly != null && soloOnly != t) ? 0x40 : 0xA0), false);
        }
        if (selTrack != null && !isHidden(selTrack)) drawCurve(ctx, selTrack, alpha(chColor(selTrack.ch), selTrack.mute ? 0x70 : 0xFF), true);
        drawPlayheadLine(ctx);
        // ключи
        for (int i = 0; i < cur.tracks.size(); i++) {
            AnimDef.Track t = cur.tracks.get(i);
            if (isHidden(t)) continue;
            boolean big = t == selTrack;
            for (AnimDef.Key k : t.keys) {
                double[] p = keyPos(t, k, i);
                if (p[0] < cvX - 8 || p[0] > cvX + cvW + 8) continue;
                drawKeySquare(ctx, p[0], p[1], big ? chColor(t.ch) : alpha(chColor(t.ch), 0xB0), selKeys.containsKey(k), big);
                if (big && Easing.HOLD.equals(k.ip)) ctx.fill((int) p[0] + 4, (int) p[1] - 1, (int) p[0] + 9, (int) p[1] + 1, 0xFFFFD060);
            }
        }
        // ручки Безье выбранных ключей
        for (Map.Entry<AnimDef.Key, AnimDef.Track> e : selKeys.entrySet()) {
            AnimDef.Track t = e.getValue();
            AnimDef.Key k = e.getKey();
            int i = t.keys.indexOf(k);
            if (i < 0) continue;
            double[] kp = keyPos(t, k, 0);
            if (i < t.keys.size() - 1 && Easing.BEZIER.equals(k.ip)) {
                double[] h = handlePos(t, k, i, true);
                line(ctx, kp[0], kp[1], h[0], h[1], 0xAAFFD060);
                ctx.fill((int) h[0] - 2, (int) h[1] - 2, (int) h[0] + 3, (int) h[1] + 3, 0xFFFFD060);
            }
            if (i > 0 && Easing.BEZIER.equals(t.keys.get(i - 1).ip)) {
                double[] h = handlePos(t, k, i, false);
                line(ctx, kp[0], kp[1], h[0], h[1], 0xAAFFD060);
                ctx.fill((int) h[0] - 2, (int) h[1] - 2, (int) h[0] + 3, (int) h[1] + 3, 0xFFFFD060);
            }
        }
        drawBox(ctx);
        if (popup == null && dragKind == 0 && curMx >= cvX && curMx < cvX + cvW && curMy >= cvY && curMy < cvY + cvH) {
            Hit h = findKey(curMx, curMy);
            if (h != null) hoverInfo = trackName(h.track()) + " · " + fmt(keyMs(h.track(), h.key().t), 0) + " мс · " + fmt(h.key().v, 2) + " " + AnimChannels.unit(h.track().ch)
                    + (h.key().ip.isEmpty() ? "" : " · " + Easing.title(h.key().ip));
            else hoverInfo = fmt(clamp(xToMs(curMx), 0, dur()), 0) + " мс · " + fmt(yToVal(curMy), 2) + (selTrack == null ? "" : " " + AnimChannels.unit(selTrack.ch)) + "   (двойной клик — новый ключ)";
        }
        endClip(ctx);
    }

    private void drawSheet(DrawContext ctx) {
        ctx.fill(cvX, cvY, cvX + cvW, cvY + cvH, C_CANVAS);
        canvasZone();
        setClip(ctx, cvX, cvY, cvW, cvH);
        for (int i = 0; i < cur.tracks.size(); i++) {
            int ry = cvY + i * ROW - (int) rowScroll;
            if (ry + ROW < cvY || ry > cvY + cvH) continue;
            AnimDef.Track t = cur.tracks.get(i);
            ctx.fill(cvX, ry, cvX + cvW, ry + ROW - 1, t == selTrack ? 0x224C8DFF : (i % 2 == 0 ? 0x0EFFFFFF : 0));
        }
        drawGridTime(ctx);
        for (int i = 0; i < cur.tracks.size(); i++) {
            AnimDef.Track t = cur.tracks.get(i);
            int ry = cvY + i * ROW - (int) rowScroll;
            if (ry + ROW < cvY || ry > cvY + cvH) continue;
            int c = chColor(t.ch), cy = ry + ROW / 2;
            for (int j = 0; j + 1 < t.keys.size(); j++) {
                AnimDef.Key a = t.keys.get(j), b = t.keys.get(j + 1);
                int xa = (int) Math.round(msToX(keyMs(t, a.t))), xb = (int) Math.round(msToX(keyMs(t, b.t)));
                boolean same = Math.abs(a.v - b.v) < 1e-9;
                boolean hold = Easing.HOLD.equals(a.ip);
                ctx.fill(xa, cy - (same || hold ? 1 : 0), xb, cy + (same || hold ? 2 : 1), alpha(c, t.mute ? 0x30 : same || hold ? 0x90 : 0x50));
            }
            for (AnimDef.Key k : t.keys) {
                double[] p = keyPos(t, k, i);
                if (p[0] < cvX - 8 || p[0] > cvX + cvW + 8) continue;
                drawKeySquare(ctx, p[0], p[1], t.lock ? 0xFF666670 : c, selKeys.containsKey(k), true);
            }
        }
        drawPlayheadLine(ctx);
        drawBox(ctx);
        if (popup == null && dragKind == 0 && curMx >= cvX && curMx < cvX + cvW && curMy >= cvY && curMy < cvY + cvH) {
            Hit h = findKey(curMx, curMy);
            hoverInfo = h != null ? trackName(h.track()) + " · " + fmt(keyMs(h.track(), h.key().t), 0) + " мс · " + fmt(h.key().v, 2) + " " + AnimChannels.unit(h.track().ch)
                    : fmt(clamp(xToMs(curMx), 0, dur()), 0) + " мс   (двойной клик — новый ключ в дорожке)";
        }
        endClip(ctx);
    }

    // ------------------------------------------------------------------ инспектор

    private int fy, fx, fw, labW;
    private double inspMax;
    private static final int[] SWATCH = {0xFFFFFF, 0xFF2020, 0xFF8A00, 0xFFE030, 0x40E060, 0x30D0FF, 0x4C6DFF, 0xB050FF};

    private int ctlX() { return fx + labW; }
    private int ctlW() { return fw - labW; }

    private void sec(DrawContext ctx, String title) {
        fy += 4;
        ctx.fill(fx, fy + 4, fx + fw, fy + 5, C_LINE);
        int w = tr.getWidth(title) + 8;
        ctx.fill(fx, fy, fx + w, fy + 9, C_PANEL);
        text(ctx, title, fx + 1, fy, 0xFF6FA8FF);
        fy += 13;
    }

    private void label(DrawContext ctx, String s) { textTrim(ctx, s, fx, fy + 3, labW - 3, C_DIM); }

    private void fNum(DrawContext ctx, String label, String key, double v, double min, double max, double perPx, int dec, String suffix, DoubleConsumer set) {
        label(ctx, label);
        numBox(ctx, ctlX(), fy, ctlW(), 13, key, v, min, max, perPx, dec, suffix, set);
        fy += 16;
    }

    private void fText(DrawContext ctx, String label, String key, String value, String hint, int max, Consumer<String> apply) {
        label(ctx, label);
        textField(ctx, ctlX(), fy, ctlW(), 13, key, value, hint, max, apply);
        fy += 16;
    }

    private void fBtn(DrawContext ctx, String label, String shown, String tip, java.util.function.BiConsumer<Integer, Integer> act) {
        label(ctx, label);
        final int ax = ctlX(), ay = fy + 14;
        btn(ctx, ctlX(), fy, ctlW(), 13, shown + " ▾", false, tip, () -> act.accept(ax, ay));
        fy += 16;
    }

    private void fToggle(DrawContext ctx, String label, boolean on, Consumer<Boolean> set) {
        label(ctx, label);
        btn(ctx, ctlX(), fy, ctlW(), 13, on ? "Да" : "Нет", on, null, () -> set.accept(!on));
        fy += 16;
    }

    private void fWide(DrawContext ctx, String text, String tip, Runnable act) {
        btn(ctx, fx, fy, fw, 13, text, false, tip, act);
        fy += 16;
    }

    private void fPair(DrawContext ctx, String t1, Runnable a1, String t2, Runnable a2, String tip1, String tip2) {
        int w = (fw - 4) / 2;
        btn(ctx, fx, fy, w, 13, t1, false, tip1, a1);
        btn(ctx, fx + w + 4, fy, fw - w - 4, 13, t2, false, tip2, a2);
        fy += 16;
    }

    private void drawInspector(DrawContext ctx) {
        inspX = width - inspW;
        int y0 = topH + 1, h = height - topH - botH - 2;
        ctx.fill(inspX, y0, width, y0 + h, C_PANEL);
        ctx.fill(inspX, y0, inspX + 1, y0 + h, C_LINE);
        int tw = (inspW - 10) / 2;
        btn(ctx, inspX + 3, y0 + 3, tw, 14, "Анимация", inspTab == 0, null, () -> { inspTab = 0; inspScroll = 0; });
        btn(ctx, inspX + 7 + tw, y0 + 3, inspW - 10 - tw, 14, "Дорожка · ключ", inspTab == 1, null, () -> { inspTab = 1; inspScroll = 0; });
        if (cur == null) return;
        int cy0 = y0 + 20, chh = h - 20;
        inspScroll = clamp(inspScroll, 0, inspMax);
        setClip(ctx, inspX + 1, cy0, inspW - 1, chh);
        fx = inspX + 5;
        fw = inspW - 12;
        labW = Math.min(70, fw * 2 / 5);
        fy = cy0 - (int) inspScroll + 2;
        int start = fy;
        if (inspTab == 0) animForm(ctx); else trackForm(ctx);
        inspMax = Math.max(0, fy - start + 6 - chh);
        endClip(ctx);
        if (inspMax > 0) {
            int bh = Math.max(14, (int) (chh * (double) chh / (chh + inspMax)));
            int by = cy0 + (int) ((chh - bh) * (inspScroll / inspMax));
            ctx.fill(width - 3, by, width - 1, by + bh, 0x66FFFFFF);
        }
    }

    private void animForm(DrawContext ctx) {
        AnimDef.Anim a = cur;
        sec(ctx, "Основное");
        fText(ctx, "Название", "a.name", a.name, "название", 40, s -> { if (!s.isBlank()) a.name = s.strip(); });
        fText(ctx, "Папка", "a.folder", a.folder, "без папки", 24, s -> a.folder = s.strip());
        fToggle(ctx, "Включена", a.on, v -> a.on = v);

        sec(ctx, "Запуск");
        fBtn(ctx, "Событие", AnimEvents.title(a.trigger), "Что запускает анимацию", (x, y) -> openTriggerPopup(x, y, false, id -> { a.trigger = id; a.more.remove(id); }));
        for (String ev : new ArrayList<>(a.more)) {
            label(ctx, "или");
            textTrim(ctx, AnimEvents.title(ev), ctlX() + 2, fy + 3, ctlW() - 16, C_TEXT);
            btn(ctx, ctlX() + ctlW() - 13, fy, 13, 13, "×", false, "Убрать запуск", () -> a.more.remove(ev));
            fy += 16;
        }
        fBtn(ctx, "+ ещё запуск", "добавить", "Анимация будет стартовать и по другим событиям", (x, y) -> openTriggerPopup(x, y, false, id -> { if (!id.equals(a.trigger) && !a.more.contains(id)) a.more.add(id); }));
        String hint = AnimEvents.hint(a.trigger);
        fText(ctx, "Условие", "a.filter", a.filter, hint.isEmpty() ? "без условия" : hint, 60, s -> a.filter = s.strip());
        fText(ctx, "Когда", "a.when", a.when, "sprint,!water", 60, s -> a.when = s.strip());
        fBtn(ctx, "Состояния", "выбрать", "Условие по состоянию игрока: все отмеченные должны выполняться, «!» — наоборот", (x, y) -> {
            Popup p = openPopup(x, y, 190, false);
            for (AnimEvents.State s : AnimEvents.STATES) {
                p.item(s.title() + "  (" + s.id() + ")", () -> a.when = toggleToken(a.when, s.id()));
                p.item("   не " + s.title().toLowerCase(Locale.ROOT), () -> a.when = toggleToken(a.when, "!" + s.id()));
            }
            p.item("Очистить условие", C_BAD, () -> a.when = "");
        });
        fBtn(ctx, "Остановить по", AnimEvents.title(a.stopOn), "Это событие плавно останавливает бесконечную анимацию", (x, y) -> openTriggerPopup(x, y, true, id -> a.stopOn = id));
        fBtn(ctx, "Затем играть", a.next.isEmpty() ? "— нет —" : a.next, "После конца запустить другую анимацию", (x, y) -> {
            Popup p = openPopup(x, y, 190, true);
            p.item("— нет —", () -> a.next = "");
            for (AnimDef.Anim o : AnimEngine.store().anims) if (o != a) p.item(o.name, () -> a.next = o.name);
        });

        sec(ctx, "Время");
        fNum(ctx, "Длительность", "a.dur", a.duration, 20, 20000, 4, 0, "мс", v -> { a.duration = (int) v; viewInit = false; });
        fNum(ctx, "Задержка", "a.delay", a.delay, 0, 20000, 4, 0, "мс", v -> a.delay = (int) v);
        fNum(ctx, "Скорость", "a.speed", a.speed, 10, 1000, 2, 0, "%", v -> a.speed = (int) v);
        fNum(ctx, "Вход", "a.fin", a.fadeIn, 0, 20000, 3, 0, "мс", v -> a.fadeIn = (int) v);
        fNum(ctx, "Выход", "a.fout", a.fadeOut, 0, 20000, 3, 0, "мс", v -> a.fadeOut = (int) v);
        fNum(ctx, "Пауза", "a.cd", a.cooldown, 0, 60000, 8, 0, "мс", v -> a.cooldown = (int) v);
        fNum(ctx, "Сила", "a.pow", a.power, 0, 500, 1, 0, "%", v -> a.power = (int) v);
        fNum(ctx, "Повторы (0=∞)", "a.loops", a.loops, 0, 100, 0.15, 0, "×", v -> a.loops = (int) v);
        fToggle(ctx, "Туда-обратно", a.ping, v -> a.ping = v);
        String rep = "restart".equals(a.repeat) ? "заново" : "ignore".equals(a.repeat) ? "игнорировать" : "стопкой";
        fBtn(ctx, "Повторный запуск", rep, "Что делать, если анимация запущена, а её запускают снова", (x, y) -> {
            Popup p = openPopup(x, y, 150, false);
            p.item("Заново", () -> a.repeat = "restart");
            p.item("Игнорировать", () -> a.repeat = "ignore");
            p.item("Стопкой (до 4)", () -> a.repeat = "stack");
        });

        sec(ctx, "Вспышка");
        int sx = fx;
        for (int col : SWATCH) {
            ctx.fill(sx, fy, sx + 12, fy + 12, 0xFF000000 | col);
            if ((a.color & 0xFFFFFF) == col) Render2D.outline(ctx, sx - 1, fy - 1, 14, 14, 0xFFFFFFFF);
            zone(sx, fy, 12, 12, (mx, my, b) -> { if (b == 0) a.color = col; });
            sx += 15;
        }
        fy += 16;
        fText(ctx, "Цвет #", "a.color", String.format("%06X", a.color & 0xFFFFFF), "RRGGBB", 6, s -> {
            try { a.color = Integer.parseInt(s.strip().replace("#", ""), 16) & 0xFFFFFF; } catch (NumberFormatException ignored) {}
        });

        sec(ctx, "Метки (" + a.marks.size() + ")");
        fWide(ctx, "+ Метка на бегунке", "Запустить событие или другую анимацию в этот момент", () -> addMarker(playhead * dur()));
        for (AnimDef.Marker m : new ArrayList<>(a.marks)) {
            boolean sel = m == selMark;
            if (sel) ctx.fill(fx - 2, fy - 1, fx + fw + 2, fy + 31, 0x224C8DFF);
            int c = markColor(m.kind);
            ctx.fill(fx, fy + 2, fx + 3, fy + 11, c);
            String kt = "play".equals(m.kind) ? "Запустить" : "stop".equals(m.kind) ? "Остановить" : "Событие";
            btn(ctx, fx + 6, fy, 58, 13, kt, false, "Что делает метка", () -> m.kind = "fire".equals(m.kind) ? "play" : "play".equals(m.kind) ? "stop" : "fire");
            numBox(ctx, fx + 68, fy, fw - 68 - 15, 13, "m.t" + System.identityHashCode(m), m.t * a.duration, 0, a.duration, a.duration / 250.0, 0, "мс", v -> { m.t = clamp(v / a.duration, 0, 1); });
            btn(ctx, fx + fw - 13, fy, 13, 13, "×", false, "Удалить метку", () -> { a.marks.remove(m); if (selMark == m) selMark = null; });
            fy += 15;
            final int ax = fx + fw - 28, ay = fy + 14;
            textField(ctx, fx + 6, fy, fw - 6 - 15, 13, "m.a" + System.identityHashCode(m), m.arg, "fire".equals(m.kind) ? "имя события" : "название анимации", 32, s -> m.arg = s.strip());
            btn(ctx, fx + fw - 13, fy, 13, 13, "▾", false, "Выбрать из списка", () -> {
                if ("fire".equals(m.kind)) openTriggerPopup(ax - 160, ay, false, id -> m.arg = id);
                else {
                    Popup p = openPopup(ax - 160, ay, 190, true);
                    for (AnimDef.Anim o : AnimEngine.store().anims) if (o != a) p.item(o.name, () -> m.arg = o.name);
                }
            });
            fy += 18;
        }
    }

    private static String toggleToken(String list, String tok) {
        List<String> r = new ArrayList<>();
        boolean had = false;
        for (String s : list.split(",")) {
            s = s.strip();
            if (s.isEmpty()) continue;
            if (s.equals(tok)) { had = true; continue; }
            String opposite = tok.startsWith("!") ? tok.substring(1) : "!" + tok;
            if (s.equals(opposite)) continue;
            r.add(s);
        }
        if (!had) r.add(tok);
        return String.join(",", r);
    }

    private void materialize(AnimDef.Track t, AnimDef.Key k) {
        int i = t.keys.indexOf(k);
        if (i < 0) return;
        double[] ih = t.inHandle(i), oh = t.outHandle(i);
        k.ix = ih[0]; k.iy = ih[1]; k.ox = oh[0]; k.oy = oh[1];
        k.auto = false;
    }

    private void trackForm(DrawContext ctx) {
        AnimDef.Track t = selTrack;
        if (t == null) {
            text(ctx, "Нет выбранной дорожки.", fx, fy + 4, C_DIM);
            text(ctx, "Добавь её кнопкой «+»", fx, fy + 15, C_DIM);
            text(ctx, "в списке дорожек.", fx, fy + 26, C_DIM);
            return;
        }
        String unit = AnimChannels.unit(t.ch);
        double amp = Math.max(1, Math.abs(AnimChannels.sample(t.ch)));
        double perAmp = Math.max(0.02, amp / 40);
        sec(ctx, "Дорожка");
        fBtn(ctx, "Канал", AnimChannels.shortTitle(t.ch), "Что двигает эта дорожка", (x, y) -> openChannelPopup(x - 100, y, id -> t.ch = id));
        fText(ctx, "Название", "t.name", t.name, "по каналу", 24, s -> t.name = s.strip());
        fBtn(ctx, "Плавность", Easing.title(t.ease), "Как значение идёт между ключами, если у ключа не задано своё", (x, y) -> openEasePopup(x - 100, y, false, id -> { if (!id.isEmpty()) t.ease = id; }));
        fNum(ctx, "Множитель", "t.mul", t.mul, -20, 20, 0.02, 2, "×", v -> t.mul = v);
        fNum(ctx, "Смещение", "t.off", t.off, -2000, 2000, perAmp, 2, unit, v -> t.off = v);
        fToggle(ctx, "Заблокирована", t.lock, v -> t.lock = v);

        sec(ctx, "Повтор кривой");
        fNum(ctx, "Раз за анимацию", "t.cyc", t.cycles, 1, 64, 0.1, 0, "×", v -> t.cycles = (int) v);
        fToggle(ctx, "Туда-обратно", t.pingCycles, v -> t.pingCycles = v);
        fNum(ctx, "Старт позже", "t.shift", t.shift * 100, -100, 100, 0.5, 0, "%", v -> t.shift = v / 100);

        sec(ctx, "Волна");
        fNum(ctx, "Размах", "t.wa", t.waveAmp, -1000, 1000, perAmp, 2, unit, v -> t.waveAmp = v);
        fNum(ctx, "Частота", "t.wf", t.waveFreq, 0, 100, 0.05, 2, "Гц", v -> t.waveFreq = v);
        fNum(ctx, "Фаза", "t.wp", t.wavePhase, 0, 1, 0.005, 2, "", v -> t.wavePhase = v);

        sec(ctx, "Шум (дрожь)");
        fNum(ctx, "Размах", "t.na", t.noiseAmp, -1000, 1000, perAmp, 2, unit, v -> t.noiseAmp = v);
        fNum(ctx, "Частота", "t.nf", t.noiseFreq, 0, 100, 0.05, 2, "Гц", v -> t.noiseFreq = v);
        fNum(ctx, "Зерно", "t.ns", t.noiseSeed, 0, 999, 0.4, 0, "", v -> t.noiseSeed = (int) v);
        int ei = java.util.Arrays.asList(AnimDef.ENVS).indexOf(t.env);
        fBtn(ctx, "Волна и шум", AnimDef.ENV_TITLES[Math.max(0, ei)], "Как размах меняется за время анимации", (x, y) -> {
            Popup p = openPopup(x - 40, y, 140, false);
            for (int i = 0; i < AnimDef.ENVS.length; i++) { final String id = AnimDef.ENVS[i]; p.item(AnimDef.ENV_TITLES[i], () -> t.env = id); }
        });

        sec(ctx, "Формула");
        textField(ctx, fx, fy, fw, 13, "t.expr", t.expr, "например: v + sin(t*40)*3*(1-t)", 120, s -> t.expr = s.strip());
        fy += 16;
        String err = AnimExpr.error(t.expr);
        if (!err.isEmpty()) { textTrim(ctx, "Ошибка: " + err, fx, fy, fw, C_BAD); fy += 11; }
        else if (!t.expr.isEmpty()) { text(ctx, "Формула работает вместо кривой", fx, fy, 0xFF6FF0A8); fy += 11; }
        fBtn(ctx, "Примеры", "выбрать", "t — время 0..1, s — секунды, v — кривая, d — длительность, p — сила", (x, y) -> {
            Popup p = openPopup(x - 130, y, 230, false);
            p.item("Дрожь с затуханием", () -> t.expr = "sin(t*60)*6*(1-t)");
            p.item("Пружина", () -> t.expr = "(1-t)*cos(t*30)*10*exp(-t*3)");
            p.item("Пульс поверх кривой", () -> t.expr = "v*(1+sin(t*pi*4)*0.3)");
            p.item("Шум поверх кривой", () -> t.expr = "v+noise(s*12)*3");
            p.item("Ступеньки", () -> t.expr = "floor(v/5)*5");
            p.item("Случайные рывки", () -> t.expr = "rand(floor(s*20))*4*(1-t)");
            p.item("Зависит от силы удара (p)", () -> t.expr = "v*p");
            p.item("Убрать формулу", C_BAD, () -> t.expr = "");
        });
        text(ctx, "t s v d p k · sin cos noise rand if…", fx, fy, 0xFF5E5E68);
        fy += 12;

        sec(ctx, "Инструменты");
        fPair(ctx, "Отразить время", () -> {
            for (AnimDef.Key k : t.keys) { k.t = 1 - k.t; k.auto = true; }
            t.sort();
        }, "Минус значения", () -> { for (AnimDef.Key k : t.keys) { k.v = -k.v; k.iy = -k.iy; k.oy = -k.oy; } },
                "Развернуть дорожку назад по времени", "Перевернуть все значения знаком");
        fPair(ctx, "Сгладить", () -> { for (AnimDef.Key k : t.keys) { k.ip = Easing.BEZIER; k.auto = true; } },
                "Сбросить", () -> {
                    t.keys.clear();
                    t.keys.add(new AnimDef.Key(0, 0));
                    t.keys.add(new AnimDef.Key(0.3, AnimChannels.sample(t.ch)));
                    t.keys.add(new AnimDef.Key(1, 0));
                    t.mul = 1; t.off = 0; t.cycles = 1; t.pingCycles = false; t.shift = 0;
                    t.waveAmp = 0; t.noiseAmp = 0; t.expr = "";
                    clearSel();
                }, "Все переходы — плавная кривая Безье с авто-ручками", "Вернуть дорожке заготовку и убрать волну, шум и формулу");

        AnimDef.Track owner = primary == null ? null : selKeys.get(primary);
        if (primary != null && owner == t) {
            AnimDef.Key k = primary;
            AnimChannels.Ch ch = AnimChannels.get(t.ch);
            double lo = ch == null ? -100 : ch.min(), hi = ch == null ? 100 : ch.max();
            sec(ctx, "Ключ" + (selKeys.size() > 1 ? " (выбрано " + selKeys.size() + ")" : ""));
            fNum(ctx, "Время", "k.t", keyMs(t, k.t), 0, cur.duration, Math.max(0.2, cur.duration / 300.0), 0, "мс", v -> { k.t = clamp(msToKeyT(t, v), 0, 1); t.sort(); });
            fNum(ctx, "Значение", "k.v", k.v, lo * 2, hi * 2, Math.max(0.01, (hi - lo) / 300), 2, unit, v -> k.v = v);
            fBtn(ctx, "Переход дальше", k.ip.isEmpty() ? "как у дорожки" : Easing.title(k.ip), "Как идти от этого ключа к следующему", (x, y) -> openEasePopup(x - 100, y, true, this::setIp));
            int i = t.keys.indexOf(k);
            boolean bez = Easing.BEZIER.equals(k.ip) || (i > 0 && Easing.BEZIER.equals(t.keys.get(i - 1).ip));
            if (bez) {
                fToggle(ctx, "Авто-ручки", k.auto, v -> { if (v) k.auto = true; else materialize(t, k); });
                if (!k.auto) {
                    double d = cur.duration;
                    if (i > 0) {
                        fNum(ctx, "Вход: время", "k.ix", k.ix * d, -d, 0, Math.max(0.2, d / 400), 0, "мс", v -> k.ix = v / d);
                        fNum(ctx, "Вход: знач.", "k.iy", k.iy, -(hi - lo), hi - lo, Math.max(0.01, (hi - lo) / 300), 2, unit, v -> k.iy = v);
                    }
                    if (i < t.keys.size() - 1) {
                        fNum(ctx, "Выход: время", "k.ox", k.ox * d, 0, d, Math.max(0.2, d / 400), 0, "мс", v -> k.ox = v / d);
                        fNum(ctx, "Выход: знач.", "k.oy", k.oy, -(hi - lo), hi - lo, Math.max(0.01, (hi - lo) / 300), 2, unit, v -> k.oy = v);
                    }
                }
            }
            fWide(ctx, "Удалить ключ", "Del", this::deleteSelectedKeys);
        } else {
            sec(ctx, "Ключ");
            text(ctx, "Выбери ключ на графике.", fx, fy, C_DIM);
            fy += 12;
            text(ctx, "Двойной клик — новый ключ.", fx, fy, C_DIM);
            fy += 12;
        }
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (popup != null) return popupClick(mx, my);
        if (editKey != null) commitEdit();
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (z.press != null && z.in(mx, my)) {
                cap = z;
                z.press.on(mx, my, button);
                checkpoint();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (cap != null && cap.drag != null) { cap.drag.on(mx, my, dx, dy); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        Zone z = cap;
        cap = null;
        if (z != null && z.rel != null) z.rel.run();
        if (z != null) { checkpoint(); AnimEngine.flush(true); return true; }
        return super.mouseReleased(mx, my, button);
    }

    private boolean over(double mx, double my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (popup != null) { popup.scroll -= vertical * 2; return true; }
        if (preview) return true;
        if (over(mx, my, cvX, cvY, cvW, cvH)) {
            if (Compat.shiftDown()) vx0 -= vertical * 48 / vxs;
            else if (Compat.ctrlDown()) {
                if (mode == 0) {
                    double f = Math.pow(1.18, vertical), val = yToVal(my);
                    vys = clamp(vys * f, 0.0005, 5000);
                    vyc = val - (cvY + cvH / 2.0 - my) / vys;
                } else rowScroll -= vertical * 20;
            } else {
                double f = Math.pow(1.18, vertical), ms = xToMs(mx);
                vxs = clamp(vxs * f, 0.02, 60);
                vx0 = ms - (mx - cvX) / vxs;
            }
            return true;
        }
        if (over(mx, my, cvX, rulerY, cvW, cvY - rulerY)) {
            double f = Math.pow(1.18, vertical), ms = xToMs(mx);
            vxs = clamp(vxs * f, 0.02, 60);
            vx0 = ms - (mx - cvX) / vxs;
            return true;
        }
        if (over(mx, my, gutX, cvY, gutW, cvH)) { rowScroll -= vertical * 20; return true; }
        if (showLib && mx < libW) { libScroll -= vertical * 24; return true; }
        if (showInsp && mx >= inspX) { inspScroll -= vertical * 24; return true; }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0, shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (popup != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { popup = null; return true; }
            if (popup.search) {
                if (key == GLFW.GLFW_KEY_BACKSPACE && !popup.q.isEmpty()) { popup.q = popup.q.substring(0, popup.q.length() - 1); popup.scroll = 0; }
                else if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && !popup.shown.isEmpty()) {
                    Runnable r = popup.acts.get(popup.shown.get(0));
                    if (r != null) { popup = null; r.run(); checkpoint(); }
                }
            }
            return true;
        }
        if (editKey != null) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_TAB) commitEdit();
            else if (key == GLFW.GLFW_KEY_ESCAPE) cancelEdit();
            else if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (editFresh) { editBuf.setLength(0); editFresh = false; }
                else if (editBuf.length() > 0) editBuf.setLength(editBuf.length() - 1);
            } else if (ctrl && key == GLFW.GLFW_KEY_V) {
                try {
                    String cb = MinecraftClient.getInstance().keyboard.getClipboard();
                    if (cb != null) for (char c : cb.toCharArray()) typeChar(c);
                } catch (Throwable ignored) {}
            }
            return true;
        }
        if (ctrl) {
            switch (key) {
                case GLFW.GLFW_KEY_Z: if (shift) doRedo(); else doUndo(); return true;
                case GLFW.GLFW_KEY_Y: doRedo(); return true;
                case GLFW.GLFW_KEY_C: copyKeys(); return true;
                case GLFW.GLFW_KEY_V: pasteKeys(); checkpoint(); return true;
                case GLFW.GLFW_KEY_A: selectAllKeys(); return true;
                case GLFW.GLFW_KEY_D: if (cur != null) duplicateAnim(cur); checkpoint(); return true;
                default: break;
            }
        }
        double stepMs = (snapMs > 0 ? snapMs : 10) * (shift ? 10 : 1);
        switch (key) {
            case GLFW.GLFW_KEY_SPACE: togglePlay(); return true;
            case GLFW.GLFW_KEY_DELETE: case GLFW.GLFW_KEY_BACKSPACE: deleteSelectedKeys(); checkpoint(); return true;
            case GLFW.GLFW_KEY_F: fitView(); return true;
            case GLFW.GLFW_KEY_K: addKeyAtPlayhead(); checkpoint(); return true;
            case GLFW.GLFW_KEY_HOME: if (cur != null) { playing = false; AnimEngine.kill(cur); } playhead = 0; return true;
            case GLFW.GLFW_KEY_END: if (cur != null) { playing = false; AnimEngine.kill(cur); } playhead = 1; return true;
            case GLFW.GLFW_KEY_LEFT: if (cur != null) { playing = false; AnimEngine.kill(cur); playhead = clamp(playhead - stepMs / dur(), 0, 1); } return true;
            case GLFW.GLFW_KEY_RIGHT: if (cur != null) { playing = false; AnimEngine.kill(cur); playhead = clamp(playhead + stepMs / dur(), 0, 1); } return true;
            case GLFW.GLFW_KEY_TAB: preview = !preview; viewInit = false; return true;
            case GLFW.GLFW_KEY_ESCAPE:
                if (preview) { preview = false; viewInit = false; return true; }
                if (!selKeys.isEmpty()) { clearSel(); return true; }
                close();
                return true;
            default: break;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (popup != null) {
            if (popup.search && c >= 32 && c != 127 && popup.q.length() < 24) { popup.q += c; popup.scroll = 0; }
            return true;
        }
        if (editKey != null) { typeChar(c); return true; }
        return super.charTyped(c, mods);
    }
}
