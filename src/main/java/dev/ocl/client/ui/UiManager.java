package dev.ocl.client.ui;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.mixin.extra.SlotAccessor;
import dev.ocl.client.ui.edit.UiSlotPlan;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.DataStore;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.screen.slot.Slot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Хранение скинов интерфейса и подключение их к окнам игры.
 * Скин — это граф ({@link UiGraph}); включённый скин заменяет оформление окна, но слоты, кнопки и действия остаются
 * настоящими: мы лишь переставляем и перерисовываем их.
 */
public final class UiManager {
    private UiManager() {}

    private static final String SETTINGS = "ui_settings.json";
    private static Map<String, Boolean> enabled;
    private static final Map<String, UiGraph> GRAPHS = new HashMap<>();

    /** Состояние скина на конкретном открытом экране. */
    public static final class Active {
        public final String id;
        public final Screen screen;
        public UiGraph g;
        public UiRuntime.Layout lay = new UiRuntime.Layout();
        public UiRuntime.Env env = new UiRuntime.Env();
        public final UiRuntime.State st = new UiRuntime.State();
        public final Set<ClickableWidget> bound = new HashSet<>();
        /** Подменил ли скин фон окна в этом кадре (если нет — миксин не сработал, скин выключаем). */
        public boolean bgDrawn, prepared, failed;

        Active(String id, Screen screen, UiGraph g) { this.id = id; this.screen = screen; this.g = g; }
    }

    private static final Map<Screen, Active> ACTIVE = new WeakHashMap<>();

    // ------------------------------------------------------------------ хранилище

    private static String file(String id) { return "ui_" + id + ".json"; }

    private static Map<String, Boolean> flags() {
        if (enabled == null) {
            enabled = DataStore.load(SETTINGS, new TypeToken<HashMap<String, Boolean>>() {}.getType(), new HashMap<String, Boolean>());
        }
        return enabled;
    }

    public static boolean isEnabled(String id) { return Boolean.TRUE.equals(flags().get(id)); }

    public static void setEnabled(String id, boolean on) {
        flags().put(id, on);
        DataStore.save(SETTINGS, flags());
    }

    /** Граф скина; null — скина ещё нет. */
    public static UiGraph graph(String id) {
        UiGraph g = GRAPHS.get(id);
        if (g == null) {
            g = DataStore.load(file(id), UiGraph.class, null);
            if (g != null && g.root() != null) GRAPHS.put(id, g); else g = null;
        }
        return g;
    }

    public static UiGraph graphOrCreate(String id) {
        UiGraph g = graph(id);
        if (g == null) {
            g = UiDefaults.create(id);
            GRAPHS.put(id, g);
            DataStore.save(file(id), g);
        }
        return g;
    }

    public static void save(UiGraph g) {
        GRAPHS.put(g.screen, g);
        DataStore.save(file(g.screen), g);
    }

    public static UiGraph reset(String id) {
        UiGraph g = UiDefaults.create(id);
        save(g);
        return g;
    }

    /** Экран, который открывает клавиша клиента: вход через сайт, если аккаунта ещё нет; иначе свой GUI или обычный. */
    public static Screen openClientGui() {
        if (!dev.ocl.client.cloud.OclCloud.loggedIn()) return new dev.ocl.client.gui.SiteLoginScreen();
        if (isEnabled("clickgui") && graph("clickgui") != null) return new UiHostScreen("clickgui", null);
        return ClickGuiScreen.create(null);
    }

