package dev.ocl.client.gui.maker;

import dev.ocl.client.util.Compat;
import dev.ocl.client.gui.OclScreen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.maker.CrosshairDef;
import dev.ocl.client.maker.CrosshairEngine;
import dev.ocl.client.maker.CursorDef;
import dev.ocl.client.maker.CursorEngine;
import dev.ocl.client.maker.MakerPack;
import dev.ocl.client.maker.MakerStore;
import dev.ocl.client.maker.PixelImage;
import dev.ocl.client.maker.SkinManager;
import dev.ocl.client.maker.SkinTemplate;
import dev.ocl.client.module.render.CrosshairModule;
import dev.ocl.client.module.render.CustomCursorModule;
import dev.ocl.client.util.AssetLib;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Редактор Maker: пиксельный холст для скинов, прицелов, курсоров и текстур ресурспаков.
 * Скин — 64×64 с живым превью на твоём игроке; прицел — части и правила движка;
 * курсор — картинка и точка клика (hotspot), которая в картинку не попадает;
 * текстура — кадры анимации и запись в ресурспак «OCL Maker» (появляется в Asset Editor).
 * Клавиши: B кисть, E ластик, G заливка, I пипетка, L линия, R рамка, P части, K точка клика,
 * M зеркало, H сетка, Ctrl+Z / Ctrl+Y отмена, Ctrl+S сохранить, колесо — масштаб,
 * средняя кнопка — двигать холст.
 */
public class MakerScreen extends OclScreen {
    public enum Mode {
        SKIN("Скин"), CROSSHAIR("Прицел"), CURSOR("Курсор"), TEXTURE("Текстура ресурспака");
        final String title;
        Mode(String t) { title = t; }
    }

    private enum Tool {
        PEN("Кисть"), ERASER("Ластик"), FILL("Заливка"), PICK("Пипетка"), LINE("Линия"), RECT("Рамка"), PART("Часть"),
        HOTSPOT("Точка клика");
        final String title;
        Tool(String t) { title = t; }
    }

    private enum Drag { NONE, CANVAS, PAN, SV, HUE, ALPHA, HOTSPOT }

    private enum Modal { NONE, PICK }

    private record Hit(int x, int y, int w, int h, Runnable left, Runnable right) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Snap(List<int[]> frames, int[] parts, int cur, List<String> names, List<CrosshairDef.Rule> rules,
                        int hotX, int hotY) {}

    private record Pick(String coll, String rel) {}

    // ---- цвета интерфейса ----
    private static final int LINE = 0xFF26262E;
    private static final int GOLD = 0xFFFFC840;
    private static final int RED = 0xFFFF6060;
    private static final int[] PART_COLORS = {0xFFFF5555, 0xFF55FF55, 0xFF5599FF, 0xFFFFDD44, 0xFFFF66FF, 0xFF44DDDD,
            0xFFFF9944, 0xFFAA77FF, 0xFF99DD55, 0xFFFF7799, 0xFF77CCFF, 0xFFCCCC77};
    private static final int[] PALETTE = {0xFFFFFFFF, 0xFFC0C0C0, 0xFF808080, 0xFF404040, 0xFF000000, 0xFFFF4040, 0xFFFF9030, 0xFFFFE040,
            0xFF80E040, 0xFF30B040, 0xFF40D8D8, 0xFF4080FF, 0xFF8050E0, 0xFFFF70C0, 0xFF8B5A2B, 0xFFE0AC69};
    private static final int[] PREVIEW_BG = {0xFF202028, 0xFFEDEDED, 0xFF4C9A3C, 0xFF6FA8DC, 0xFF7A2020};

    // ---- что редактируем ----
    private final Screen parent;
    private final Mode mode;
    private String name;
    private int dw = 16, dh = 16;
    private final List<int[]> frames = new ArrayList<>();
    private int cur;
    private int[] parts;
    private List<String> partNames = new ArrayList<>();
    private List<CrosshairDef.Rule> rules = new ArrayList<>();
    private boolean invert = true;
    private int curPart = 0;
    /** Точка клика курсора: пиксель, в который попадает нажатие (не часть картинки). */
    private int hotX, hotY;
    private boolean slim;
    private String target = "";
    private int frameTime = 2;
    private boolean interpolate, onion;

    // ---- инструменты ----
    private Tool tool = Tool.PEN;
    private int brush = 1;
    private boolean mirrorX, mirrorY, grid = true, showParts = true, showGuide = true;
    private int color = 0xFFFFFFFF, alpha = 255;
    private float hue, sat, val = 1f;
    private final List<Integer> recent = new ArrayList<>();

    // ---- холст ----
    private int zoom = 8;
    private double panX, panY;
    private boolean needFit = true;
    private int cax, cay;
    private Drag drag = Drag.NONE;
    private int lastX, lastY, startX, startY;
    private boolean erasing;
    private int[] shapeBase, shapePartsBase;
    private final Deque<Snap> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    // ---- экран ----
    private final List<Hit> hits = new ArrayList<>();
    private final List<TextFieldWidget> visibleFields = new ArrayList<>();
    private int clipT = 0, clipB = 10000;
    private int px0, py0, pw, ph;
    private int tx0, tx1, cvx0, cvy0, cvx1, cvy1, rx0, ry0, rx1, ry1, stripY0, stripY1;
    private int svx, svy, svw, svh, hux, huy, huw, huh, alx, aly, alw, alh;
    private double rightScroll, stripScroll;
    private int rightContentH;
    private String status = "";
    private long statusUntil;
    private boolean syncingHex;
    private boolean previewDirty = true;
    private boolean xhDirty = true;
    private int previewBg;
    private final Set<String> forced = new HashSet<>();
    private CrosshairDef def;
    private CrosshairEngine.Built built;
    private PixelImage skinImg;
    private boolean saved;

    private Modal modal = Modal.NONE;
    private List<Pick> pickList = List.of();
    private String pickQuery = null;
    private double pickScroll;

    private TextFieldWidget nameField, hexField, partField, targetField, searchField;

    public MakerScreen(Screen parent, Mode mode, String projectName) {
        super(Text.literal("Maker"));
        this.parent = parent;
        this.mode = mode;
        this.name = projectName;
        this.isNew = projectName == null;
        switch (mode) {
            case SKIN -> loadSkin();
            case CROSSHAIR -> loadCrosshair();
            case CURSOR -> loadCursor();
            case TEXTURE -> loadTexture();
        }
        setColor(0xFFFFFFFF);
    }

    @Override public boolean shouldPause() { return false; }

    // ================================================================ загрузка проекта

    private static String uniqueName(String prefix, String kind, String ext) {
        for (int i = 1; ; i++) {
            String n = prefix + " " + i;
            if (!MakerStore.exists(kind, MakerStore.safe(n) + ext)) return n;
        }
    }

    private void loadSkin() {
        PixelImage img = null;
        if (name != null) {
            try {
                byte[] b = MakerStore.read(MakerStore.SKINS, MakerStore.safe(name) + ".png");
                if (b != null) img = SkinTemplate.toSkin(PixelImage.fromPng(b), false);
            } catch (Exception ignored) {}
            MakerStore.SkinMeta m = MakerStore.loadJson(MakerStore.SKINS, MakerStore.safe(name) + ".skin.json", MakerStore.SkinMeta.class);
            slim = m != null && m.slim;
        } else {
            name = uniqueName("Скин", MakerStore.SKINS, ".png");
        }
        if (img == null) img = gameSkin(false);
        dw = 64;
        dh = 64;
        frames.add(img.px.clone());
        skinImg = new PixelImage(64, 64);
    }

    private PixelImage gameSkin(boolean alex) {
        try {
            byte[] b = MakerStore.gameTexture(alex ? "entity/player/slim/alex.png" : "entity/player/wide/steve.png");
            if (b != null) return SkinTemplate.toSkin(PixelImage.fromPng(b), alex);
        } catch (Exception ignored) {}
        return new PixelImage(64, 64);
    }

    private void loadCrosshair() {
        CrosshairDef d = null;
        if (name != null) d = MakerStore.loadJson(MakerStore.CROSSHAIRS, MakerStore.safe(name) + ".json", CrosshairDef.class);
        else name = uniqueName("Прицел", MakerStore.CROSSHAIRS, ".json");
        if (d == null) d = CrosshairDef.preset("plus");
        d.normalize();
        dw = dh = d.size;
        frames.add(d.px.clone());
        parts = d.part.clone();
        partNames = new ArrayList<>(d.partNames);
        rules = copyRules(d.rules);
        invert = d.invert;
        curPart = partNames.isEmpty() ? -1 : 0;
        def = new CrosshairDef();
        built = new CrosshairEngine.Built(def);
        syncDef();
    }

    private void loadCursor() {
        CursorDef d = null;
        if (name != null) d = MakerStore.loadJson(MakerStore.CURSORS, MakerStore.safe(name) + ".json", CursorDef.class);
        else name = uniqueName("Курсор", MakerStore.CURSORS, ".json");
        if (d == null) d = CursorDef.preset("arrow");
        d.normalize();
        dw = dh = d.size;
        frames.add(d.px.clone());
        hotX = d.hotX;
        hotY = d.hotY;
    }

    private void loadTexture() {
        MakerStore.TexProject tp = null;        if (name != null) tp = MakerStore.loadJson(MakerStore.TEXTURES, MakerStore.safe(name) + ".json", MakerStore.TexProject.class);
        else name = uniqueName("Текстура", MakerStore.TEXTURES, ".json");
        if (tp == null || tp.frames == null || tp.frames.isEmpty() || tp.w <= 0 || tp.h <= 0) {
            dw = dh = 16;
            frames.add(new int[256]);
        } else {
            dw = tp.w;
            dh = tp.h;
            for (int[] f : tp.frames) frames.add(f.length == dw * dh ? f.clone() : java.util.Arrays.copyOf(f, dw * dh));
            target = tp.target == null ? "" : tp.target;
            frameTime = Math.max(1, tp.frametime);
            interpolate = tp.interpolate;
        }
    }

    private static List<CrosshairDef.Rule> copyRules(List<CrosshairDef.Rule> src) {
        List<CrosshairDef.Rule> r = new ArrayList<>();
        for (CrosshairDef.Rule x : src) r.add(new CrosshairDef.Rule(x.trigger, x.action, x.mask, x.color, x.amount));
        return r;
    }

    /** Прицел-черновик для превью и сохранения делит с редактором те же массивы и списки. */
    private void syncDef() {
        if (def == null) return;
        def.size = dw;
        def.px = frames.get(0);
        def.part = parts;
        def.partNames = partNames;
        def.rules = rules;
        def.invert = invert;
    }

