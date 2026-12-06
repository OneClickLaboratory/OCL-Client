package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.util.AssetLib;
import dev.ocl.client.util.AssetLib.Collection;
import dev.ocl.client.util.AssetLib.Source;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.PackFolders;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import dev.ocl.client.util.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Asset Editor — смешивание текстур из разных ресурспаков.
 * Слева коллекции (мечи, броня, еда…), в центре стили каждой коллекции (Default, Vanilla, твои паки),
 * справа инспектор и темы. Выбранные стили собираются в новый пак кнопкой «Сохранить как пак».
 * Управление: ЛКМ — выбрать стиль, ПКМ — увеличить, F — в избранное, / — поиск.
 */
public class AssetEditorScreen extends OclScreen {
    // ---- общее состояние на сессию ----
    private static final Map<String, String> SELECTION = new LinkedHashMap<>();
    private static final Set<String> FAVS = new LinkedHashSet<>();
    private static boolean favsLoaded;
    private static boolean appliedLoaded;

    // ---- размеры ----
    private static final int TOP = 26, BOT = 26, SIDE = 112, ROW = 13;
    private static final int TILE_W = 52, TILE_H = 56, GAP = 6, ICON = 32, HEAD = 15, IROW = 22;

    // ---- цвета ----
    private static final int LINE = 0xFF26262E;
    private static final int TILE_BG = 0xFF17171C;
    private static final int GOLD = 0xFFFFC840;
    private static final int RED = 0xFFFF6060;

    private enum Modal { NONE, SAVE, PRESETS, ZOOM, ITEM }
    private enum RightTab { INSPECTOR, THEMES }

    private record Hit(int x, int y, int w, int h, Runnable left, Runnable right) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Tile(Collection c, Source s) {}

    private record Row(String label, String right, boolean selected, boolean changed, Runnable action, Collection coll) {
        Row(String label, String right, boolean selected, boolean changed, Runnable action) {
            this(label, right, selected, changed, action, null);
        }
    }

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private Map<String, LinkedHashMap<String, String>> presets;

    private String filterCid;
    private boolean favTab;
    private RightTab rtab = RightTab.INSPECTOR;
    private Modal modal = Modal.NONE;
    private Tile hovered;
    private Tile zoomed;
    private Collection itemColl;
    private String itemRel;
    private double itemScroll;

    private double gridScroll, sideScroll, rightScroll, presetScroll;
    private EditBox search, nameField;
    private boolean applyAfterSave = true;
    private boolean saving;
    private long swallowAt;
    private String status = "";
    private long statusUntil;

    // раскладка последнего кадра (нужна обработчикам ввода)
    private int px, py, pw, ph;
    private int[] sideRect = new int[4], gridRect = new int[4], rightRect = new int[4];
    private int gridContentH, sideContentH, rightContentH;

    public AssetEditorScreen(Screen parent) {
        super(Component.literal("Asset Editor"));
        this.parent = parent;
        if (!favsLoaded) {
            favsLoaded = true;
            List<String> l = DataStore.load("asset_favs.json", new TypeToken<ArrayList<String>>() {}.getType(), new ArrayList<String>());
            FAVS.addAll(l);
        }
        if (!appliedLoaded) {
            appliedLoaded = true;
            Map<String, String> last = DataStore.load("asset_applied.json",
                    new TypeToken<LinkedHashMap<String, String>>() {}.getType(), new LinkedHashMap<String, String>());
            SELECTION.putAll(last);
        }
        presets = DataStore.load("asset_presets.json",
                new TypeToken<LinkedHashMap<String, LinkedHashMap<String, String>>>() {}.getType(),
                new LinkedHashMap<String, LinkedHashMap<String, String>>());
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        String oldSearch = search == null ? "" : search.getValue();
        String oldName = nameField == null ? "OCL Mix" : nameField.getValue();
        search = new EditBox(font, 0, 0, 120, 10, Component.literal(""));
        search.setBordered(false);
        search.setMaxLength(40);
        search.setValue(oldSearch);
        search.setResponder(s -> gridScroll = 0);
        nameField = new EditBox(font, 0, 0, 200, 10, Component.literal(""));
        nameField.setBordered(false);
        nameField.setMaxLength(40);
        nameField.setValue(oldName);
        AssetLib.rescan();
    }

    @Override
    public void removed() {
        AssetLib.clearCache();
    }

    @Override
    public void onClose() {
        if (minecraft != null) Mc26.setScreen(parent);
    }

    // ================================================================ данные

    private String chosenKey(Collection c) { return SELECTION.getOrDefault(c.id(), Source.KEY_DEFAULT); }

    // ---- отдельные предметы ----

    private static final String IP = AssetLib.ITEM_PREFIX;