    // ------------------------------------------------------------------ подключение к экранам

    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> onInit(screen));
    }

    private static void onInit(Screen screen) {
        ACTIVE.remove(screen);
        String id = UiScreens.idFor(screen);
        if (id == null || !isEnabled(id)) return;
        UiGraph g = graph(id);
        if (g == null) return;
        Active a = new Active(id, screen, g);
        ACTIVE.put(screen, a);

        // слоты окна игрока общие на всё время игры — после закрытия окна возвращаем их на место
        if (screen instanceof HandledScreen<?> hs) ScreenEvents.remove(screen).register(s -> restoreSlots(hs));

        Compat.allowMouseClick(screen, (s, mx, my, button) -> !clickActive(a, mx, my, button));
        ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, h, v) -> !UiRuntime.scroll(a.lay, a.st, mx, my, v));

        if (!(screen instanceof HandledScreen<?>)) {
            ScreenEvents.beforeRender(screen).register((s, ctx, mx, my, delta) -> layoutPlain(a, mx, my));
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> drawPlain(a, ctx, mx, my, delta));
        }
    }

    public static boolean clickActive(Active a, double mx, double my, int button) {
        return UiRuntime.click(a.g, a.lay, a.env, a.st, mx, my, button, act -> UiActions.run(act, a.screen));
    }

    // ------------------------------------------------------------------ окна без слотов (пауза, меню…)

    private static void layoutPlain(Active a, int mx, int my) {
        Screen s = a.screen;
        MinecraftClient mc = MinecraftClient.getInstance();
        List<ClickableWidget> ws = Screens.getButtons(s);
        UiRuntime.Env env = a.env;
        env.sw = s.width; env.sh = s.height; env.mx = mx; env.my = my;
        env.textW = mc.textRenderer::getWidth;
        env.styledW = UiText::width;
        env.vars = new UiVars(s.getTitle().getString(), ws.size());
        env.dim = true;
        a.lay = UiRuntime.layout(a.g, env);

        UiGraph.Node root = a.g.root();
        boolean hide = root != null && root.bool("hideVanilla");
        a.bound.clear();
        for (UiRuntime.Item it : a.lay.items) {
            if (!it.n.type.equals("widget")) continue;
            ClickableWidget w = UiActions.findWidget(ws, it.n.get("bind"));
            if (w == null) continue;
            w.setX(it.x);
            w.setY(it.y);
            w.setWidth(it.w);
            w.visible = true;
            a.bound.add(w);
        }
        if (hide) for (ClickableWidget w : ws) if (!a.bound.contains(w)) w.visible = false;
    }

    private static void drawPlain(Active a, DrawContext ctx, int mx, int my, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        a.env.mx = mx; a.env.my = my;
        UiRuntime.draw(ctx, mc.textRenderer, a.g, a.lay, a.env, a.st);
        // кнопки игры рисуем поверх наших панелей, чтобы фон их не закрывал
        for (ClickableWidget w : a.bound) w.render(ctx, mx, my, delta);
    }

    // ------------------------------------------------------------------ окна со слотами (вызывается миксином)

    /** Считает раскладку и расставляет слоты. Возвращает true, если окно сейчас оформлено скином. */
    public static boolean prepare(HandledScreen<?> hs) {
        Active a = ACTIVE.get(hs);
        if (a == null || a.failed) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        Map<String, List<Slot>> groups = UiScreens.groups(hs.getScreenHandler().slots);
        UiRuntime.Env env = a.env;
        env.sw = hs.width; env.sh = hs.height;
        env.textW = mc.textRenderer::getWidth;
        env.styledW = UiText::width;
        env.vars = new UiVars(hs.getTitle().getString(), 0);
        env.dim = false;
        env.counts.clear();
        for (Map.Entry<String, List<Slot>> e : groups.entrySet()) env.counts.put(e.getKey(), e.getValue().size());
        a.lay = UiRuntime.layout(a.g, env);
        a.bgDrawn = false;
        a.prepared = true;

        // всё, что скин не показал, уводим за экран, а показанное ставим по ячейкам (те же точки считает редактор)
        for (List<Slot> l : groups.values()) for (Slot s : l) place(s, -10000, -10000);
        for (UiSlotPlan.Cell c : UiSlotPlan.cells(a.lay)) {
            List<Slot> list = groups.get(c.group());
            if (list != null && c.index() < list.size()) place(list.get(c.index()), c.slotX(), c.slotY());
        }
        return true;
    }

    /** Вызывается в конце кадра. true — скин не смог подменить фон и выключен на этом окне (миксин вернёт поля окна). */
    public static boolean afterRender(HandledScreen<?> hs) {
        Active a = ACTIVE.get(hs);
        if (a == null || a.failed || !a.prepared) return false;
        a.prepared = false;
        if (a.bgDrawn) return false;
        a.failed = true;
        restoreSlots(hs);
        Toasts.push("Скин окна не применился на этой версии игры — показано обычное окно");
        return true;
    }

    private static final Map<Slot, int[]> ORIG = new WeakHashMap<>();

    private static void place(Slot s, int x, int y) {
        ORIG.computeIfAbsent(s, k -> new int[]{k.x, k.y});
        SlotAccessor acc = (SlotAccessor) s;
        acc.ocl$setX(x);
        acc.ocl$setY(y);
    }

    /** Вернуть слотам окна их настоящие координаты. */
    public static void restoreSlots(HandledScreen<?> hs) {
        for (Slot s : hs.getScreenHandler().slots) {
            int[] o = ORIG.remove(s);
            if (o == null) continue;
            SlotAccessor acc = (SlotAccessor) s;
            acc.ocl$setX(o[0]);
            acc.ocl$setY(o[1]);
        }
    }

    /** Рисует скин вместо фона окна. false — окно без скина, пусть рисует игра. */
    public static boolean drawBackground(HandledScreen<?> hs, DrawContext ctx, int mx, int my) {
        Active a = ACTIVE.get(hs);
        if (a == null || a.failed) return false;
        a.env.mx = mx; a.env.my = my;
        UiRuntime.draw(ctx, MinecraftClient.getInstance().textRenderer, a.g, a.lay, a.env, a.st);
        a.bgDrawn = true;
        return true;
    }
}