    // ================================================================ экран: жизненный цикл

    @Override
    protected void init() {
        if (nameField == null) {
            nameField = field(40, name);
            hexField = field(8, "FFFFFF");
            partField = field(16, "");
            targetField = field(80, target);
            searchField = field(40, "");
            hexField.setChangedListener(s -> {
                if (syncingHex) return;
                String t = s.trim();
                if (t.startsWith("#")) t = t.substring(1);
                if (t.length() != 6 && t.length() != 8) return;
                try {
                    long v = Long.parseLong(t, 16);
                    int argb = t.length() == 6 ? (int) (0xFF000000L | v) : (int) v;
                    applyColor(argb, false);
                } catch (NumberFormatException ignored) {}
            });
            targetField.setChangedListener(s -> target = s.trim());
            searchField.setChangedListener(s -> pickScroll = 0);
        }
        AssetLib.rescan();
    }

    private TextFieldWidget field(int max, String text) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, 0, 0, 100, 10, Text.literal(""));
        f.setDrawsBackground(false);
        f.setMaxLength(max);
        f.setText(text == null ? "" : text);
        return f;
    }

    @Override
    public void removed() {
        if (mode == Mode.SKIN) SkinManager.clearPreview();
        if (built != null) built.release();
        AssetLib.clearCache();
    }

    @Override
    public void close() { back(); }

    private void back() {
        // пустой новый проект, в котором ничего не делали, на диск не пишем
        boolean untouched = isNew && !saved && !touched && undo.isEmpty();
        if (!untouched) save(false);
        if (client != null) client.setScreen(parent);
    }

    private void say(String t) {
        status = t;
        statusUntil = System.currentTimeMillis() + 4500;
    }

    // ================================================================ документ

    private int[] fr() { return frames.get(cur); }

    private void markDirty() {
        previewDirty = true;
        xhDirty = true;
    }

    private Snap snap() {
        List<int[]> f = new ArrayList<>();
        for (int[] a : frames) f.add(a.clone());
        return new Snap(f, parts == null ? null : parts.clone(), cur, new ArrayList<>(partNames), copyRules(rules), hotX, hotY);
    }

    private void restore(Snap s) {
        frames.clear();
        for (int[] a : s.frames()) frames.add(a.clone());
        parts = s.parts() == null ? null : s.parts().clone();
        cur = Math.min(s.cur(), frames.size() - 1);
        partNames = new ArrayList<>(s.names());
        rules = copyRules(s.rules());
        hotX = s.hotX();
        hotY = s.hotY();
        if (curPart >= partNames.size()) curPart = partNames.isEmpty() ? -1 : 0;
        syncDef();
        markDirty();
    }

    private void pushUndo() {
        undo.push(snap());
        redo.clear();
        while (undo.size() > 60) undo.removeLast();
    }

    private void doUndo() {
        if (undo.isEmpty()) return;
        redo.push(snap());
        restore(undo.pop());
    }

    private void doRedo() {
        if (redo.isEmpty()) return;
        undo.push(snap());
        restore(redo.pop());
    }

    private void setPx(int x, int y, int argb, boolean erase) {
        if (x < 0 || y < 0 || x >= dw || y >= dh) return;
        int i = y * dw + x;
        fr()[i] = erase ? 0 : argb;
        if (parts != null) parts[i] = erase ? -1 : curPart;
    }

    private void brushAt(int x, int y, int argb, boolean erase) {
        int off = (brush - 1) / 2;
        for (int j = 0; j < brush; j++) for (int i = 0; i < brush; i++) setPx(x - off + i, y - off + j, argb, erase);
    }

    private void putPoint(int x, int y, int argb, boolean erase) {
        brushAt(x, y, argb, erase);
        if (mirrorX) brushAt(dw - 1 - x, y, argb, erase);
        if (mirrorY) brushAt(x, dh - 1 - y, argb, erase);
        if (mirrorX && mirrorY) brushAt(dw - 1 - x, dh - 1 - y, argb, erase);
    }

    private void putLine(int x0, int y0, int x1, int y1, int argb, boolean erase) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int guard = 0;
        while (guard++ < 10000) {
            putPoint(x0, y0, argb, erase);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }

    private void putRect(int x0, int y0, int x1, int y1, int argb, boolean erase) {
        putLine(x0, y0, x1, y0, argb, erase);
        putLine(x0, y1, x1, y1, argb, erase);
        putLine(x0, y0, x0, y1, argb, erase);
        putLine(x1, y0, x1, y1, argb, erase);
    }

    private void fill(int x, int y, boolean erase) {
        List<Integer> region = PixelImage.flood(fr(), dw, dh, x, y);
        for (int i : region) {
            fr()[i] = erase ? 0 : color;
            if (parts != null) parts[i] = erase ? -1 : curPart;
        }
    }

    private void assignPart(int x, int y, boolean flood) {
        if (parts == null) return;
        if (flood) {
            for (int i : PixelImage.floodVisible(fr(), dw, dh, x, y)) parts[i] = curPart;
        } else if (x >= 0 && y >= 0 && x < dw && y < dh && (fr()[y * dw + x] >>> 24) != 0) {
            parts[y * dw + x] = curPart;
        }
    }

    // ---- старт / ход / конец мазка ----

    private void canvasPress(int x, int y, int button) {
        if (x < 0 || y < 0 || x >= dw || y >= dh) {
            if (tool != Tool.PICK) return;
        }
        boolean right = button == 1;
        if (tool == Tool.PICK) {
            if (x >= 0 && y >= 0 && x < dw && y < dh) {
                int c = fr()[y * dw + x];
                if ((c >>> 24) != 0) applyColor(c, true);
            }
            return;
        }
        if (tool == Tool.HOTSPOT) {
            pushUndo();
            drag = Drag.HOTSPOT;
            lastX = startX = x;
            lastY = startY = y;
            setHotspot(x, y);
            markDirty();
            return;
        }
        pushUndo();
        erasing = right || tool == Tool.ERASER;
        drag = Drag.CANVAS;
        lastX = startX = x;
        lastY = startY = y;
        switch (tool) {
            case PEN, ERASER -> putPoint(x, y, color, erasing);
            case FILL -> { fill(x, y, erasing); drag = Drag.NONE; }
            case PART -> { assignPart(x, y, right); if (right) drag = Drag.NONE; }
            case LINE, RECT -> {
                shapeBase = fr().clone();
                shapePartsBase = parts == null ? null : parts.clone();
            }
            default -> { }
        }
        markDirty();
    }

    private void canvasDrag(int x, int y) {
        if (x == lastX && y == lastY) return;
        switch (tool) {
            case HOTSPOT -> setHotspot(x, y);
            case PEN, ERASER -> putLine(lastX, lastY, x, y, color, erasing);
            case PART -> {
                int steps = Math.max(Math.abs(x - lastX), Math.abs(y - lastY));
                for (int i = 0; i <= steps; i++) {
                    int ix = steps == 0 ? x : lastX + (x - lastX) * i / steps;
                    int iy = steps == 0 ? y : lastY + (y - lastY) * i / steps;
                    assignPart(ix, iy, false);
                }
            }
            case LINE, RECT -> {
                System.arraycopy(shapeBase, 0, fr(), 0, shapeBase.length);
                if (parts != null && shapePartsBase != null) System.arraycopy(shapePartsBase, 0, parts, 0, parts.length);
                if (tool == Tool.LINE) putLine(startX, startY, x, y, color, erasing);
                else putRect(startX, startY, x, y, color, erasing);
            }
            default -> { }
        }
        lastX = x;
        lastY = y;
        markDirty();
    }

    private void canvasRelease() {
        if (drag != Drag.CANVAS) return;
        drag = Drag.NONE;
        shapeBase = null;
        shapePartsBase = null;
        if (!erasing && tool != Tool.PART && tool != Tool.HOTSPOT) {
            recent.remove((Integer) color);
            recent.add(0, color);
            while (recent.size() > 10) recent.remove(recent.size() - 1);
        }
        markDirty();
    }

    /** Двигает точку клика, не трогая пиксели. */
    private void setHotspot(int x, int y) {
        hotX = Math.max(0, Math.min(dw - 1, x));
        hotY = Math.max(0, Math.min(dh - 1, y));
    }

    // ---- цвет ----

    private void setColor(int argb) { applyColor(argb, true); }

    /** syncText: обновлять ли поле hex (false, когда цвет пришёл из самого поля). */
    private void applyColor(int argb, boolean syncText) {
        color = argb;
        alpha = argb >>> 24;
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        val = mx / 255f;
        sat = mx == 0 ? 0f : (mx - mn) / (float) mx;
        if (mx != mn) {
            float h;
            float d = mx - mn;
            if (mx == r) h = ((g - b) / d) % 6f;
            else if (mx == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            h /= 6f;
            if (h < 0) h += 1f;
            hue = h;
        }
        if (syncText && hexField != null && !hexField.isFocused()) syncHex();
    }

    private void syncHex() {
        syncingHex = true;
        hexField.setText(alpha == 255 ? String.format(Locale.ROOT, "%06X", color & 0xFFFFFF) : String.format(Locale.ROOT, "%08X", color));
        syncingHex = false;
    }

    private void colorFromHsv() {
        int rgb = MathHelper.hsvToRgb(hue, sat, val) & 0xFFFFFF;
        color = (alpha << 24) | rgb;
        if (hexField != null && !hexField.isFocused()) syncHex();
    }

    // ---- части прицела ----

    private int partColor(int i) { return i < 0 ? 0xFF8A8A94 : PART_COLORS[i % PART_COLORS.length]; }

    private void addPart() {
        if (partNames.size() >= CrosshairDef.MAX_PARTS) { say("Максимум частей: " + CrosshairDef.MAX_PARTS); return; }
        String n = partField.getText().trim();
        if (n.isEmpty()) n = "Часть " + (partNames.size() + 1);
        pushUndo();
        partNames.add(n);
        curPart = partNames.size() - 1;
        partField.setText("");
        markDirty();
    }

    private void removePart(int i) {
        pushUndo();
        partNames.remove(i);
        for (int k = 0; k < parts.length; k++) {
            if (parts[k] == i) parts[k] = -1;
            else if (parts[k] > i) parts[k]--;
        }
        for (CrosshairDef.Rule r : rules) r.mask = (r.mask & ((1 << i) - 1)) | ((r.mask >>> (i + 1)) << i);
        if (curPart >= partNames.size()) curPart = partNames.size() - 1;
        markDirty();
    }

    private void autoSplit() {
        pushUndo();
        CrosshairDef tmp = new CrosshairDef();
        tmp.size = dw;
        tmp.px = fr();
        tmp.part = new int[dw * dh];
        tmp.splitBySides();
        partNames = new ArrayList<>(tmp.partNames);
        System.arraycopy(tmp.part, 0, parts, 0, parts.length);
        for (CrosshairDef.Rule r : rules) r.mask &= (1 << partNames.size()) - 1;
        curPart = 0;
        syncDef();
        markDirty();
        say("Части разложены по сторонам");
    }

    private void applyDef(CrosshairDef d) {
        pushUndo();
        d.normalize();
        dw = dh = d.size;
        frames.clear();
        frames.add(d.px.clone());
        cur = 0;
        parts = d.part.clone();
        partNames = new ArrayList<>(d.partNames);
        rules = copyRules(d.rules);
        curPart = partNames.isEmpty() ? -1 : 0;
        needFit = true;
        syncDef();
        markDirty();
    }

    /** Заменяет холст курсором (готовая форма или картинка из PNG). */
    private void applyCursor(CursorDef d) {
        pushUndo();
        d.normalize();
        dw = dh = d.size;
        frames.clear();
        frames.add(d.px.clone());
        cur = 0;
        hotX = d.hotX;
        hotY = d.hotY;
        needFit = true;
        markDirty();
    }

    // ---- кадры и размер ----

    private void newDoc(int n) {
        pushUndo();
        dw = dh = n;
        frames.clear();
        frames.add(new int[n * n]);
        cur = 0;
        needFit = true;
        markDirty();
    }

    private void setFramesFrom(PixelImage img) {
        pushUndo();
        frames.clear();
        int fw = img.w, fh = img.h;
        if (img.h > img.w && img.h % img.w == 0) {
            fh = img.w;
            for (int i = 0; i < img.h / img.w; i++) frames.add(img.sub(0, i * fh, fw, fh).px);
        } else {
            frames.add(img.px.clone());
        }
        dw = fw;
        dh = fh;
        cur = 0;
        needFit = true;
        markDirty();
    }

    private void loadOriginal() {
        String err = MakerPack.checkRel(target);
        if (err != null) { say(err); return; }
        byte[] b = MakerStore.gameTexture(target.trim().toLowerCase(Locale.ROOT));
        if (b == null) { say("Такой текстуры в игре нет — рисуй с нуля"); return; }
        try {
            PixelImage img = PixelImage.fromPng(b);
            if (img.w > 256 || img.h > 1024) { say("Слишком большая текстура (до 256 в ширину)"); return; }
            setFramesFrom(img);
            byte[] meta = MakerStore.gameTexture(target.trim().toLowerCase(Locale.ROOT) + ".mcmeta");
            if (meta != null) {
                try {
                    JsonElement e = JsonParser.parseString(new String(meta, StandardCharsets.UTF_8));
                    JsonObject an = e.getAsJsonObject().getAsJsonObject("animation");
                    if (an != null) {
                        if (an.has("frametime")) frameTime = Math.max(1, an.get("frametime").getAsInt());
                        if (an.has("interpolate")) interpolate = an.get("interpolate").getAsBoolean();
                    }
                } catch (Exception ignored) {}
            }
            say("Загружен оригинал: " + frames.size() + " кадр(ов) " + dw + "×" + dh);
        } catch (Exception e) {
            say("Не удалось прочитать текстуру");
        }
    }

    // ================================================================ сохранение и вывод

    private String projectName() {
        String n = nameField == null ? name : nameField.getText().trim();
        return n == null || n.isEmpty() ? name : n;
    }

    private boolean save(boolean announce) {
        try {
            String n = projectName();
            name = n;
            String f = MakerStore.safe(n);
            switch (mode) {
                case SKIN -> {
                    MakerStore.write(MakerStore.SKINS, f + ".png", new PixelImage(64, 64, frames.get(0)).toPng());
                    MakerStore.SkinMeta m = new MakerStore.SkinMeta();
                    m.slim = slim;
                    MakerStore.saveJson(MakerStore.SKINS, f + ".skin.json", m);
                    if (n.equals(SkinManager.activeName())) SkinManager.apply(n);
                }
                case CROSSHAIR -> {
                    syncDef();
                    MakerStore.saveJson(MakerStore.CROSSHAIRS, f + ".json", def);
                    if (n.equals(CrosshairEngine.activeName())) CrosshairEngine.reload();
                }
                case CURSOR -> {
                    CursorDef d = new CursorDef();
                    d.size = dw;
                    d.px = frames.get(0);
                    d.hotX = hotX;
                    d.hotY = hotY;
                    d.normalize();
                    MakerStore.saveJson(MakerStore.CURSORS, f + ".json", d);
                    if (n.equals(CursorEngine.activeName())) CursorEngine.reload();
                }
                case TEXTURE -> {
                    MakerStore.TexProject tp = new MakerStore.TexProject();
                    tp.target = target;
                    tp.w = dw;
                    tp.h = dh;
                    tp.frames = new ArrayList<>(frames);
                    tp.frametime = frameTime;
                    tp.interpolate = interpolate;
                    MakerStore.saveJson(MakerStore.TEXTURES, f + ".json", tp);
                }
            }
            saved = true;
            if (announce) say("Проект сохранён");
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            say("Не удалось сохранить: " + e.getMessage());
            return false;
        }
    }

    private void toPack(String rel, PixelImage img, String mcmeta, String where) {
        try {
            MakerPack.writeTexture(rel, img.toPng(), mcmeta);
            MakerPack.refreshAssetEditor();
            String m = "В пак «" + MakerPack.NAME + "» записано: " + rel + " (Asset Editor → " + where + ")";
            say(m);
            Toasts.push("Записано в пак " + MakerPack.NAME);
        } catch (Exception e) {
            e.printStackTrace();
            say("Не удалось записать в пак: " + e.getMessage());
        }
    }

    private void exportSkinToPack() {
        toPack("entity/player/" + (slim ? "slim/alex.png" : "wide/steve.png"), new PixelImage(64, 64, frames.get(0)), null, "Скины");
    }

    private void exportCrosshairToPack() {
        toPack("gui/sprites/hud/crosshair.png", new PixelImage(dw, dh, frames.get(0)), null, "Прицел");
    }

    private void exportTextureToPack() {
        String err = MakerPack.checkRel(target);
        if (err != null) { say(err); return; }
        String rel = target.trim().toLowerCase(Locale.ROOT);
        PixelImage out = frames.size() == 1 ? new PixelImage(dw, dh, frames.get(0)) : PixelImage.stack(frames, dw, dh);
        String where = AssetLib.collectionOf(rel) == null ? "Maker" : AssetLib.byId(AssetLib.collectionOf(rel)).title();
        toPack(rel, out, frames.size() > 1 ? MakerPack.animationMeta(frameTime, interpolate) : null, where);
    }

    private void enablePack() {
        MakerPack.enable();
        say("Пак «" + MakerPack.NAME + "» включён");
    }

    private String projectKind() {
        return switch (mode) {
            case SKIN -> MakerStore.SKINS;
            case CROSSHAIR -> MakerStore.CROSSHAIRS;
            case CURSOR -> MakerStore.CURSORS;
            case TEXTURE -> MakerStore.TEXTURES;
        };
    }

    private void openFolder() {
        try {
            Path d = MakerStore.dir(projectKind());
            Util.getOperatingSystem().open(d.toUri());
        } catch (Throwable t) {
            say("Не удалось открыть папку");
        }
    }

    private void exportPng() {
        try {
            save(false);
            PixelImage img = mode == Mode.TEXTURE && frames.size() > 1 ? PixelImage.stack(frames, dw, dh) : new PixelImage(dw, dh, frames.get(0));
            Path out = MakerStore.dir(projectKind())
                    .resolve(MakerStore.safe(projectName()) + "_export.png");
            Files.write(out, img.toPng());
            say("PNG: " + out.getFileName() + " (в папке проектов)");
        } catch (Exception e) {
            say("Не удалось сохранить PNG");
        }
    }

    // ================================================================ файлы из проводника

    @Override
    public void onFilesDropped(List<Path> paths) {
        for (Path p : paths) {
            if (!p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) continue;
            try {
                PixelImage img = PixelImage.fromPng(Files.readAllBytes(p));
                switch (mode) {
                    case SKIN -> {
                        pushUndo();
                        frames.set(0, SkinTemplate.toSkin(img, slim).px.clone());
                    }
                    case CROSSHAIR -> {
                        int s = dw;
                        PixelImage sq = img.w == s && img.h == s ? img : img.resized(s, s);
                        pushUndo();
                        frames.set(0, sq.px.clone());
                        java.util.Arrays.fill(parts, -1);
                        autoSplit();
                    }
                    case CURSOR -> applyCursor(CursorDef.fromImage(img));
                    case TEXTURE -> {
                        if (img.w > 256 || img.h > 1024) { say("Слишком большая картинка"); return; }
                        setFramesFrom(img);
                    }
                }
                markDirty();
                say("Импортировано: " + p.getFileName());
                return;
            } catch (Exception e) {
                say("Не удалось прочитать PNG");
            }
        }
    }

    // ================================================================ отрисовка: помощники

    private void addHit(int x, int y, int w, int h, Runnable left, Runnable right) {
        int y0 = Math.max(y, clipT), y1 = Math.min(y + h, clipB);
        if (y1 <= y0) return;
        hits.add(new Hit(x, y0, w, y1 - y0, left, right));
    }

    private void box(DrawContext ctx, int x, int y, int w, int h, int fill, int border) {
        ctx.fill(x, y, x + w, y + h, border);
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String label, int mx, int my, boolean active, Runnable action) {
        button(ctx, x, y, w, h, label, mx, my, active, action, null);
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String label, int mx, int my, boolean active, Runnable action, Runnable rightAction) {
        boolean hov = mx >= x && mx < x + w && my >= Math.max(y, clipT) && my < Math.min(y + h, clipB);
        int bg = active ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? Theme.CARD_HI : Theme.CARD;
        ctx.fill(x, y, x + w, y + h, bg);
        String t = fit(label, w - 4);
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2 + 1, active ? Theme.TEXT : 0xFFD0D0DA, false);
        addHit(x, y, w, h, action, rightAction);
    }

    private String fit(String s, int w) {
        return textRenderer.getWidth(s) <= w ? s : textRenderer.trimToWidth(s, Math.max(4, w - 6)) + "…";
    }

    private int title(DrawContext ctx, int x, int y, int w, String text) {
        ctx.fill(x, y + 9, x + w, y + 10, LINE);
        int tw = textRenderer.getWidth(text) + 8;
        ctx.fill(x, y + 2, x + tw, y + 14, Theme.bg());
        ctx.drawText(textRenderer, text, x + 2, y + 4, Theme.ACCENT, false);
        return y + 18;
    }

    private int note(DrawContext ctx, int x, int y, int w, String text) {
        for (var line : textRenderer.wrapLines(Text.literal(text), w)) {
            ctx.drawText(textRenderer, line, x, y, Theme.TEXT_DIM, false);
            y += 10;
        }
        return y + 2;
    }

    private void drawField(DrawContext ctx, TextFieldWidget f, int x, int y, int w, int mx, int my, float delta, String hint) {
        box(ctx, x, y, w, 14, Theme.CARD, f.isFocused() ? Theme.ACCENT : LINE);
        f.setX(x + 4);
        f.setY(y + 3);
        f.setWidth(w - 8);
        f.render(ctx, mx, my, delta);
        if (f.getText().isEmpty() && !f.isFocused() && hint != null) ctx.drawText(textRenderer, hint, x + 4, y + 3, 0xFF5A5A66, false);
        visibleFields.add(f);
    }

    private void touch() { touched = true; }

    private boolean touched;
    private boolean isNew;

    // ================================================================ отрисовка

    @Override
    public void render(DrawContext ctx, int rawMx, int rawMy, float delta) {
        hits.clear();
        visibleFields.clear();
        clipT = 0;
        clipB = 10000;
        int mx = modal == Modal.NONE ? rawMx : -9999;
        int my = modal == Modal.NONE ? rawMy : -9999;

        ctx.fill(0, 0, width, height, 0xC8000000);
        px0 = 8;
        py0 = 8;
        pw = width - 16;
        ph = height - 16;
        Render2D.round(ctx, px0, py0, pw, ph, Theme.bg());

        int topH = 24, toolW = 48, rightW = pw < 520 ? 134 : 158;
        int bottomH = mode == Mode.TEXTURE ? 58 : 16;
        tx0 = px0 + 4;
        tx1 = tx0 + toolW;
        cvx0 = tx1 + 4;
        cvx1 = px0 + pw - rightW - 8;
        cvy0 = py0 + topH + 2;
        cvy1 = py0 + ph - bottomH - 2;
        rx0 = px0 + pw - rightW - 4;
        rx1 = px0 + pw - 4;
        ry0 = py0 + topH + 2;
        ry1 = py0 + ph - 4;
        stripY0 = cvy1 + 4;
        stripY1 = py0 + ph - 18;

        if (needFit) fit();
        cax = (cvx0 + cvx1) / 2 + (int) panX - dw * zoom / 2;
        cay = (cvy0 + cvy1) / 2 + (int) panY - dh * zoom / 2;

        if (!hexField.isFocused()) syncHex();
        if (mode == Mode.SKIN && previewDirty) {
            System.arraycopy(frames.get(0), 0, skinImg.px, 0, skinImg.px.length);
            SkinManager.setPreview(skinImg, slim);
            previewDirty = false;
        }
        if (mode == Mode.CROSSHAIR && xhDirty) {
            syncDef();
            built.invalidate();
            xhDirty = false;
        }

        drawTop(ctx, mx, my, delta);
        drawTools(ctx, mx, my);
        drawCanvas(ctx, mx, my);
        drawRight(ctx, mx, my, delta);
        drawBottom(ctx, mx, my);

        if (modal == Modal.PICK) {
            hits.clear();
            visibleFields.clear();
            ctx.fill(0, 0, width, height, 0x90000000);
            drawPickModal(ctx, rawMx, rawMy, delta);
        }
    }

    private void fit() {
        int aw = cvx1 - cvx0 - 16, ah = cvy1 - cvy0 - 16;
        zoom = Math.max(1, Math.min(Math.min(aw / Math.max(1, dw), ah / Math.max(1, dh)), 40));
        panX = 0;
        panY = 0;
        needFit = false;
    }

    private void drawTop(DrawContext ctx, int mx, int my, float delta) {
        int y = py0 + 5;
        button(ctx, px0 + 4, y, 56, 14, "← Назад", mx, my, false, this::back);
        ctx.drawText(textRenderer, mode.title, px0 + 68, y + 3, Theme.TEXT, true);
        int nx = px0 + 68 + textRenderer.getWidth(mode.title) + 10;
        int nw = Math.min(150, px0 + pw - 170 - nx);
        if (nw > 40) drawField(ctx, nameField, nx, y, nw, mx, my, delta, "название проекта");
        button(ctx, px0 + pw - 4 - 74, y, 74, 14, "Сохранить", mx, my, true, () -> save(true));
        button(ctx, px0 + pw - 4 - 74 - 4 - 50, y, 50, 14, "Папка", mx, my, false, this::openFolder);
    }

    private void drawTools(DrawContext ctx, int mx, int my) {
        int x = tx0, w = tx1 - tx0, y = cvy0;
        for (Tool t : Tool.values()) {
            if (t == Tool.PART && mode != Mode.CROSSHAIR) continue;
            if (t == Tool.HOTSPOT && mode != Mode.CURSOR) continue;
            final Tool tt = t;
            button(ctx, x, y, w, 14, t.title, mx, my, tool == t, () -> tool = tt);
            y += 16;
        }
        y += 4;
        ctx.drawText(textRenderer, "Размер " + brush, x + 2, y, Theme.TEXT_DIM, false);
        y += 11;
        button(ctx, x, y, w / 2 - 1, 14, "−", mx, my, false, () -> brush = Math.max(1, brush - 1));
        button(ctx, x + w / 2 + 1, y, w / 2 - 1, 14, "+", mx, my, false, () -> brush = Math.min(8, brush + 1));
        y += 20;
        button(ctx, x, y, w, 14, "Зерк. X", mx, my, mirrorX, () -> mirrorX = !mirrorX);
        y += 16;
        button(ctx, x, y, w, 14, "Зерк. Y", mx, my, mirrorY, () -> mirrorY = !mirrorY);
        y += 16;
        button(ctx, x, y, w, 14, "Сетка", mx, my, grid, () -> grid = !grid);
        y += 20;
        button(ctx, x, y, w, 14, "Отмена", mx, my, false, this::doUndo);
        y += 16;
        button(ctx, x, y, w, 14, "Повтор", mx, my, false, this::doRedo);
        y += 20;
        button(ctx, x, y, w, 14, "Вписать", mx, my, false, () -> needFit = true);
    }

    private int cellX(double mx) { return Math.floorDiv((int) Math.floor(mx) - cax, zoom); }

    private int cellY(double my) { return Math.floorDiv((int) Math.floor(my) - cay, zoom); }

    private void drawPixels(DrawContext ctx, int[] data, int scaleA) {
        int z = zoom;
        for (int y = 0; y < dh; y++) {
            for (int x = 0; x < dw; x++) {
                int c = data[y * dw + x];
                int a = c >>> 24;
                if (a == 0) continue;
                if (scaleA < 255) a = a * scaleA / 255;
                ctx.fill(cax + x * z, cay + y * z, cax + (x + 1) * z, cay + (y + 1) * z, (a << 24) | (c & 0xFFFFFF));
            }
        }
    }

    private void drawCanvas(DrawContext ctx, int mx, int my) {
        box(ctx, cvx0, cvy0, cvx1 - cvx0, cvy1 - cvy0, 0xFF101014, LINE);
        ctx.enableScissor(cvx0 + 1, cvy0 + 1, cvx1 - 1, cvy1 - 1);
        int z = zoom, W = dw * z, H = dh * z;
        ctx.fill(cax, cay, cax + W, cay + H, 0xFF1E1E24);
        for (int y = 0; y < dh; y++) {
            for (int x = 0; x < dw; x++) {
                if (((x + y) & 1) == 0) ctx.fill(cax + x * z, cay + y * z, cax + (x + 1) * z, cay + (y + 1) * z, 0xFF272730);
            }
        }
        if (mode == Mode.TEXTURE && onion && cur > 0) drawPixels(ctx, frames.get(cur - 1), 90);
        drawPixels(ctx, fr(), 255);

        if (mode == Mode.CROSSHAIR && showParts && parts != null && z >= 3) {
            int m = Math.max(2, z / 3);
            for (int i = 0; i < parts.length; i++) {
                if (parts[i] < 0 || (fr()[i] >>> 24) == 0) continue;
                int x = i % dw, y = i / dw;
                ctx.fill(cax + x * z, cay + y * z, cax + x * z + m, cay + y * z + m, partColor(parts[i]));
            }
        }
        if (grid && z >= 6) {
            for (int x = 0; x <= dw; x++) ctx.fill(cax + x * z, cay, cax + x * z + 1, cay + H, 0x26FFFFFF);
            for (int y = 0; y <= dh; y++) ctx.fill(cax, cay + y * z, cax + W, cay + y * z + 1, 0x26FFFFFF);
        }
        if (mode == Mode.SKIN && showGuide) drawGuide(ctx);
        if (mirrorX) ctx.fill(cax + W / 2, cay, cax + W / 2 + 1, cay + H, 0xA04C8DFF);
        if (mirrorY) ctx.fill(cax, cay + H / 2, cax + W, cay + H / 2 + 1, 0xA04C8DFF);
        if (mode == Mode.CURSOR) drawHotspotMarker(ctx);

        int hx = cellX(mx), hy = cellY(my);
        boolean inCv = mx >= cvx0 && mx < cvx1 && my >= cvy0 && my < cvy1 && modal == Modal.NONE;
        if (inCv && hx >= 0 && hy >= 0 && hx < dw && hy < dh) {
            int off = (brush - 1) / 2;
            int x1 = cax + (hx - off) * z, y1 = cay + (hy - off) * z, x2 = x1 + brush * z, y2 = y1 + brush * z;
            ctx.fill(x1, y1, x2, y1 + 1, 0xC0FFFFFF);
            ctx.fill(x1, y2 - 1, x2, y2, 0xC0FFFFFF);
            ctx.fill(x1, y1, x1 + 1, y2, 0xC0FFFFFF);
            ctx.fill(x2 - 1, y1, x2, y2, 0xC0FFFFFF);
        }
        ctx.disableScissor();
        String info = (inCv && hx >= 0 && hy >= 0 && hx < dw && hy < dh ? hx + ", " + hy + "   " : "") + dw + "×" + dh + "   ×" + zoom;
        ctx.drawText(textRenderer, info, cvx0 + 4, cvy1 - 11, 0xFF6E6E78, false);
    }

    private void drawHotspotMarker(DrawContext ctx) {
        int z = zoom;
        int cx = cax + hotX * z + z / 2;
        int cy = cay + hotY * z + z / 2;
        int r = Math.max(5, Math.min(14, z));
        // чёрная обводка, чтобы метка читалась на любом рисунке
        ctx.fill(cx - r, cy - 1, cx + r + 1, cy + 1, 0xFF000000);
        ctx.fill(cx - 1, cy - r, cx + 1, cy + r + 1, 0xFF000000);
        ctx.fill(cx - r, cy, cx + r, cy + 1, GOLD);
        ctx.fill(cx, cy - r, cx + 1, cy + r, GOLD);
        // рамка пикселя: видно, что метка не часть картинки
        int x1 = cax + hotX * z, y1 = cay + hotY * z;
        ctx.fill(x1, y1, x1 + z, y1 + 1, 0xFFFFC840);
        ctx.fill(x1, y1 + z - 1, x1 + z, y1 + z, 0xFFFFC840);
        ctx.fill(x1, y1, x1 + 1, y1 + z, 0xFFFFC840);
        ctx.fill(x1 + z - 1, y1, x1 + z, y1 + z, 0xFFFFC840);
    }

    private void drawGuide(DrawContext ctx) {
        int z = zoom;
        for (SkinTemplate.Region r : SkinTemplate.regions(slim)) {
            int x1 = cax + r.x() * z, y1 = cay + r.y() * z, x2 = x1 + r.w() * z, y2 = y1 + r.h() * z;
            int c = r.overlay() ? 0x90FFC840 : 0x80FFFFFF;
            ctx.fill(x1, y1, x2, y1 + 1, c);
            ctx.fill(x1, y2 - 1, x2, y2, c);
            ctx.fill(x1, y1, x1 + 1, y2, c);
            ctx.fill(x2 - 1, y1, x2, y2, c);
            if (r.front() && z >= 5 && textRenderer.getWidth(r.label()) < r.w() * z - 2) {
                ctx.drawText(textRenderer, r.label(), x1 + 2, y1 + 2, c | 0xFF000000, false);
            }
        }
    }

    // ---------------------------------------------------------------- правая панель

    private void drawRight(DrawContext ctx, int mx, int my, float delta) {
        Render2D.round(ctx, rx0, ry0, rx1 - rx0, ry1 - ry0, 0xFF111116);
        clipT = ry0;
        clipB = ry1;
        ctx.enableScissor(rx0, ry0, rx1, ry1);
        int x = rx0 + 5, w = rx1 - rx0 - 10;
        int startY = ry0 + 4 - (int) rightScroll;
        int y = drawColor(ctx, x, startY, w, mx, my, delta);
        switch (mode) {
            case SKIN -> y = drawSkinPanel(ctx, x, y, w, mx, my);
            case CROSSHAIR -> y = drawCrosshairPanel(ctx, x, y, w, mx, my, delta);
            case CURSOR -> y = drawCursorPanel(ctx, x, y, w, mx, my);
            case TEXTURE -> y = drawTexturePanel(ctx, x, y, w, mx, my, delta);
        }
        rightContentH = y - startY + 8;
        ctx.disableScissor();
        clipT = 0;
        clipB = 10000;
        double max = Math.max(0, rightContentH - (ry1 - ry0));
        rightScroll = Math.max(0, Math.min(rightScroll, max));
        if (max > 0) {
            int bh = Math.max(14, (int) ((ry1 - ry0) * (ry1 - ry0) / (double) rightContentH));
            int by = ry0 + (int) ((ry1 - ry0 - bh) * (rightScroll / max));
            ctx.fill(rx1 - 2, by, rx1 - 1, by + bh, 0x60FFFFFF);
        }
    }

    private int drawColor(DrawContext ctx, int x, int y, int w, int mx, int my, float delta) {
        svx = x;
        svy = y;
        svw = w;
        svh = 44;
        int step = 4;
        for (int cy = 0; cy < svh; cy += step) {
            for (int cx = 0; cx < svw; cx += step) {
                int rgb = MathHelper.hsvToRgb(hue, cx / (float) svw, 1f - cy / (float) svh) & 0xFFFFFF;
                ctx.fill(x + cx, y + cy, Math.min(x + cx + step, x + svw), Math.min(y + cy + step, y + svh), 0xFF000000 | rgb);
            }
        }
        int kx = x + Math.round(sat * (svw - 1)), ky = y + Math.round((1f - val) * (svh - 1));
        ctx.fill(kx - 2, ky - 2, kx + 3, ky + 3, 0xFFFFFFFF);
        ctx.fill(kx - 1, ky - 1, kx + 2, ky + 2, 0xFF000000 | (color & 0xFFFFFF));
        y += svh + 4;

        hux = x;
        huy = y;
        huw = w;
        huh = 8;
        for (int i = 0; i < w; i += 2) {
            ctx.fill(x + i, y, Math.min(x + i + 2, x + w), y + 8, 0xFF000000 | (MathHelper.hsvToRgb(i / (float) w, 1f, 1f) & 0xFFFFFF));
        }
        int hk = x + Math.round(hue * (w - 1));
        ctx.fill(hk - 1, y - 1, hk + 2, y + 9, 0xFFFFFFFF);
        y += 12;

        alx = x;
        aly = y;
        alw = w;
        alh = 8;
        for (int i = 0; i < w; i += 4) {
            ctx.fill(x + i, y, Math.min(x + i + 4, x + w), y + 8, ((i / 4) & 1) == 0 ? 0xFF3A3A44 : 0xFF2A2A32);
        }
        for (int i = 0; i < w; i += 2) {
            int a = Math.min(255, (int) (255f * i / w));
            ctx.fill(x + i, y, Math.min(x + i + 2, x + w), y + 8, (a << 24) | (color & 0xFFFFFF));
        }
        int ak = x + Math.round(alpha / 255f * (w - 1));
        ctx.fill(ak - 1, y - 1, ak + 2, y + 9, 0xFFFFFFFF);
        y += 12;

        ctx.fill(x, y, x + 14, y + 14, 0xFF3A3A44);
        ctx.fill(x + 1, y + 1, x + 13, y + 13, 0xFF22222A);
        ctx.fill(x + 1, y + 1, x + 13, y + 13, color);
        drawField(ctx, hexField, x + 18, y, w - 18, mx, my, delta, "RRGGBB");
        y += 18;

        int sw = 11, gap = 2, perRow = Math.max(1, (w + gap) / (sw + gap));
        int n = 0;
        for (int c : PALETTE) {
            int sx = x + (n % perRow) * (sw + gap), sy = y + (n / perRow) * (sw + gap);
            ctx.fill(sx, sy, sx + sw, sy + sw, 0xFF000000);
            ctx.fill(sx + 1, sy + 1, sx + sw - 1, sy + sw - 1, c);
            final int cc = c;
            addHit(sx, sy, sw, sw, () -> setColor(cc), null);
            n++;
        }
        y += ((n + perRow - 1) / perRow) * (sw + gap) + 2;
        if (!recent.isEmpty()) {
            ctx.drawText(textRenderer, "Недавние", x, y, Theme.TEXT_DIM, false);
            y += 10;
            n = 0;
            for (int c : recent) {
                int sx = x + (n % perRow) * (sw + gap), sy = y + (n / perRow) * (sw + gap);
                ctx.fill(sx, sy, sx + sw, sy + sw, 0xFF000000);
                ctx.fill(sx + 1, sy + 1, sx + sw - 1, sy + sw - 1, c);
                final int cc = c;
                addHit(sx, sy, sw, sw, () -> setColor(cc), null);
                n++;
            }
            y += ((n + perRow - 1) / perRow) * (sw + gap) + 2;
        }
        return y + 4;
    }

    private int drawSkinPanel(DrawContext ctx, int x, int y, int w, int mx, int my) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int hw = (w - 4) / 2;
        y = title(ctx, x, y, w, "Скин");
        button(ctx, x, y, hw, 14, "Классика", mx, my, !slim, () -> { slim = false; touch(); previewDirty = true; });
        button(ctx, x + hw + 4, y, hw, 14, "Тонкие руки", mx, my, slim, () -> { slim = true; touch(); previewDirty = true; });
        y += 18;
        button(ctx, x, y, hw, 14, "Шаблон Steve", mx, my, false, () -> loadTemplate(false));
        button(ctx, x + hw + 4, y, hw, 14, "Шаблон Alex", mx, my, false, () -> loadTemplate(true));
        y += 18;
        button(ctx, x, y, w, 14, "Правые → левые рука/нога", mx, my, false, this::mirrorLimbs);
        y += 18;
        button(ctx, x, y, w, 14, "Зоны скина (подсказка)", mx, my, showGuide, () -> showGuide = !showGuide);
        y += 20;

        int bh = 100;
        box(ctx, x, y, w, bh, 0x40000000, LINE);
        if (mc.player != null) {
            InventoryScreen.drawEntity(ctx, x + 1, y + 1, x + w - 1, y + bh - 1, 38, 0.0625f, mx, my, mc.player);
        } else {
            ctx.drawText(textRenderer, "Превью — в игре", x + 8, y + bh / 2 - 4, Theme.TEXT_DIM, false);
        }
        y += bh + 4;

        boolean active = SkinManager.isOn() && projectName().equals(SkinManager.activeName());
        button(ctx, x, y, w, 14, active ? "Скин надет ✓" : "Надеть скин (видно тебе)", mx, my, true, () -> {
            if (save(false) && SkinManager.apply(projectName())) say("Скин надет — его видно только тебе");
        });
        y += 18;
        if (SkinManager.isOn()) {
            button(ctx, x, y, w, 14, "Снять скин", mx, my, false, () -> { SkinManager.disable(); say("Скин снят"); });
            y += 18;
        }
        button(ctx, x, y, w, 14, "В ресурспак (Asset Editor)", mx, my, false, this::exportSkinToPack);
        y += 18;
        button(ctx, x, y, hw, 14, "Вкл. пак", mx, my, MakerPack.isEnabled(), this::enablePack);
        button(ctx, x + hw + 4, y, hw, 14, "Экспорт PNG", mx, my, false, this::exportPng);
        y += 20;
        return note(ctx, x, y, w, "Перетащи PNG в окно — он загрузится в холст. Старые скины 64×32 достраиваются сами.");
    }

    private void loadTemplate(boolean alex) {
        pushUndo();
        frames.set(0, gameSkin(alex).px.clone());
        slim = alex;
        markDirty();
        say(alex ? "Загружен шаблон Alex" : "Загружен шаблон Steve");
    }

    private void mirrorLimbs() {
        pushUndo();
        PixelImage t = new PixelImage(64, 64, frames.get(0));
        SkinTemplate.mirrorRightToLeft(t, slim);
        frames.set(0, t.px.clone());
        markDirty();
        say("Левая рука и нога скопированы с правых");
    }

    // ---------------------------------------------------------------- панель курсора

    private int drawCursorPanel(DrawContext ctx, int x, int y, int w, int mx, int my) {
        int hw = (w - 4) / 2;
        y = title(ctx, x, y, w, "Превью");
        int bs = 70;
        box(ctx, x, y, w, bs, PREVIEW_BG[previewBg], LINE);
        int cell = Math.max(1, Math.min(4, 62 / Math.max(1, dw)));
        int sz = dw * cell;
        int ox = x + (w - sz) / 2, oy = y + (bs - sz) / 2;
        PixelDraw.region(ctx, fr(), dw, 0, 0, dw, dw, ox, oy, cell);
        int hx = ox + hotX * cell + cell / 2, hy = oy + hotY * cell + cell / 2;
        ctx.fill(hx - 5, hy, hx + 6, hy + 1, 0xFF000000);
        ctx.fill(hx, hy - 5, hx + 1, hy + 6, 0xFF000000);
        ctx.fill(hx - 5, hy, hx + 6, hy + 1, GOLD);
        ctx.fill(hx, hy - 5, hx + 1, hy + 6, GOLD);
        y += bs + 4;
        button(ctx, x, y, hw, 14, "Фон превью", mx, my, false, () -> previewBg = (previewBg + 1) % PREVIEW_BG.length);
        button(ctx, x + hw + 4, y, hw, 14, "Точка: " + hotX + ", " + hotY, mx, my, tool == Tool.HOTSPOT,
                () -> tool = Tool.HOTSPOT);
        y += 18;
        button(ctx, x, y, w, 14, "Точка клика по центру", mx, my, false, () -> {
            pushUndo();
            hotX = dw / 2;
            hotY = dh / 2;
            markDirty();
        });
        y += 18;
        y = note(ctx, x, y, w, "Точка клика — золотой крестик. Она двигается инструментом «Точка клика» и не попадает ни в картинку, ни в PNG.");

        y = title(ctx, x, y, w, "Готовая форма");
        int n = 0;
        for (String[] p : CursorDef.PRESETS) {
            final String id = p[0];
            button(ctx, x + (n % 2) * (hw + 4), y, hw, 14, p[1], mx, my, false, () -> applyCursor(CursorDef.preset(id)));
            if (n % 2 == 1) y += 16;
            n++;
        }
        if (n % 2 == 1) y += 16;
        y += 4;

        y = title(ctx, x, y, w, "Вывод");
        button(ctx, x, y, w, 14, "Применить: модуль «Курсор»", mx, my, true, () -> {
            if (save(false)) {
                CursorEngine.setActive(projectName());
                CustomCursorModule.useMaker();
                say("Курсор включён: модуль «Курсор», стиль Maker");
            }
        });
        y += 18;
        button(ctx, x, y, w, 14, "Обычный системный курсор", mx, my, false, () -> {
            CustomCursorModule.useSystem();
            say("Курсор снова системный");
        });
        y += 18;
        button(ctx, x, y, w, 14, "Экспорт PNG (без точки)", mx, my, false, this::exportPng);
        y += 20;
        return note(ctx, x, y, w, "Перетащи PNG в окно, чтобы загрузить готовый курсор: он впишется в квадрат до 64×64, точку клика потом поправь крестиком.");
    }

    // ---------------------------------------------------------------- панель прицела

    private int drawCrosshairPanel(DrawContext ctx, int x, int y, int w, int mx, int my, float delta) {
        int hw = (w - 4) / 2;
        y = title(ctx, x, y, w, "Превью");
        int bs = 70;
        box(ctx, x, y, w, bs, PREVIEW_BG[previewBg], LINE);
        int sc = Math.max(1, Math.min(4, 62 / dw));
        float sz = dw * sc;
        Compat.push(ctx);
        Compat.translate(ctx, x + (w - sz) / 2f, y + (bs - sz) / 2f, 0f);
        Compat.scale(ctx, (float) sc, (float) sc, 1f);
        built.render(ctx, 0, 0, forced);
        Compat.pop(ctx);
        y += bs + 4;
        button(ctx, x, y, hw, 14, "Фон превью", mx, my, false, () -> previewBg = (previewBg + 1) % PREVIEW_BG.length);
        button(ctx, x + hw + 4, y, hw, 14, invert ? "Инверсия: да" : "Инверсия: нет", mx, my, invert, () -> { invert = !invert; touch(); syncDef(); });
        y += 18;
        y = note(ctx, x, y, w, "Инверсия — как у ванильного прицела: цвет меняется относительно фона.");

        y = title(ctx, x, y, w, "Форма");
        int n = 0;
        for (String[] p : CrosshairDef.PRESETS) {
            final String id = p[0];
            button(ctx, x + (n % 2) * (hw + 4), y, hw, 14, p[1], mx, my, false, () -> applyDef(CrosshairDef.preset(id)));
            if (n % 2 == 1) y += 16;
            n++;
        }
        if (n % 2 == 1) y += 16;
        button(ctx, x, y, w, 14, "Взять прицел из игры", mx, my, false, this::importGameCrosshair);
        y += 20;

        y = title(ctx, x, y, w, "Части (кисть красит выбранную)");
        button(ctx, x, y, w, 14, "Без части", mx, my, curPart == -1, () -> curPart = -1);
        y += 16;
        for (int i = 0; i < partNames.size(); i++) {
            final int idx = i;
            boolean sel = curPart == i;
            boolean hov = mx >= x && mx < x + w - 16 && my >= Math.max(y, clipT) && my < Math.min(y + 14, clipB);
            ctx.fill(x, y, x + w, y + 14, sel ? Theme.CARD_HI : Theme.CARD);
            if (sel) ctx.fill(x, y, x + 2, y + 14, Theme.ACCENT);
            ctx.fill(x + 5, y + 3, x + 13, y + 11, partColor(i));
            ctx.drawText(textRenderer, fit(partNames.get(i), w - 38), x + 17, y + 3, sel || hov ? Theme.TEXT : 0xFFB4B4BE, false);
            addHit(x, y, w - 16, 14, () -> { curPart = idx; tool = tool == Tool.ERASER ? Tool.PEN : tool; }, null);
            boolean xh = mx >= x + w - 14 && mx < x + w && my >= Math.max(y, clipT) && my < Math.min(y + 14, clipB);
            ctx.drawText(textRenderer, "×", x + w - 10, y + 3, xh ? RED : Theme.TEXT_DIM, false);
            addHit(x + w - 14, y, 14, 14, () -> removePart(idx), null);
            y += 16;
        }
        drawField(ctx, partField, x, y, w - 18, mx, my, delta, "новая часть");
        button(ctx, x + w - 16, y, 16, 14, "+", mx, my, false, this::addPart);
        y += 18;
        button(ctx, x, y, w, 14, "Авто: по сторонам", mx, my, false, this::autoSplit);
        y += 18;

        y = title(ctx, x, y, w, "Правила движка");
        y = note(ctx, x, y, w, "Когда сработало → какие части → что с ними сделать. Применяются сверху вниз.");
        for (int i = 0; i < rules.size(); i++) y = drawRule(ctx, x, y, w, i, mx, my);
        button(ctx, x, y, w, 14, "+ Правило", mx, my, false, () -> {
            touch();
            rules.add(new CrosshairDef.Rule("player", "tint", (1 << partNames.size()) - 1, 0xFFFF4040, 2));
        });
        y += 20;

        Set<String> used = new java.util.LinkedHashSet<>();
        for (CrosshairDef.Rule r : rules) if (!r.trigger.equals("module_color")) used.add(r.trigger);
        if (!used.isEmpty()) {
            y = title(ctx, x, y, w, "Проверка в превью");
            for (String t : used) {
                final String tid = t;
                button(ctx, x, y, w, 14, CrosshairEngine.triggerTitle(t), mx, my, forced.contains(t), () -> { if (!forced.remove(tid)) forced.add(tid); });
                y += 16;
            }
            y += 4;
        }

        y = title(ctx, x, y, w, "Вывод");
        button(ctx, x, y, w, 14, "Применить: модуль «Прицел»", mx, my, true, () -> {
            if (save(false)) {
                CrosshairEngine.setActive(projectName());
                CrosshairModule.useMaker();
                say("Прицел включён: модуль «Прицел», стиль Maker");
            }
        });
        y += 18;
        button(ctx, x, y, w, 14, "В ресурспак (ванильный прицел)", mx, my, false, this::exportCrosshairToPack);
        y += 18;
        button(ctx, x, y, hw, 14, "Вкл. пак", mx, my, MakerPack.isEnabled(), this::enablePack);
        button(ctx, x + hw + 4, y, hw, 14, "Экспорт PNG", mx, my, false, this::exportPng);
        y += 20;
        return note(ctx, x, y, w, "В пак уходит обычная картинка прицела 15×15 — игра сама инвертирует её, а модуль «Прицел» добавляет цвета и правила.");
    }

    private void importGameCrosshair() {
        byte[] b = MakerStore.gameTexture("gui/sprites/hud/crosshair.png");
        if (b == null) { say("Не нашёл прицел игры"); return; }
        try {
            applyDef(CrosshairDef.fromImage(PixelImage.fromPng(b)));
            say("Загружен текущий прицел игры");
        } catch (Exception e) {
            say("Не удалось прочитать прицел");
        }
    }

    private int drawRule(DrawContext ctx, int x, int y, int w, int i, int mx, int my) {
        CrosshairDef.Rule r = rules.get(i);
        int perRow = Math.max(1, (w - 8 + 2) / 15);
        int chips = partNames.size() + 1;
        int chipRows = (chips + perRow - 1) / perRow;
        int h = 6 + 16 + 16 + chipRows * 14 + 2;
        ctx.fill(x, y, x + w, y + h, 0xFF16161C);
        ctx.fill(x, y, x + 2, y + h, Theme.ACCENT);
        int ix = x + 5, iw = w - 8, cy = y + 4;

        final int ri = i;
        String tt = (i + 1) + ". " + CrosshairEngine.triggerTitle(r.trigger);
        button(ctx, ix, cy, iw - 16, 14, tt, mx, my, false, () -> cycleTrigger(ri, 1), () -> cycleTrigger(ri, -1));
        boolean xh = mx >= ix + iw - 14 && mx < ix + iw && my >= Math.max(cy, clipT) && my < Math.min(cy + 14, clipB);
        ctx.drawText(textRenderer, "×", ix + iw - 10, cy + 3, xh ? RED : Theme.TEXT_DIM, false);
        addHit(ix + iw - 14, cy, 14, 14, () -> { touch(); rules.remove(ri); }, null);
        cy += 16;

        int aw = iw / 2 - 2;
        button(ctx, ix, cy, aw, 14, CrosshairEngine.actionTitle(r.action), mx, my, false, () -> cycleAction(ri, 1), () -> cycleAction(ri, -1));
        int ex = ix + aw + 4, ew = iw - aw - 4;
        switch (r.action) {
            case "tint" -> {
                if (r.trigger.startsWith("module_")) {
                    ctx.drawText(textRenderer, fit("цвет модуля", ew), ex + 2, cy + 3, Theme.TEXT_DIM, false);
                } else {
                    ctx.fill(ex, cy, ex + ew, cy + 14, 0xFF3A3A44);
                    ctx.fill(ex + 1, cy + 1, ex + ew - 1, cy + 13, 0xFF000000 | (r.color & 0xFFFFFF));
                    ctx.drawText(textRenderer, fit("← кисть", ew - 2), ex + 3, cy + 3, 0xFF000000 | ~(r.color & 0xFFFFFF), false);
                    addHit(ex, cy, ew, 14, () -> { touch(); r.color = 0xFF000000 | (color & 0xFFFFFF); }, null);
                }
            }
            case "shift" -> {
                button(ctx, ex, cy, 14, 14, "−", mx, my, false, () -> { touch(); r.amount = Math.max(-8, r.amount - 1); });
                ctx.drawText(textRenderer, r.amount + " px", ex + 18, cy + 3, Theme.TEXT, false);
                button(ctx, ex + ew - 14, cy, 14, 14, "+", mx, my, false, () -> { touch(); r.amount = Math.min(8, r.amount + 1); });
            }
            case "alpha" -> {
                button(ctx, ex, cy, 14, 14, "−", mx, my, false, () -> { touch(); r.amount = Math.max(0, r.amount - 10); });
                ctx.drawText(textRenderer, r.amount + "%", ex + 18, cy + 3, Theme.TEXT, false);
                button(ctx, ex + ew - 14, cy, 14, 14, "+", mx, my, false, () -> { touch(); r.amount = Math.min(100, r.amount + 10); });
            }
            default -> { }
        }
        cy += 16;

        for (int p = 0; p < chips; p++) {
            int cx = ix + (p % perRow) * 15, cyy = cy + (p / perRow) * 14;
            if (p == partNames.size()) {
                boolean all = r.mask == (1 << partNames.size()) - 1 && !partNames.isEmpty();
                final int full = (1 << partNames.size()) - 1;
                button(ctx, cx, cyy, 13, 12, "∗", mx, my, all, () -> { touch(); r.mask = r.mask == full ? 0 : full; });
            } else {
                final int bit = 1 << p;
                boolean on = (r.mask & bit) != 0;
                ctx.fill(cx, cyy, cx + 13, cyy + 12, 0xFF3A3A44);
                ctx.fill(cx + 1, cyy + 1, cx + 12, cyy + 11, on ? partColor(p) : 0xFF1D1D23);
                ctx.drawText(textRenderer, String.valueOf(p + 1), cx + 4, cyy + 2, on ? 0xFF000000 : Theme.TEXT_DIM, false);
                addHit(cx, cyy, 13, 12, () -> { touch(); r.mask ^= bit; }, null);
            }
        }
        return y + h + 4;
    }

    private void cycleTrigger(int i, int dir) {
        touch();
        CrosshairDef.Rule r = rules.get(i);
        int idx = 0;
        for (int k = 0; k < CrosshairEngine.TRIGGERS.size(); k++) if (CrosshairEngine.TRIGGERS.get(k).id().equals(r.trigger)) idx = k;
        idx = Math.floorMod(idx + dir, CrosshairEngine.TRIGGERS.size());
        r.trigger = CrosshairEngine.TRIGGERS.get(idx).id();
    }

    private void cycleAction(int i, int dir) {
        touch();
        CrosshairDef.Rule r = rules.get(i);
        int idx = 0;
        for (int k = 0; k < CrosshairEngine.ACTIONS.length; k++) if (CrosshairEngine.ACTIONS[k].equals(r.action)) idx = k;
        r.action = CrosshairEngine.ACTIONS[Math.floorMod(idx + dir, CrosshairEngine.ACTIONS.length)];
    }

    // ---------------------------------------------------------------- панель текстуры

    private int drawTexturePanel(DrawContext ctx, int x, int y, int w, int mx, int my, float delta) {
        int hw = (w - 4) / 2;
        y = title(ctx, x, y, w, "Текстура");
        ctx.drawText(textRenderer, "Путь в ресурспаке (textures/…)", x, y, Theme.TEXT_DIM, false);
        y += 11;
        drawField(ctx, targetField, x, y, w, mx, my, delta, "item/diamond_sword.png");
        y += 18;
        button(ctx, x, y, hw, 14, "Выбрать…", mx, my, false, this::openPick);
        button(ctx, x + hw + 4, y, hw, 14, "Оригинал", mx, my, false, this::loadOriginal);
        y += 20;
        ctx.drawText(textRenderer, "Новый пустой холст", x, y, Theme.TEXT_DIM, false);
        y += 11;
        int qw = (w - 9) / 4;
        int[] sizes = {16, 32, 64, 128};
        for (int i = 0; i < 4; i++) {
            final int s = sizes[i];
            button(ctx, x + i * (qw + 3), y, qw, 14, String.valueOf(s), mx, my, false, () -> newDoc(s));
        }
        y += 22;

        y = title(ctx, x, y, w, "Анимация");
        ctx.drawText(textRenderer, "Кадр " + (cur + 1) + " из " + frames.size(), x, y, Theme.TEXT, false);
        y += 12;
        button(ctx, x, y, hw, 14, "+ Пустой", mx, my, false, () -> { pushUndo(); frames.add(cur + 1, new int[dw * dh]); cur++; markDirty(); });
        button(ctx, x + hw + 4, y, hw, 14, "Дубль", mx, my, false, () -> { pushUndo(); frames.add(cur + 1, fr().clone()); cur++; markDirty(); });
        y += 16;
        int tw = (w - 8) / 3;
        button(ctx, x, y, tw, 14, "◀", mx, my, false, () -> { if (cur > 0) { pushUndo(); java.util.Collections.swap(frames, cur, cur - 1); cur--; markDirty(); } });
        button(ctx, x + tw + 4, y, tw, 14, "▶", mx, my, false, () -> { if (cur < frames.size() - 1) { pushUndo(); java.util.Collections.swap(frames, cur, cur + 1); cur++; markDirty(); } });
        button(ctx, x + 2 * (tw + 4), y, tw, 14, "Удалить", mx, my, false, () -> {
            if (frames.size() > 1) { pushUndo(); frames.remove(cur); cur = Math.min(cur, frames.size() - 1); markDirty(); }
        });
        y += 18;
        button(ctx, x, y, 16, 14, "−", mx, my, false, () -> { touch(); frameTime = Math.max(1, frameTime - 1); });
        ctx.drawText(textRenderer, fit(frameTime + " тик. на кадр", w - 40), x + 22, y + 3, Theme.TEXT, false);
        button(ctx, x + w - 16, y, 16, 14, "+", mx, my, false, () -> { touch(); frameTime = Math.min(200, frameTime + 1); });
        y += 18;
        button(ctx, x, y, hw, 14, "Плавно", mx, my, interpolate, () -> { touch(); interpolate = !interpolate; });
        button(ctx, x + hw + 4, y, hw, 14, "Калька", mx, my, onion, () -> onion = !onion);
        y += 20;
        if (frames.size() > 1) {
            int idx = (int) ((System.currentTimeMillis() / (50L * frameTime)) % frames.size());
            int bs = 56;
            box(ctx, x + (w - bs) / 2, y, bs, bs, 0xFF1E1E24, LINE);
            PixelDraw.thumb(ctx, frames.get(idx), dw, dh, x + (w - bs) / 2 + 2, y + 2, bs - 4);
            y += bs + 4;
            ctx.drawText(textRenderer, "Так будет играть анимация", x, y, Theme.TEXT_DIM, false);
            y += 12;
        }

        y = title(ctx, x, y, w, "Вывод");
        button(ctx, x, y, w, 14, "В пак → Asset Editor", mx, my, true, () -> { save(false); exportTextureToPack(); });
        y += 18;
        button(ctx, x, y, w, 14, "В пак и включить в игре", mx, my, false, () -> {
            save(false);
            exportTextureToPack();
            if (MakerPack.checkRel(target) == null) enablePack();
        });
        y += 18;
        button(ctx, x, y, hw, 14, "Вкл. пак", mx, my, MakerPack.isEnabled(), this::enablePack);
        button(ctx, x + hw + 4, y, hw, 14, "Экспорт PNG", mx, my, false, this::exportPng);
        y += 20;
        return note(ctx, x, y, w, "После записи текстура появляется в Asset Editor: в своей коллекции или в «Maker». Перетащи PNG в окно, чтобы загрузить свою картинку (высокая лента = анимация).");
    }

    // ---------------------------------------------------------------- нижняя часть

    private void drawBottom(DrawContext ctx, int mx, int my) {
        if (mode == Mode.TEXTURE) {
            box(ctx, cvx0, stripY0, cvx1 - cvx0, stripY1 - stripY0, 0xFF111116, LINE);
            ctx.enableScissor(cvx0 + 1, stripY0 + 1, cvx1 - 1, stripY1 - 1);
            int tsz = Math.min(36, stripY1 - stripY0 - 8);
            int x = cvx0 + 4 - (int) stripScroll;
            int y = stripY0 + 4;
            for (int i = 0; i < frames.size(); i++) {
                final int fi = i;
                boolean sel = i == cur;
                box(ctx, x, y, tsz, tsz, 0xFF1E1E24, sel ? Theme.ACCENT : LINE);
                PixelDraw.thumb(ctx, frames.get(i), dw, dh, x + 2, y + 2, tsz - 4);
                ctx.drawText(textRenderer, String.valueOf(i + 1), x + 3, y + 2, sel ? Theme.TEXT : 0xFF8A8A94, true);
                int hx0 = Math.max(x, cvx0), hx1 = Math.min(x + tsz, cvx1);
                if (hx1 > hx0) hits.add(new Hit(hx0, y, hx1 - hx0, tsz, () -> cur = fi, null));
                x += tsz + 4;
            }
            ctx.disableScissor();
            int total = frames.size() * (tsz + 4) + 8;
            stripScroll = Math.max(0, Math.min(stripScroll, Math.max(0, total - (cvx1 - cvx0))));
        }
        int y = py0 + ph - 14;
        boolean live = System.currentTimeMillis() < statusUntil;
        String text = live ? status : hint();
        ctx.drawText(textRenderer, fit(text, pw - 16), px0 + 8, y, live ? GOLD : 0xFF6E6E78, false);
    }

    private String hint() {
        return switch (tool) {
            case PEN -> "Кисть: ЛКМ рисует, ПКМ стирает. Колесо — масштаб, средняя кнопка — двигать холст.";
            case ERASER -> "Ластик: стирает пиксели.";
            case FILL -> "Заливка: ЛКМ заливает область цветом, ПКМ — очищает область.";
            case PICK -> "Пипетка: берёт цвет пикселя.";
            case LINE -> "Линия: потяни от точки до точки.";
            case RECT -> "Рамка: потяни по диагонали.";
            case PART -> "Часть: ЛКМ назначает выбранную часть пикселям, ПКМ — всей связной фигуре.";
            case HOTSPOT -> "Точка клика: кликни или потяни по холсту — там будет кончик курсора. На рисунок не влияет.";
        };
    }

    // ---------------------------------------------------------------- выбор текстуры

    private void openPick() {
        modal = Modal.PICK;
        pickQuery = null;
        pickScroll = 0;
        searchField.setText("");
        setFocused(searchField);
    }

    private Object pickSnapRef;

    private void drawPickModal(DrawContext ctx, int mx, int my, float delta) {
        int w = Math.min(340, width - 40), h = Math.min(250, height - 40);
        int x = (width - w) / 2, y = (height - h) / 2;
        Render2D.round(ctx, x, y, w, h, Theme.bg());
        ctx.drawText(textRenderer, "Выбери текстуру для замены", x + 10, y + 8, Theme.TEXT, true);
        drawField(ctx, searchField, x + 10, y + 22, w - 20, mx, my, delta, "поиск, например: sword");

        AssetLib.Snapshot snap = AssetLib.snapshot();
        String q = searchField.getText().trim().toLowerCase(Locale.ROOT);
        if (!q.equals(pickQuery) || pickSnapRef != snap) {
            List<Pick> l = new ArrayList<>();
            outer:
            for (AssetLib.Collection c : AssetLib.COLLECTIONS) {
                for (String rel : snap.items(c.id())) {
                    if (!q.isEmpty() && !rel.contains(q)) continue;
                    l.add(new Pick(c.title(), rel));
                    if (l.size() >= 500) break outer;
                }
            }
            pickList = l;
            pickQuery = q;
            pickSnapRef = snap;
        }
        int ly0 = y + 42, ly1 = y + h - 30, rowH = 12;
        box(ctx, x + 8, ly0 - 2, w - 16, ly1 - ly0 + 4, 0xFF111116, LINE);
        if (pickList.isEmpty()) {
            ctx.drawText(textRenderer, AssetLib.scannedOnce() ? "Ничего не найдено — можно вписать путь вручную" : "Сканирую ресурсы…",
                    x + 14, ly0 + 4, Theme.TEXT_DIM, false);
        }
        clipT = ly0;
        clipB = ly1;
        ctx.enableScissor(x + 9, ly0, x + w - 9, ly1);
        int top = ly0 - (int) pickScroll;
        for (int i = 0; i < pickList.size(); i++) {
            int ry = top + i * rowH;
            if (ry + rowH < ly0 || ry > ly1) continue;
            Pick p = pickList.get(i);
            boolean hov = mx >= x + 9 && mx < x + w - 9 && my >= Math.max(ry, ly0) && my < Math.min(ry + rowH, ly1);
            if (hov) ctx.fill(x + 9, ry, x + w - 9, ry + rowH, Theme.CARD_HI);
            int cw = textRenderer.getWidth(p.coll());
            ctx.drawText(textRenderer, fit(p.rel(), w - 40 - cw), x + 14, ry + 2, hov ? Theme.TEXT : 0xFFB4B4BE, false);
            ctx.drawText(textRenderer, p.coll(), x + w - 14 - cw, ry + 2, 0xFF6E6E78, false);
            final String rel = p.rel();
            addHit(x + 9, ry, w - 18, rowH, () -> {
                target = rel;
                targetField.setText(rel);
                modal = Modal.NONE;
                setFocused(null);
                loadOriginal();
            }, null);
        }
        ctx.disableScissor();
        clipT = 0;
        clipB = 10000;
        double max = Math.max(0, pickList.size() * rowH - (ly1 - ly0));
        pickScroll = Math.max(0, Math.min(pickScroll, max));
        button(ctx, x + w - 10 - 70, y + h - 22, 70, 14, "Закрыть", mx, my, false, () -> { modal = Modal.NONE; setFocused(null); });
    }

    // ================================================================ ввод

    private static double clamp01(double v) { return v < 0 ? 0 : Math.min(v, 1); }

    private void colorDrag(double mx, double my) {
        switch (drag) {
            case SV -> {
                sat = (float) clamp01((mx - svx) / Math.max(1, svw - 1));
                val = 1f - (float) clamp01((my - svy) / Math.max(1, svh - 1));
                colorFromHsv();
            }
            case HUE -> {
                hue = (float) clamp01((mx - hux) / Math.max(1, huw - 1));
                colorFromHsv();
            }
            case ALPHA -> {
                alpha = (int) Math.round(255 * clamp01((mx - alx) / Math.max(1, alw - 1)));
                colorFromHsv();
            }
            default -> { }
        }
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean clickHits(double mx, double my, int button) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (!h.in(mx, my)) continue;
            Runnable r = button == 0 ? h.left() : button == 1 ? h.right() : null;
            if (r == null) continue;
            r.run();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (modal == Modal.PICK) {
            if (searchField.isMouseOver(mx, my)) {
                setFocused(searchField);
                Compat.widgetClick(searchField, mx, my, button);
                return true;
            }
            clickHits(mx, my, button);
            return true;
        }
        for (TextFieldWidget f : visibleFields) {
            if (f != nameField && !in(mx, my, rx0, ry0, rx1 - rx0, ry1 - ry0)) continue;
            if (f.isMouseOver(mx, my)) {
                setFocused(f);
                Compat.widgetClick(f, mx, my, button);
                return true;
            }
        }
        if (button == 0 && in(mx, my, rx0, ry0, rx1 - rx0, ry1 - ry0)) {
            if (in(mx, my, svx, svy, svw, svh)) { drag = Drag.SV; setFocused(null); colorDrag(mx, my); return true; }
            if (in(mx, my, hux, huy, huw, huh + 2)) { drag = Drag.HUE; setFocused(null); colorDrag(mx, my); return true; }
            if (in(mx, my, alx, aly, alw, alh + 2)) { drag = Drag.ALPHA; setFocused(null); colorDrag(mx, my); return true; }
        }
        if (clickHits(mx, my, button)) {
            if (getFocused() != null && !(getFocused() instanceof TextFieldWidget)) setFocused(null);
            return true;
        }
        if (in(mx, my, cvx0, cvy0, cvx1 - cvx0, cvy1 - cvy0)) {
            setFocused(null);
            if (button == 2) { drag = Drag.PAN; return true; }
            if (button == 0 || button == 1) {
                canvasPress(cellX(mx), cellY(my), button);
                return true;
            }
        }
        if (getFocused() != null) setFocused(null);
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        switch (drag) {
            case CANVAS, HOTSPOT -> canvasDrag(cellX(mx), cellY(my));
            case PAN -> { panX += dx; panY += dy; }
            case SV, HUE, ALPHA -> colorDrag(mx, my);
            default -> { return false; }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (drag == Drag.CANVAS) canvasRelease();
        else drag = Drag.NONE;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (modal == Modal.PICK) { pickScroll -= vertical * 24; return true; }
        if (in(mx, my, cvx0, cvy0, cvx1 - cvx0, cvy1 - cvy0)) {
            int step = zoom >= 8 ? 2 : 1;
            zoom = Math.max(1, Math.min(64, zoom + (vertical > 0 ? step : -step)));
        } else if (mode == Mode.TEXTURE && in(mx, my, cvx0, stripY0, cvx1 - cvx0, stripY1 - stripY0)) {
            stripScroll -= vertical * 30;
        } else if (in(mx, my, rx0, ry0, rx1 - rx0, ry1 - ry0)) {
            rightScroll -= vertical * 20;
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (modal != Modal.NONE) { modal = Modal.NONE; setFocused(null); }
            else if (getFocused() != null) setFocused(null);
            else back();
            return true;
        }
        if (getFocused() instanceof TextFieldWidget f) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                if (f == partField) addPart();
                else if (f == targetField) loadOriginal();
                setFocused(null);
                return true;
            }
            Compat.widgetKey(f, key, scan, mods);
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_Z) { if (shift) doRedo(); else doUndo(); return true; }
        if (ctrl && key == GLFW.GLFW_KEY_Y) { doRedo(); return true; }
        if (ctrl && key == GLFW.GLFW_KEY_S) { save(true); return true; }
        switch (key) {
            case GLFW.GLFW_KEY_B -> tool = Tool.PEN;
            case GLFW.GLFW_KEY_E -> tool = Tool.ERASER;
            case GLFW.GLFW_KEY_G -> tool = Tool.FILL;
            case GLFW.GLFW_KEY_I -> tool = Tool.PICK;
            case GLFW.GLFW_KEY_L -> tool = Tool.LINE;
            case GLFW.GLFW_KEY_R -> tool = Tool.RECT;
            case GLFW.GLFW_KEY_P -> { if (mode == Mode.CROSSHAIR) tool = Tool.PART; }
            case GLFW.GLFW_KEY_K -> { if (mode == Mode.CURSOR) tool = Tool.HOTSPOT; }
            case GLFW.GLFW_KEY_M -> mirrorX = !mirrorX;
            case GLFW.GLFW_KEY_H -> grid = !grid;
            default -> { }
        }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (getFocused() instanceof TextFieldWidget f) return Compat.widgetChar(f, chr, mods);
        return false;
    }
}