    /** diamond_sword.png -> «Diamond Sword». */
    private static String itemName(String rel) {
        String n = rel.substring(rel.lastIndexOf('/') + 1);
        if (n.endsWith(".png")) n = n.substring(0, n.length() - 4);
        StringBuilder sb = new StringBuilder();
        for (String part : n.split("_")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    /** Папка текстуры, если она не item/ и не block/ (чтобы различать, например, броню на теле и иконку). */
    private static String itemFolder(String rel) {
        int i = rel.lastIndexOf('/');
        if (i < 0) return "";
        String dir = rel.substring(0, i);
        if (dir.equals("item") || dir.equals("block")) return "";
        return dir.substring(dir.lastIndexOf('/') + 1);
    }

    private String effectiveKey(Collection c, String rel) {
        String k = SELECTION.get(IP + rel);
        return k != null ? k : chosenKey(c);
    }

    /** Откуда сейчас берётся предмет; если выбранный пак его не содержит — остаётся Default. */
    private Source effectiveSource(AssetLib.Snapshot snap, Collection c, String rel) {
        Source s = snap.find(effectiveKey(c, rel));
        if (s == null || !s.hasFile(c.id(), rel)) s = snap.dflt();
        return s;
    }

    private void selectItem(Collection c, String rel, Source s) {
        if (s.key.equals(chosenKey(c))) SELECTION.remove(IP + rel);
        else SELECTION.put(IP + rel, s.key);
    }

    private void resetCollection(Collection c) {
        SELECTION.remove(c.id());
        SELECTION.keySet().removeIf(k -> k.startsWith(IP) && c.id().equals(AssetLib.collectionOf(k.substring(IP.length()))));
    }

    private List<String> itemsFor(AssetLib.Snapshot snap) {
        if (filterCid == null || favTab) return List.of();
        Collection c = AssetLib.byId(filterCid);
        if (c == null) return List.of();
        List<String> all = snap.items(c.id());
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty() || c.title().toLowerCase(Locale.ROOT).contains(q)) return all;
        List<String> r = new ArrayList<>();
        for (String rel : all) if (itemName(rel).toLowerCase(Locale.ROOT).contains(q) || rel.contains(q)) r.add(rel);
        return r;
    }

    private void openItem(Collection c, String rel) {
        itemColl = c;
        itemRel = rel;
        itemScroll = 0;
        setFocused(null);
        modal = Modal.ITEM;
    }

    private static String word(int n, String one, String few, String many) {
        int m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return one;
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return few;
        return many;
    }

    /** «3 коллекции + 5 предметов» для выбранного. */
    private String countText(Map<String, String> sel) {
        int n = 0, m = 0;
        for (String k : sel.keySet()) {
            if (k.startsWith(IP)) m++;
            else if (AssetLib.byId(k) != null) n++;
        }
        List<String> parts = new ArrayList<>();
        if (n > 0) parts.add(n + " " + collWord(n));
        if (m > 0) parts.add(m + " " + word(m, "предмет", "предмета", "предметов"));
        return String.join(" + ", parts);
    }

    private String favKey(Collection c, Source s) { return c.id() + "|" + s.key; }

    private void select(Collection c, Source s) {
        if (s.kind == AssetLib.Kind.DEFAULT || s.key.equals(SELECTION.get(c.id()))) SELECTION.remove(c.id());
        else SELECTION.put(c.id(), s.key);
    }

    private void applyTheme(Source s) {
        int n = 0;
        for (Collection c : AssetLib.COLLECTIONS) {
            if (!s.has(c.id())) continue;
            SELECTION.put(c.id(), s.key);
            n++;
        }
        say("Тема «" + s.name + "»: " + n + " коллекций");
    }

    private void toggleFav(Tile t) {
        String k = favKey(t.c(), t.s());
        if (!FAVS.remove(k)) FAVS.add(k);
        DataStore.save("asset_favs.json", new ArrayList<>(FAVS));
    }

    private int favCount(AssetLib.Snapshot snap) {
        int n = 0;
        for (Collection c : AssetLib.COLLECTIONS) {
            for (Source s : snap.styles(c.id())) if (FAVS.contains(favKey(c, s))) n++;
        }
        return n;
    }

    private List<Source> visibleStyles(AssetLib.Snapshot snap, Collection c) {
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        boolean collMatch = !q.isEmpty() && c.title().toLowerCase(Locale.ROOT).contains(q);
        List<Source> r = new ArrayList<>();
        for (Source s : snap.styles(c.id())) {
            if (favTab && !FAVS.contains(favKey(c, s))) continue;
            if (!q.isEmpty() && !collMatch && !s.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            r.add(s);
        }
        return r;
    }

    private void say(String text) {
        status = text;
        statusUntil = System.currentTimeMillis() + 3500;
    }

    // ================================================================ сохранение / пресеты

    private void doSave() {
        if (saving) return;
        if (SELECTION.isEmpty()) { say("Сначала выбери стили"); return; }
        String name = nameField.getValue().trim();
        if (name.isEmpty()) name = "OCL Mix";
        final String fname = name;
        final Map<String, String> sel = new LinkedHashMap<>(SELECTION);
        final AssetLib.Snapshot snap = AssetLib.snapshot();
        final boolean apply = applyAfterSave;
        saving = true;
        modal = Modal.NONE;
        setFocused(null);
        say("Собираю пак…");
        Thread th = new Thread(() -> {
            try {
                Path out = AssetLib.build(fname, sel, snap);
                Minecraft.getInstance().execute(() -> {
                    saving = false;
                    AssetLib.clearCache();
                    String msg = "Пак создан: " + out.getFileName();
                    if (apply) {
                        PackFolders.apply(List.of(out), false);
                        msg += " (включён)";
                    }
                    say(msg);
                    Toasts.push(msg);
                    AssetLib.rescan();
                });
            } catch (Exception e) {
                e.printStackTrace();
                Minecraft.getInstance().execute(() -> {
                    saving = false;
                    say("Не удалось создать пак: " + e.getMessage());
                });
            }
        }, "OCL-AssetBuild");
        th.setDaemon(true);
        th.start();
    }

    /** «Применить»: пересобрать служебный пак из выбранных стилей, включить его и перезагрузить ресурсы. */
    private void doApply() {
        if (saving) return;
        final Map<String, String> sel = new LinkedHashMap<>(SELECTION);
        final AssetLib.Snapshot snap = AssetLib.snapshot();
        saving = true;
        say("Применяю…");
        Thread th = new Thread(() -> {
            try {
                Path out = AssetLib.buildLive(sel, snap);
                Minecraft.getInstance().execute(() -> {
                    saving = false;
                    DataStore.save("asset_applied.json", sel);
                    enableLive(out != null);
                    say(out != null ? "Применено: " + countText(sel) : "Все стили сброшены на Default");
                });
            } catch (Exception e) {
                e.printStackTrace();
                Minecraft.getInstance().execute(() -> {
                    saving = false;
                    say("Не удалось применить: " + e.getMessage());
                });
            }
        }, "OCL-AssetApply");
        th.setDaemon(true);
        th.start();
    }

    private void enableLive(boolean on) {
        Minecraft mc = Minecraft.getInstance();
        PackRepository rpm = mc.getResourcePackRepository();
        rpm.reload();
        String id = "file/" + AssetLib.LIVE_NAME;
        List<String> before = new ArrayList<>(rpm.getSelectedIds());
        List<String> enabled = new ArrayList<>(before);
        enabled.remove(id);
        if (on && rpm.getAvailableIds().contains(id)) enabled.add(id);   // в конец списка = наверх по приоритету
        rpm.setSelected(enabled);
        mc.options.updateResourcePacks(rpm);
        // если набор включённых паков не изменился, ресурсы сами не перезагрузятся
        if (enabled.equals(before)) mc.reloadResourcePacks();
        AssetLib.clearCache();
    }

    private void savePreset() {
        String n = nameField.getValue().trim();
        if (n.isEmpty()) { say("Введи название пресета"); return; }
        if (SELECTION.isEmpty()) { say("Нечего сохранять — стили не выбраны"); return; }
        presets.put(n, new LinkedHashMap<>(SELECTION));
        DataStore.save("asset_presets.json", presets);
        say("Пресет сохранён: " + n);
    }

    private void loadPreset(String n) {
        Map<String, String> m = presets.get(n);
        if (m == null) return;
        AssetLib.Snapshot snap = AssetLib.snapshot();
        SELECTION.clear();
        for (Map.Entry<String, String> e : m.entrySet()) {
            boolean known = e.getKey().startsWith(IP) || AssetLib.byId(e.getKey()) != null;
            if (known && snap.find(e.getValue()) != null) SELECTION.put(e.getKey(), e.getValue());
        }
        modal = Modal.NONE;
        say("Пресет загружен: " + n);
    }

    private void deletePreset(String n) {
        presets.remove(n);
        DataStore.save("asset_presets.json", presets);
    }

    private void openModal(Modal m) {
        modal = m;
        if (m == Modal.SAVE || m == Modal.PRESETS) {
            if (nameField.getValue().isBlank()) nameField.setValue(m == Modal.SAVE ? "OCL Mix" : "");
            setFocused(nameField);
        }
    }

    private void openPacksFolder() {
        try {
            Mc26.openUri(PackFolders.root().toUri());
        } catch (Throwable t) {
            say("Не удалось открыть папку");
        }
    }

    // ================================================================ отрисовка

    private void hit(int x, int y, int w, int h, Runnable left) { hits.add(new Hit(x, y, w, h, left, null)); }

    private void hitClip(int x, int y, int w, int h, int top, int bottom, Runnable left, Runnable right) {
        int y0 = Math.max(y, top), y1 = Math.min(y + h, bottom);
        if (y1 <= y0) return;
        hits.add(new Hit(x, y0, w, y1 - y0, left, right));
    }

    private void box(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int fill, int border) {
        ctx.fill(x, y, x + w, y + h, border);
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void button(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String label, int mx, int my,
                        boolean enabled, boolean accent, Runnable action) {
        boolean hov = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = !enabled ? Theme.CARD : accent ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? Theme.CARD_HI : Theme.CARD;
        ctx.fill(x, y, x + w, y + h, bg);
        int tc = enabled ? Theme.TEXT : Theme.TEXT_DIM;
        ctx.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2 + 1, tc, false);
        if (enabled) hit(x, y, w, h, action);
    }

    private String fit(String s, int w) {
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 4) + "…";
    }

    /** Рисует текстуру в квадрат size×size с сохранением пропорций (длинные ленты анимации — только первый кадр). */
    private void drawTex(GuiGraphicsExtractor ctx, AssetLib.Tex t, int x, int y, int size) {
        int rw = t.w(), rh = t.h();
        if (rw <= 0 || rh <= 0) return;
        if (rh > rw && rh % rw == 0) rh = rw;
        float s = (float) size / Math.max(rw, rh);
        float ox = x + (size - rw * s) / 2f, oy = y + (size - rh * s) / 2f;
        Compat.push(ctx);
        Compat.translate(ctx, ox, oy, 0f);
        Compat.scale(ctx, s, s, 1f);
        Compat.tex(ctx, t.id(), 0, 0, 0f, 0f, rw, rh, t.w(), t.h(), 0xFFFFFFFF);
        Compat.pop(ctx);
    }

    private void drawPreview(GuiGraphicsExtractor ctx, Collection c, Source s, int x, int y, int size) {
        String rel = AssetLib.previewRel(c, s);
        AssetLib.Tex t = rel == null ? null : AssetLib.tex(s, rel);
        if (t != null) drawTex(ctx, t, x, y, size);
        else ctx.centeredText(font, "·", x + size / 2, y + size / 2 - 4, Theme.TEXT_DIM);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int rawMx, int rawMy, float delta) {
        AssetLib.beginFrame();
        hits.clear();
        hovered = null;
        AssetLib.Snapshot snap = AssetLib.snapshot();
        int mx = modal == Modal.NONE ? rawMx : -9999;
        int my = modal == Modal.NONE ? rawMy : -9999;

        ctx.fill(0, 0, width, height, 0xB0000000);
        pw = Math.min(width - 16, 600);
        ph = Math.min(height - 16, 340);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int insp = pw < 500 ? 132 : 150;
        Render2D.round(ctx, px, py, pw, ph, Theme.bg());

        drawTop(ctx, snap, mx, my, delta);
        drawSidebar(ctx, snap, mx, my);
        drawGrid(ctx, snap, mx, my, insp);
        drawRight(ctx, snap, mx, my, insp);
        drawBottom(ctx, snap, mx, my);

        if (modal != Modal.NONE) {
            hits.clear();
            ctx.fill(0, 0, width, height, 0x90000000);
            switch (modal) {
                case SAVE -> drawSaveModal(ctx, rawMx, rawMy, delta);
                case PRESETS -> drawPresetsModal(ctx, rawMx, rawMy, delta);
                case ZOOM -> drawZoom(ctx);
                case ITEM -> drawItemModal(ctx, rawMx, rawMy);
                default -> {}
            }
        }
    }

    // ---------------------------------------------------------------- верхняя строка

    private void drawTop(GuiGraphicsExtractor ctx, AssetLib.Snapshot snap, int mx, int my, float delta) {
        ctx.fill(px + 1, py + TOP, px + pw - 1, py + TOP + 1, LINE);
        ctx.text(font, "Asset Editor", px + 10, py + 6, Theme.TEXT, true);
        String sub = "Смешивай текстуры из своих ресурспаков";
        int sx = px + pw - 24 - 150;
        int subX = px + 10 + font.width("Asset Editor") + 10;
        if (subX + font.width(sub) < sx - 8) ctx.text(font, sub, subX, py + 6, Theme.TEXT_DIM, false);
        ctx.text(font, "Выбери стиль для каждой коллекции и нажми «Применить»", px + 10, py + 16, 0xFF5A5A66, false);

        // поиск
        box(ctx, sx, py + 6, 146, 14, Theme.CARD, search.isFocused() ? Theme.ACCENT : LINE);
        search.setX(sx + 5);
        search.setY(py + 9);
        search.setWidth(136);
        search.extractRenderState(ctx, mx, my, delta);
        if (search.getValue().isEmpty() && !search.isFocused()) {
            ctx.text(font, "Поиск стилей…   /", sx + 5, py + 9, 0xFF5A5A66, false);
        }
        hit(sx, py + 6, 146, 14, () -> setFocused(search));

        // закрыть
        int cx = px + pw - 20;
        boolean hov = mx >= cx && mx < cx + 14 && my >= py + 6 && my < py + 20;
        ctx.text(font, "✕", cx + 3, py + 9, hov ? Theme.TEXT : Theme.TEXT_DIM, false);
        hit(cx, py + 6, 14, 14, this::onClose);
    }

    // ---------------------------------------------------------------- левая колонка

    private void drawSidebar(GuiGraphicsExtractor ctx, AssetLib.Snapshot snap, int mx, int my) {
        int x0 = px + 1, y0 = py + TOP + 1, x1 = px + SIDE, y1 = py + ph - BOT;
        sideRect = new int[]{x0, y0, x1, y1};
        ctx.fill(x0, y0, x1, y1, Theme.sidebar());
        ctx.fill(x1, y0, x1 + 1, y1, LINE);

        int total = 0, nonEmpty = 0;
        List<Row> rows = new ArrayList<>();
        List<Row> collRows = new ArrayList<>();
        for (Collection c : AssetLib.COLLECTIONS) {
            int n = snap.styles(c.id()).size();
            if (n == 0) continue;
            total += n;
            nonEmpty++;
            final String id = c.id();
            boolean touched = SELECTION.containsKey(id) || SELECTION.keySet().stream().anyMatch(k -> k.startsWith(IP) && id.equals(AssetLib.collectionOf(k.substring(IP.length()))));
            collRows.add(new Row(c.title(), String.valueOf(n), id.equals(filterCid), touched, () -> { filterCid = id; gridScroll = 0; }, c));
        }
        rows.add(new Row("Все", String.valueOf(total), filterCid == null, false, () -> { filterCid = null; gridScroll = 0; }));
        rows.addAll(collRows);
        rows.add(null);
        rows.add(new Row("Мои паки", String.valueOf(snap.packs().size()), false, false, () -> rtab = RightTab.THEMES));
        rows.add(new Row("+ Добавить паки", null, false, false, this::openPacksFolder));
        rows.add(new Row(AssetLib.isScanning() ? "Сканирую…" : "⟳ Обновить список", null, false, false, AssetLib::rescan));

        sideContentH = rows.size() * ROW + 6;
        double max = Math.max(0, sideContentH - (y1 - y0));
        sideScroll = Math.max(0, Math.min(max, sideScroll));

        ctx.enableScissor(x0, y0, x1, y1);
        int y = y0 + 3 - (int) sideScroll;
        for (Row r : rows) {
            if (r == null) {
                ctx.fill(x0 + 8, y + 6, x1 - 8, y + 7, LINE);
                y += ROW;
                continue;
            }
            boolean hov = mx >= x0 && mx < x1 && my >= y && my < y + ROW && my >= y0 && my < y1;
            if (r.selected()) {
                ctx.fill(x0, y, x1, y + ROW, 0xFF1F2A3F);
                ctx.fill(x0, y, x0 + 2, y + ROW, Theme.ACCENT);
            } else if (hov) {
                ctx.fill(x0, y, x1, y + ROW, Theme.CARD);
            }
            int tc = r.selected() ? Theme.TEXT : hov ? Theme.TEXT : 0xFFB4B4BE;
            int tx0 = x0 + 9;
            if (r.coll() != null && snap.dflt() != null) {
                drawPreview(ctx, r.coll(), snap.dflt(), x0 + 6, y + 1, 11);
                tx0 = x0 + 21;
            }
            ctx.text(font, fit(r.label(), SIDE - 40 - (tx0 - x0 - 9)), tx0, y + 3, tc, false);
            if (r.right() != null) {
                ctx.text(font, r.right(), x1 - 8 - font.width(r.right()), y + 3, Theme.TEXT_DIM, false);
            }
            if (r.changed()) ctx.fill(x1 - 8 - font.width(r.right()) - 7, y + 5, x1 - 8 - font.width(r.right()) - 3, y + 9, Theme.ACCENT);
            hitClip(x0, y, x1 - x0, ROW, y0, y1, r.action(), null);
            y += ROW;
        }
        ctx.disableScissor();
        if (nonEmpty == 0) sideContentH = 0;
    }

    // ---------------------------------------------------------------- центр: сетка стилей

    private void drawGrid(GuiGraphicsExtractor ctx, AssetLib.Snapshot snap, int mx, int my, int insp) {
        int gx0 = px + SIDE + 8;
        int gx1 = px + pw - insp - 8;
        int tabY = py + TOP + 4;
        int gy0 = tabY + 16;
        int gy1 = py + ph - BOT - 3;
        gridRect = new int[]{gx0, gy0, gx1, gy1};

        // вкладки Все / Избранное
        int favN = favCount(snap);
        int x = gx0;
        x += tab(ctx, x, tabY, "Все", !favTab, mx, my, () -> { favTab = false; gridScroll = 0; });
        tab(ctx, x + 4, tabY, "Избранное " + favN, favTab, mx, my, () -> { favTab = true; gridScroll = 0; });
        int styles = 0, colls = 0;
        for (Collection c : AssetLib.COLLECTIONS) {
            int n = snap.styles(c.id()).size();
            if (n > 0) { styles += n; colls++; }
        }
        String cnt = styles + " стилей · " + colls + " коллекций";
        if (gx1 - gx0 > 240) ctx.text(font, cnt, gx1 - font.width(cnt), tabY + 3, Theme.TEXT_DIM, false);
        ctx.fill(gx0, gy0 - 2, gx1, gy0 - 1, LINE);

        // пустые состояния
        if (snap.packs().isEmpty()) {
            String l1 = AssetLib.isScanning() || !AssetLib.scannedOnce() ? "Сканирую ресурспаки…" : "В папке resourcepacks нет паков с текстурами.";
            ctx.text(font, l1, gx0 + 4, gy0 + 10, Theme.TEXT, false);
            if (AssetLib.scannedOnce() && !AssetLib.isScanning()) {
                ctx.text(font, "Нажми «+ Добавить паки», положи туда zip-паки", gx0 + 4, gy0 + 24, Theme.TEXT_DIM, false);
                ctx.text(font, "и нажми «Обновить список».", gx0 + 4, gy0 + 36, Theme.TEXT_DIM, false);
            }
            gridContentH = 0;
            return;
        }

        int cols = Math.max(1, (gx1 - gx0 + GAP) / (TILE_W + GAP));

        // сначала измеряем высоту, чтобы ограничить прокрутку
        List<Collection> shown = new ArrayList<>();
        int total = 0;
        for (Collection c : AssetLib.COLLECTIONS) {
            if (filterCid != null && !filterCid.equals(c.id())) continue;
            int n = visibleStyles(snap, c).size();
            if (n == 0) continue;
            shown.add(c);
            total += HEAD + ((n + cols - 1) / cols) * (TILE_H + GAP) + 6;
        }
        List<String> items = itemsFor(snap);
        if (!items.isEmpty()) total += HEAD + items.size() * (IROW + 2) + 6;
        gridContentH = total;
        double max = Math.max(0, total - (gy1 - gy0));
        gridScroll = Math.max(0, Math.min(max, gridScroll));

        if (shown.isEmpty() && items.isEmpty()) {
            String msg = favTab ? "В избранном пусто — наведи на стиль и нажми F" : "Ничего не найдено";
            ctx.text(font, msg, gx0 + 4, gy0 + 10, Theme.TEXT_DIM, false);
            return;
        }

        ctx.enableScissor(gx0, gy0, gx1, gy1);
        int y = gy0 - (int) gridScroll;
        boolean mouseIn = mx >= gx0 && mx < gx1 && my >= gy0 && my < gy1;
        for (Collection c : shown) {
            List<Source> list = visibleStyles(snap, c);
            String chosen = chosenKey(c);
            Source chosenSrc = snap.find(chosen);
            boolean changed = SELECTION.containsKey(c.id());

            // заголовок секции
            ctx.text(font, c.title(), gx0 + 1, y + 3, Theme.TEXT, false);
            String sub = snap.styles(c.id()).size() + " стилей · " + (chosenSrc == null ? "Default" : chosenSrc.name);
            int subX = gx0 + 1 + font.width(c.title()) + 8;
            ctx.text(font, fit(sub, Math.max(30, gx1 - subX - 44)), subX, y + 3, changed ? Theme.ACCENT : Theme.TEXT_DIM, false);
            if (changed) {
                String rs = "сброс";
                int rw = font.width(rs);
                boolean hov = mouseIn && mx >= gx1 - rw - 4 && mx < gx1 && my >= y && my < y + HEAD;
                ctx.text(font, rs, gx1 - rw - 2, y + 3, hov ? Theme.TEXT : Theme.TEXT_DIM, false);
                final String cid = c.id();
                hitClip(gx1 - rw - 4, y, rw + 4, HEAD, gy0, gy1, () -> resetCollection(c), null);
            }
            y += HEAD;

            int col = 0;
            for (Source s : list) {
                int tx = gx0 + col * (TILE_W + GAP);
                boolean sel = s.key.equals(chosen);
                boolean hov = mouseIn && mx >= tx && mx < tx + TILE_W && my >= y && my < y + TILE_H;
                Tile tile = new Tile(c, s);
                if (hov) hovered = tile;
                drawTile(ctx, tile, tx, y, sel, hov);
                hitClip(tx, y, TILE_W, TILE_H, gy0, gy1, () -> select(c, s), () -> { zoomed = tile; modal = Modal.ZOOM; });
                if (++col >= cols) { col = 0; y += TILE_H + GAP; }
            }
            if (col != 0) y += TILE_H + GAP;
            y += 6;
        }

        // все предметы выбранной коллекции: иконка + название, клик — выбрать стиль для одного предмета
        if (!items.isEmpty()) {
            Collection c = AssetLib.byId(filterCid);
            ctx.text(font, "Предметы", gx0 + 1, y + 3, Theme.TEXT, false);
            String hint = items.size() + " · клик — свой стиль для предмета, ПКМ — сброс";
            int hx = gx0 + 1 + font.width("Предметы") + 8;
            ctx.text(font, fit(hint, Math.max(30, gx1 - hx - 4)), hx, y + 3, Theme.TEXT_DIM, false);
            y += HEAD;
            for (String rel : items) {
                if (y + IROW > gy0 && y < gy1) {
                    Source src = effectiveSource(snap, c, rel);
                    boolean own = SELECTION.containsKey(IP + rel);
                    boolean hov = mouseIn && mx >= gx0 && mx < gx1 && my >= y && my < y + IROW;
                    ctx.fill(gx0, y, gx1, y + IROW, hov ? 0xFF1E1E25 : TILE_BG);
                    if (own) ctx.fill(gx0, y, gx0 + 2, y + IROW, Theme.ACCENT);
                    AssetLib.Tex t = AssetLib.tex(src, rel);
                    if (t != null) drawTex(ctx, t, gx0 + 5, y + 2, 18);
                    else ctx.text(font, "·", gx0 + 13, y + 7, Theme.TEXT_DIM, false);
                    String right = fit(src.name, 70);
                    int rwid = font.width(right);
                    ctx.text(font, right, gx1 - rwid - 6, y + 7, own ? Theme.ACCENT : Theme.TEXT_DIM, false);
                    String folder = itemFolder(rel);
                    String label = itemName(rel) + (folder.isEmpty() ? "" : "  " + folder);
                    ctx.text(font, fit(label, gx1 - gx0 - 36 - rwid - 8), gx0 + 29, y + 7, hov ? Theme.TEXT : 0xFFB4B4BE, false);
                    hitClip(gx0, y, gx1 - gx0, IROW, gy0, gy1, () -> openItem(c, rel), () -> SELECTION.remove(IP + rel));
                }
                y += IROW + 2;
            }
        }
        ctx.disableScissor();

        // полоса прокрутки
        if (max > 0) {
            int trackH = gy1 - gy0;
            int barH = Math.max(16, (int) (trackH * (trackH / (double) total)));
            int barY = gy0 + (int) ((trackH - barH) * (gridScroll / max));
            ctx.fill(gx1 + 2, barY, gx1 + 4, barY + barH, 0xFF3A3A44);
        }
    }

    private int tab(GuiGraphicsExtractor ctx, int x, int y, String label, boolean active, int mx, int my, Runnable action) {
        int w = font.width(label) + 14;
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + 14;
        ctx.text(font, label, x + 7, y + 3, active ? Theme.TEXT : hov ? 0xFFB4B4BE : Theme.TEXT_DIM, false);
        if (active) ctx.fill(x + 3, y + 13, x + w - 3, y + 14, Theme.ACCENT);
        hit(x, y, w, 14, action);
        return w;
    }

    private void drawTile(GuiGraphicsExtractor ctx, Tile t, int x, int y, boolean selected, boolean hov) {
        box(ctx, x, y, TILE_W, TILE_H, hov ? 0xFF1E1E25 : TILE_BG, selected ? Theme.ACCENT : LINE);
        if (selected) box(ctx, x + 1, y + 1, TILE_W - 2, TILE_H - 2, hov ? 0xFF1E1E25 : TILE_BG, Theme.ACCENT);
        drawPreview(ctx, t.c(), t.s(), x + (TILE_W - ICON) / 2, y + 5, ICON);
        String name = fit(t.s().name, TILE_W - 6);
        ctx.text(font, name, x + (TILE_W - font.width(name)) / 2, y + TILE_H - 14,
                selected ? Theme.TEXT : 0xFFB4B4BE, false);
        if (FAVS.contains(favKey(t.c(), t.s()))) ctx.text(font, "★", x + TILE_W - 10, y + 3, GOLD, false);
    }

    // ---------------------------------------------------------------- правая колонка

    private void drawRight(GuiGraphicsExtractor ctx, AssetLib.Snapshot snap, int mx, int my, int insp) {
        int x0 = px + pw - insp, x1 = px + pw - 1;
        int y0 = py + TOP + 1, y1 = py + ph - BOT;
        ctx.fill(x0, y0, x1, y1, Theme.sidebar());
        ctx.fill(x0 - 1, y0, x0, y1, LINE);

        int tabY = y0 + 3;
        int tx = x0 + 4;
        tx += tab(ctx, tx, tabY, "Инспектор", rtab == RightTab.INSPECTOR, mx, my, () -> rtab = RightTab.INSPECTOR);
        tab(ctx, tx, tabY, "Темы", rtab == RightTab.THEMES, mx, my, () -> rtab = RightTab.THEMES);
        ctx.fill(x0, tabY + 15, x1, tabY + 16, LINE);

        int cy0 = tabY + 18;
        rightRect = new int[]{x0, cy0, x1, y1};
        int w = x1 - x0 - 16;

        if (rtab == RightTab.THEMES) {
            drawThemes(ctx, snap, mx, my, x0, cy0, x1, y1);
            return;
        }

        rightScroll = 0;
        if (hovered != null) {
            drawInspector(ctx, hovered, x0 + 8, cy0 + 2, w, y1);
            return;
        }

        // подсказка + список изменений
        int y = cy0 + 2;
        for (FormattedCharSequence line : font.split(Component.literal("Наведи на стиль, чтобы увидеть, что он меняет"), w)) {
            ctx.text(font, line, x0 + 8, y, Theme.TEXT_DIM, false);
            y += 10;
        }
        y += 8;
        if (!SELECTION.isEmpty()) {
            ctx.text(font, "Выбрано", x0 + 8, y, Theme.TEXT, false);
            y += 12;
            ctx.enableScissor(x0, y, x1, y1);
            for (Map.Entry<String, String> e : SELECTION.entrySet()) {
                boolean isItem = e.getKey().startsWith(IP);
                Collection c = isItem ? null : AssetLib.byId(e.getKey());
                Source s = snap.find(e.getValue());
                if (s == null || (c == null && !isItem)) continue;
                String lbl = isItem ? itemName(e.getKey().substring(IP.length())) : c.title();
                ctx.text(font, fit(lbl, 62), x0 + 8, y, isItem ? Theme.TEXT_DIM : 0xFFB4B4BE, false);
                ctx.text(font, fit(s.name, w - 66), x0 + 8 + 66, y, Theme.ACCENT, false);
                y += 11;
                if (y > y1) break;
            }
            ctx.disableScissor();
        }
    }

    private void drawInspector(GuiGraphicsExtractor ctx, Tile t, int x, int y, int w, int yMax) {
        Source s = t.s();
        ctx.text(font, fit(s.name, w), x, y, Theme.TEXT, false);
        ctx.text(font, t.c().title(), x, y + 11, Theme.TEXT_DIM, false);
        y += 26;

        String what = switch (s.kind) {
            case DEFAULT -> "Что сейчас включено в игре";
            case VANILLA -> "Оригинальные текстуры игры";
            default -> "Ресурспак";
        };
        ctx.text(font, fit(what, w), x, y, 0xFFB4B4BE, false);
        y += 12;
        int n = s.files(t.c().id()).size();
        ctx.text(font, "Меняет: " + n + " " + plural(n), x, y, Theme.TEXT, false);
        y += 12;
        if (s.key.equals(chosenKey(t.c()))) {
            ctx.text(font, "✔ Выбран", x, y, Theme.ACCENT, false);
            y += 12;
        }
        y += 4;

        // миниатюры
        List<String> files = s.files(t.c().id());
        int cell = 30, per = Math.max(1, (w + 4) / (cell + 4));
        int shown = 0;
        for (String rel : files) {
            if (shown >= per * 4 || y + cell > yMax) break;
            int cx = x + (shown % per) * (cell + 4);
            int cy = y + (shown / per) * (cell + 4);
            if (cy + cell > yMax) break;
            box(ctx, cx, cy, cell, cell, TILE_BG, LINE);
            AssetLib.Tex tex = AssetLib.tex(s, rel);
            if (tex != null) drawTex(ctx, tex, cx + 2, cy + 2, cell - 4);
            shown++;
        }
        if (files.size() > shown && shown > 0) {
            int rows = (shown + per - 1) / per;
            ctx.text(font, "и ещё " + (files.size() - shown), x, y + rows * (cell + 4) + 1, Theme.TEXT_DIM, false);
        }
        ctx.text(font, "F — в избранное", x, yMax - 11, 0xFF5A5A66, false);
    }

    private static String plural(int n) {
        int m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return "текстура";
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return "текстуры";
        return "текстур";
    }

    private void drawThemes(GuiGraphicsExtractor ctx, AssetLib.Snapshot snap, int mx, int my, int x0, int y0, int x1, int y1) {
        List<Source> all = new ArrayList<>();
        if (snap.vanilla() != null) all.add(snap.vanilla());
        all.addAll(snap.packs());

        ctx.text(font, "Применить пак ко всем коллекциям", x0 + 8, y0 + 1, Theme.TEXT_DIM, false);
        int listTop = y0 + 13;
        rightContentH = all.size() * 15;
        double max = Math.max(0, rightContentH - (y1 - listTop));
        rightScroll = Math.max(0, Math.min(max, rightScroll));

        ctx.enableScissor(x0, listTop, x1, y1);
        int y = listTop - (int) rightScroll;
        for (Source s : all) {
            boolean hov = mx >= x0 && mx < x1 && my >= Math.max(y, listTop) && my < Math.min(y + 15, y1);
            if (hov) ctx.fill(x0 + 2, y, x1 - 2, y + 14, Theme.CARD);
            ctx.text(font, fit(s.name, x1 - x0 - 44), x0 + 8, y + 3, hov ? Theme.TEXT : 0xFFB4B4BE, false);
            String c = String.valueOf(s.collections());
            ctx.text(font, c, x1 - 8 - font.width(c), y + 3, Theme.TEXT_DIM, false);
            hitClip(x0, y, x1 - x0, 15, listTop, y1, () -> applyTheme(s), null);
            y += 15;
        }
        ctx.disableScissor();
        if (all.isEmpty()) ctx.text(font, "Паков пока нет", x0 + 8, listTop + 4, Theme.TEXT_DIM, false);
    }

    // ---------------------------------------------------------------- нижняя панель

    private void drawBottom(GuiGraphicsExtractor ctx, AssetLib.Snapshot snap, int mx, int my) {
        int y = py + ph - BOT;
        ctx.fill(px + 1, y, px + pw - 1, y + 1, LINE);
        int by = y + 6, bh = 14;
        int x = px + 8;

        String applyLabel = saving ? "Подожди…" : "Применить";
        int w = font.width(applyLabel) + 16;
        button(ctx, x, by, w, bh, applyLabel, mx, my, !saving, true, this::doApply);
        x += w + 4;
        String saveLabel = "Сохранить как пак";
        w = font.width(saveLabel) + 16;
        button(ctx, x, by, w, bh, saveLabel, mx, my, !saving, false, () -> openModal(Modal.SAVE));
        x += w + 4;
        w = font.width("Пресеты") + 16;
        button(ctx, x, by, w, bh, "Пресеты", mx, my, true, false, () -> openModal(Modal.PRESETS));
        x += w + 4;
        w = font.width("Сбросить") + 16;
        button(ctx, x, by, w, bh, "Сбросить", mx, my, !SELECTION.isEmpty(), false, () -> { SELECTION.clear(); say("Выбор сброшен"); });
        x += w + 10;

        String cnt = countText(SELECTION);
        int n = cnt.isEmpty() ? 0 : 1;
        String right = n == 0 ? "ничего не изменено" : cnt + " изменено";
        int rx = px + pw - 8 - font.width(right);
        ctx.text(font, right, rx, by + 3, n == 0 ? Theme.TEXT_DIM : Theme.ACCENT, false);

        boolean hasStatus = System.currentTimeMillis() < statusUntil;
        String mid = hasStatus ? status : "ПКМ — увеличить  ·  F — в избранное  ·  / — поиск";
        int avail = rx - x - 10;
        if (avail > 40) {
            String s = fit(mid, avail);
            ctx.text(font, s, x, by + 3, hasStatus ? Theme.TEXT : 0xFF5A5A66, false);
        }
    }

    private static String collWord(int n) {
        int m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return "коллекция";
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return "коллекции";
        return "коллекций";
    }

    // ---------------------------------------------------------------- окна поверх

    private void drawNameField(GuiGraphicsExtractor ctx, int x, int y, int w, int mx, int my, float delta, String hint) {
        box(ctx, x, y, w, 14, Theme.CARD, nameField.isFocused() ? Theme.ACCENT : LINE);
        nameField.setX(x + 5);
        nameField.setY(y + 3);
        nameField.setWidth(w - 10);
        nameField.extractRenderState(ctx, mx, my, delta);
        if (nameField.getValue().isEmpty() && !nameField.isFocused()) ctx.text(font, hint, x + 5, y + 3, 0xFF5A5A66, false);
        hit(x, y, w, 14, () -> setFocused(nameField));
    }

    private void drawSaveModal(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        int w = 270, h = 112;
        int x = (width - w) / 2, y = (height - h) / 2;
        Render2D.round(ctx, x, y, w, h, Theme.bg());
        ctx.text(font, "Сохранить как пак", x + 12, y + 10, Theme.TEXT, true);
        ctx.text(font, "Название файла (создастся в resourcepacks)", x + 12, y + 24, Theme.TEXT_DIM, false);
        drawNameField(ctx, x + 12, y + 36, w - 24, mx, my, delta, "OCL Mix");

        int n = SELECTION.size();
        boolean can = n > 0 && !saving;
        // галочка «включить сразу»
        int cx = x + 12, cy = y + 58;
        box(ctx, cx, cy, 10, 10, Theme.CARD, applyAfterSave ? Theme.ACCENT : 0xFF3A3A44);
        if (applyAfterSave) ctx.fill(cx + 3, cy + 3, cx + 7, cy + 7, Theme.ACCENT);
        ctx.text(font, "Сразу включить пак в игре", cx + 15, cy + 1, 0xFFB4B4BE, false);
        hit(cx, cy - 1, 160, 12, () -> applyAfterSave = !applyAfterSave);

        String info = n == 0 ? "Нечего сохранять — выбери стили" : "Будет записано: " + n + " " + collWord(n);
        ctx.text(font, info, x + 12, y + 73, n == 0 ? RED : Theme.TEXT_DIM, false);

        button(ctx, x + w - 12 - 76, y + h - 24, 76, 14, "Создать", mx, my, can, true, this::doSave);
        button(ctx, x + w - 12 - 76 - 4 - 60, y + h - 24, 60, 14, "Отмена", mx, my, true, false, () -> modal = Modal.NONE);
    }

    private void drawPresetsModal(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        int w = 290;
        int rowH = 16, visible = 6;
        int h = 66 + visible * rowH + 30;
        int x = (width - w) / 2, y = (height - h) / 2;
        Render2D.round(ctx, x, y, w, h, Theme.bg());
        ctx.text(font, "Пресеты", x + 12, y + 10, Theme.TEXT, true);
        ctx.text(font, "Сохранённые наборы выбранных стилей", x + 80, y + 10, Theme.TEXT_DIM, false);

        int ly = y + 26;
        List<String> names = new ArrayList<>(presets.keySet());
        double max = Math.max(0, names.size() * rowH - visible * rowH);
        presetScroll = Math.max(0, Math.min(max, presetScroll));
        box(ctx, x + 12, ly, w - 24, visible * rowH, TILE_BG, LINE);
        ctx.enableScissor(x + 13, ly + 1, x + w - 13, ly + visible * rowH - 1);
        if (names.isEmpty()) ctx.text(font, "Пресетов пока нет", x + 20, ly + 5, Theme.TEXT_DIM, false);
        int ry = ly - (int) presetScroll;
        for (String n : names) {
            Map<String, String> m = presets.get(n);
            boolean hov = mx >= x + 13 && mx < x + w - 13 && my >= Math.max(ry, ly) && my < Math.min(ry + rowH, ly + visible * rowH);
            if (hov) ctx.fill(x + 13, ry, x + w - 13, ry + rowH, Theme.CARD);
            ctx.text(font, fit(n, w - 100), x + 20, ry + 4, hov ? Theme.TEXT : 0xFFB4B4BE, false);
            String cnt = m == null ? "" : m.size() + "";
            ctx.text(font, cnt, x + w - 44 - font.width(cnt), ry + 4, Theme.TEXT_DIM, false);
            ctx.text(font, "✕", x + w - 30, ry + 4, hov && mx >= x + w - 34 ? RED : Theme.TEXT_DIM, false);
            hitClip(x + w - 34, ry, 20, rowH, ly, ly + visible * rowH, () -> deletePreset(n), null);
            hitClip(x + 13, ry, w - 50, rowH, ly, ly + visible * rowH, () -> loadPreset(n), null);
            ry += rowH;
        }
        ctx.disableScissor();

        int fy = ly + visible * rowH + 8;
        drawNameField(ctx, x + 12, fy, w - 24 - 112, mx, my, delta, "Название пресета");
        button(ctx, x + w - 12 - 108, fy, 108, 14, "Сохранить текущие", mx, my, !SELECTION.isEmpty(), true, this::savePreset);
        button(ctx, x + w - 12 - 60, y + h - 22, 60, 14, "Закрыть", mx, my, true, false, () -> modal = Modal.NONE);
    }

    private void drawItemModal(GuiGraphicsExtractor ctx, int mx, int my) {
        AssetLib.Snapshot snap = AssetLib.snapshot();
        Collection c = itemColl;
        String rel = itemRel;
        if (c == null || rel == null) { modal = Modal.NONE; return; }

        List<Source> styles = new ArrayList<>();
        if (snap.dflt() != null) styles.add(snap.dflt());
        if (snap.vanilla() != null) styles.add(snap.vanilla());
        for (Source p : snap.packs()) if (p.hasFile(c.id(), rel)) styles.add(p);

        int cols = Math.max(1, Math.min(7, Math.min(styles.size(), (width - 60) / (TILE_W + GAP))));
        int w = Math.max(230, cols * (TILE_W + GAP) - GAP + 24);
        int rows = (styles.size() + cols - 1) / cols;
        int fullH = rows * (TILE_H + GAP);
        int gridH = Math.min(fullH, Math.max(TILE_H, Math.min(height - 120, 4 * (TILE_H + GAP))));
        int h = 52 + gridH + 34;
        int x = (width - w) / 2, y = (height - h) / 2;

        hits.clear();
        hit(0, 0, width, height, () -> modal = Modal.NONE);
        hit(x, y, w, h, () -> {});
        Render2D.round(ctx, x, y, w, h, Theme.bg());

        Source cur = effectiveSource(snap, c, rel);
        boolean own = SELECTION.containsKey(IP + rel);
        box(ctx, x + 12, y + 10, 34, 34, TILE_BG, LINE);
        AssetLib.Tex big = AssetLib.tex(cur, rel);
        if (big != null) drawTex(ctx, big, x + 14, y + 12, 30);
        ctx.text(font, fit(itemName(rel), w - 70), x + 54, y + 12, Theme.TEXT, true);
        ctx.text(font, fit(rel, w - 70), x + 54, y + 24, 0xFF5A5A66, false);
        ctx.text(font, fit("Сейчас: " + cur.name + (own ? "" : " (как у коллекции)"), w - 70), x + 54, y + 35, own ? Theme.ACCENT : Theme.TEXT_DIM, false);

        int gy0 = y + 52, gy1 = gy0 + gridH;
        double max = Math.max(0, fullH - gridH);
        itemScroll = Math.max(0, Math.min(max, itemScroll));
        ctx.enableScissor(x + 8, gy0, x + w - 8, gy1);
        String curKey = effectiveKey(c, rel);
        for (int i = 0; i < styles.size(); i++) {
            Source st = styles.get(i);
            int tx = x + 12 + (i % cols) * (TILE_W + GAP);
            int ty = gy0 - (int) itemScroll + (i / cols) * (TILE_H + GAP);
            if (ty + TILE_H < gy0 || ty > gy1) continue;
            boolean sel = st.key.equals(curKey);
            boolean hov = mx >= tx && mx < tx + TILE_W && my >= Math.max(ty, gy0) && my < Math.min(ty + TILE_H, gy1);
            box(ctx, tx, ty, TILE_W, TILE_H, hov ? 0xFF1E1E25 : TILE_BG, sel ? Theme.ACCENT : LINE);
            AssetLib.Tex t = AssetLib.tex(st, rel);
            if (t != null) drawTex(ctx, t, tx + (TILE_W - ICON) / 2, ty + 5, ICON);
            else ctx.centeredText(font, "·", tx + TILE_W / 2, ty + 5 + ICON / 2 - 4, Theme.TEXT_DIM);
            String nm = fit(st.name, TILE_W - 6);
            ctx.text(font, nm, tx + (TILE_W - font.width(nm)) / 2, ty + TILE_H - 14, sel ? Theme.TEXT : 0xFFB4B4BE, false);
            hitClip(tx, ty, TILE_W, TILE_H, gy0, gy1, () -> selectItem(c, rel, st), null);
        }
        ctx.disableScissor();
        if (max > 0) {
            int barH = Math.max(14, (int) (gridH * (gridH / (double) fullH)));
            int barY = gy0 + (int) ((gridH - barH) * (itemScroll / max));
            ctx.fill(x + w - 7, barY, x + w - 5, barY + barH, 0xFF3A3A44);
        }

        int by = y + h - 24;
        button(ctx, x + w - 12 - 60, by, 60, 14, "Готово", mx, my, true, true, () -> modal = Modal.NONE);
        button(ctx, x + w - 12 - 60 - 4 - 96, by, 96, 14, "Как у коллекции", mx, my, own, false, () -> SELECTION.remove(IP + rel));
    }

    private void drawZoom(GuiGraphicsExtractor ctx) {
        if (zoomed == null) { modal = Modal.NONE; return; }
        Source s = zoomed.s();
        Collection c = zoomed.c();
        int size = Math.min(180, Math.min(height - 90, width - 60));
        int w = size + 24, h = size + 52;
        int x = (width - w) / 2, y = (height - h) / 2;
        Render2D.round(ctx, x, y, w, h, Theme.bg());
        box(ctx, x + 12, y + 12, size, size, TILE_BG, LINE);
        drawPreview(ctx, c, s, x + 14, y + 14, size - 4);
        ctx.text(font, fit(s.name, w - 24), x + 12, y + size + 18, Theme.TEXT, false);
        String rel = AssetLib.previewRel(c, s);
        ctx.text(font, fit(c.title() + (rel == null ? "" : " · " + rel), w - 24), x + 12, y + size + 30, Theme.TEXT_DIM, false);
        hit(0, 0, width, height, () -> modal = Modal.NONE);
    }

    // ================================================================ ввод

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (modal == Modal.ZOOM) { modal = Modal.NONE; return true; }

        EditBox f = null;
        if (modal == Modal.NONE) f = search;
        else if (modal == Modal.SAVE || modal == Modal.PRESETS) f = nameField;
        if (f != null && f.isMouseOver(mx, my)) {
            setFocused(f);
            Compat.widgetClick(f, mx, my, button);
            return true;
        }

        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (!h.in(mx, my)) continue;
            Runnable r = button == 0 ? h.left() : button == 1 ? h.right() : null;
            if (r == null) continue;
            r.run();
            return true;
        }
        if (getFocused() != null) setFocused(null);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (modal == Modal.PRESETS) { presetScroll -= vertical * 16; return true; }
        if (modal == Modal.ITEM) { itemScroll -= vertical * 24; return true; }
        if (modal != Modal.NONE) return true;
        if (in(sideRect, mx, my)) sideScroll -= vertical * 26;
        else if (in(gridRect, mx, my)) gridScroll -= vertical * 30;
        else if (in(rightRect, mx, my)) rightScroll -= vertical * 20;
        return true;
    }

    private static boolean in(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3];
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int key = oclKey.key(); int scan = 0; int mods = oclKey.modifiers();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (modal != Modal.NONE) modal = Modal.NONE;
            else if (getFocused() != null) setFocused(null);
            else onClose();
            return true;
        }
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (enter && modal == Modal.SAVE) { doSave(); return true; }
        if (enter && modal == Modal.PRESETS) { savePreset(); return true; }
        if (getFocused() instanceof EditBox f) {
            Compat.widgetKey(f, key, scan, mods);
            return true;
        }
        if (modal == Modal.NONE) {
            boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
            if (key == GLFW.GLFW_KEY_SLASH || (ctrl && key == GLFW.GLFW_KEY_F)) {
                setFocused(search);
                if (!ctrl) swallowAt = System.currentTimeMillis();
                return true;
            }
            if (key == GLFW.GLFW_KEY_F && hovered != null) {
                toggleFav(hovered);
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent oclChar) { char chr = (char) oclChar.codepoint(); int mods = 0;
        if (swallowAt != 0) {
            boolean fresh = System.currentTimeMillis() - swallowAt < 150;
            swallowAt = 0;
            if (fresh) return true;
        }
        if (getFocused() instanceof EditBox f) return Compat.widgetChar(f, chr, mods);
        return false;
    }
}
