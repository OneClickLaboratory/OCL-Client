package dev.ocl.client.gui;

import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.BindDispatcher;
import dev.ocl.client.util.BindManager;
import dev.ocl.client.util.BindTrigger;
import dev.ocl.client.util.KeyActions;
import dev.ocl.client.util.KeyConflicts;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Клавиатура биндов: рисует клавиатуру, по клику на клавишу открывается панель, где ей назначают
 * текст/команду, функцию (включить-выключить) или предмет хотбара. Клавиши с биндами подсвечены.
 * Открывается: клавишей меню биндов (K), кнопкой в настройках «Биндер» и иконкой «Клавиатура биндов» в главном меню.
 */
public class BindKeyboardScreen extends OclScreen {
    private record Key(String label, int code, float x, float y, float w) {}

    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int NONE = -2;
    private static final int MODE_TEXT = 0, MODE_FUNC = 1, MODE_ITEM = 2;
    private static final int EH = 170;          // высота панели
    private static final int FREE = 0xFF24402B, FREE_HOV = 0xFF2E4F37;   // свободная клавиша — слегка зелёная
    private static final int BUSY = 0xFF45262B, BUSY_HOV = 0xFF59323A;   // занятая — слегка красная
    private static final int LIST_ROWS = 4, LIST_ROW_H = 12;
    private static final float KB_W = 18.5f;    // ширина клавиатуры в «клавишах»
    private static final float KB_H = 6.5f;

    private final Screen parent;
    private final List<Key> keys = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();

    private int selKey = NONE;
    private int mode = MODE_TEXT;
    private boolean wheel;
    private BindTrigger trigger = BindTrigger.PRESS;
    private String panelTip;
    private String picked;
    private String msg;
    private String conflict;
    private double funcScroll;
    private TextFieldWidget input;

    private float unit;
    private int top, panelX, panelY, panelW, leftW, kbX, kbY;

    public BindKeyboardScreen(Screen parent) {
        super(Text.literal("Клавиатура биндов"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    // ============================================================ раскладка

    private void k(String label, int code, float x, float y, float w) { keys.add(new Key(label, code, x, y, w)); }

    private void buildKeys() {
        keys.clear();
        // ряд 0: Esc и F1–F12
        k("Esc", GLFW.GLFW_KEY_ESCAPE, 0, 0, 1);
        float fx = 2;
        for (int i = 0; i < 12; i++) {
            if (i == 4 || i == 8) fx += 0.5f;
            k("F" + (i + 1), GLFW.GLFW_KEY_F1 + i, fx, 0, 1);
            fx += 1;
        }
        // ряд 1
        float x = 0, y = 1.5f;
        k("`", GLFW.GLFW_KEY_GRAVE_ACCENT, x, y, 1); x += 1;
        for (int i = 1; i <= 9; i++) { k(String.valueOf(i), GLFW.GLFW_KEY_0 + i, x, y, 1); x += 1; }
        k("0", GLFW.GLFW_KEY_0, x, y, 1); x += 1;
        k("-", GLFW.GLFW_KEY_MINUS, x, y, 1); x += 1;
        k("=", GLFW.GLFW_KEY_EQUAL, x, y, 1); x += 1;
        k("Bksp", GLFW.GLFW_KEY_BACKSPACE, x, y, 2);
        // ряд 2
        x = 0; y = 2.5f;
        k("Tab", GLFW.GLFW_KEY_TAB, x, y, 1.5f); x += 1.5f;
        for (char ch : "QWERTYUIOP".toCharArray()) { k(String.valueOf(ch), GLFW.GLFW_KEY_A + (ch - 'A'), x, y, 1); x += 1; }
        k("[", GLFW.GLFW_KEY_LEFT_BRACKET, x, y, 1); x += 1;
        k("]", GLFW.GLFW_KEY_RIGHT_BRACKET, x, y, 1); x += 1;
        k("\\", GLFW.GLFW_KEY_BACKSLASH, x, y, 1.5f);
        // ряд 3
        x = 0; y = 3.5f;
        k("Caps", GLFW.GLFW_KEY_CAPS_LOCK, x, y, 1.75f); x += 1.75f;
        for (char ch : "ASDFGHJKL".toCharArray()) { k(String.valueOf(ch), GLFW.GLFW_KEY_A + (ch - 'A'), x, y, 1); x += 1; }
        k(";", GLFW.GLFW_KEY_SEMICOLON, x, y, 1); x += 1;
        k("'", GLFW.GLFW_KEY_APOSTROPHE, x, y, 1); x += 1;
        k("Enter", GLFW.GLFW_KEY_ENTER, x, y, 2.25f);
        // ряд 4
        x = 0; y = 4.5f;
        k("Shift", GLFW.GLFW_KEY_LEFT_SHIFT, x, y, 2.25f); x += 2.25f;
        for (char ch : "ZXCVBNM".toCharArray()) { k(String.valueOf(ch), GLFW.GLFW_KEY_A + (ch - 'A'), x, y, 1); x += 1; }
        k(",", GLFW.GLFW_KEY_COMMA, x, y, 1); x += 1;
        k(".", GLFW.GLFW_KEY_PERIOD, x, y, 1); x += 1;
        k("/", GLFW.GLFW_KEY_SLASH, x, y, 1); x += 1;
        k("Shift", GLFW.GLFW_KEY_RIGHT_SHIFT, x, y, 2.75f);
        // ряд 5
        x = 0; y = 5.5f;
        k("Ctrl", GLFW.GLFW_KEY_LEFT_CONTROL, x, y, 1.25f); x += 1.25f;
        k("Win", GLFW.GLFW_KEY_LEFT_SUPER, x, y, 1.25f); x += 1.25f;
        k("Alt", GLFW.GLFW_KEY_LEFT_ALT, x, y, 1.25f); x += 1.25f;
        k("Пробел", GLFW.GLFW_KEY_SPACE, x, y, 6.25f); x += 6.25f;
        k("Alt", GLFW.GLFW_KEY_RIGHT_ALT, x, y, 1.25f); x += 1.25f;
        k("Win", GLFW.GLFW_KEY_RIGHT_SUPER, x, y, 1.25f); x += 1.25f;
        k("Menu", GLFW.GLFW_KEY_MENU, x, y, 1.25f); x += 1.25f;
        k("Ctrl", GLFW.GLFW_KEY_RIGHT_CONTROL, x, y, 1.25f);
        // правый блок
        float rx = 15.5f;
        k("М3", BindManager.MOUSE_BASE + 2, rx, 0, 1);
        k("М4", BindManager.MOUSE_BASE + 3, rx + 1, 0, 1);
        k("М5", BindManager.MOUSE_BASE + 4, rx + 2, 0, 1);
        k("Ins", GLFW.GLFW_KEY_INSERT, rx, 1.5f, 1);
        k("Home", GLFW.GLFW_KEY_HOME, rx + 1, 1.5f, 1);
        k("PgUp", GLFW.GLFW_KEY_PAGE_UP, rx + 2, 1.5f, 1);
        k("Del", GLFW.GLFW_KEY_DELETE, rx, 2.5f, 1);
        k("End", GLFW.GLFW_KEY_END, rx + 1, 2.5f, 1);
        k("PgDn", GLFW.GLFW_KEY_PAGE_DOWN, rx + 2, 2.5f, 1);
        k("▴", GLFW.GLFW_KEY_UP, rx + 1, 4.5f, 1);
        k("◀", GLFW.GLFW_KEY_LEFT, rx, 5.5f, 1);
        k("▾", GLFW.GLFW_KEY_DOWN, rx + 1, 5.5f, 1);
        k("▶", GLFW.GLFW_KEY_RIGHT, rx + 2, 5.5f, 1);
    }

    @Override
    protected void init() {
        String keep = input == null ? "" : input.getText();
        buildKeys();
        float byW = (width - 16) / KB_W;
        float byH = (height - 18 - EH - 8 - 8 - 24 - 8) / KB_H;
        unit = Math.max(13f, Math.min(28f, Math.min(byW, byH)));
        int kw = Math.round(KB_W * unit);
        int total = 18 + EH + 8 + Math.round(KB_H * unit) + 8 + 20;
        top = Math.max(4, (height - total) / 2);
        panelX = (width - kw) / 2;
        panelW = kw;
        panelY = top + 18;
        leftW = Math.min(panelW - 140, Math.max(230, panelW * 6 / 10));
        kbX = panelX;
        kbY = panelY + EH + 8;

        input = new TextFieldWidget(textRenderer, panelX + 10, panelY + 44, leftW - 20 - 22, 18, Text.empty());
        input.setMaxLength(256);
        input.setChangedListener(s -> { if (mode == MODE_FUNC) funcScroll = 0; });
        input.setText(keep);
        addDrawableChild(input);
        refreshInput();
    }

    private void refreshInput() {
        if (input == null) return;
        input.visible = selKey != NONE;
        input.active = selKey != NONE;
        input.setPlaceholder(Text.literal(switch (mode) {
            case MODE_FUNC -> "Поиск функции…";
            case MODE_ITEM -> "golden_apple";
            default -> "Текст чата или /команда";
        }));
        if (selKey == NONE) input.setFocused(false);
    }

    private void select(int code) {
        selKey = code;
        msg = null;
        picked = null;
        funcScroll = 0;
        conflict = KeyConflicts.findExternal(code);
        if (conflict != null) conflict = "Занята: " + conflict;
        input.setText("");
        refreshInput();
        input.setFocused(true);
        setFocused(input);
    }

    private void setMode(int m) {
        mode = m;
        picked = null;
        msg = null;
        funcScroll = 0;
        input.setText("");
        refreshInput();
        input.setFocused(true);
        setFocused(input);
    }

    // ============================================================ действия

    private void add() {
        if (selKey == NONE) return;
        String v;
        String type;
        if (mode == MODE_FUNC) {
            v = picked;
            type = BindManager.FUNCTION;
            if (v == null) { msg = "Выбери функцию из списка"; return; }
        } else {
            v = input.getText().trim();
            type = mode == MODE_ITEM ? BindManager.ITEM : BindManager.COMMAND;
            if (v.isEmpty()) { msg = mode == MODE_ITEM ? "Введи id предмета" : "Введи текст или команду"; return; }
            if (mode == MODE_ITEM && BindManager.item(v) == null) { msg = "Неизвестный предмет: " + v; return; }
        }
        BindManager.Bind b = new BindManager.Bind();
        b.key = selKey;
        b.type = type;
        b.value = v;
        b.wheel = wheel;
        b.trigger = trigger.id;
        BindManager.all().add(b);
        BindManager.save();
        input.setText("");
        picked = null;
        msg = null;
    }

    private void remove(BindManager.Bind b) {
        BindManager.all().remove(b);
        BindManager.save();
    }

    private static String typeTag(BindManager.Bind b) {
        return b.isItem() ? "Предмет" : b.isFunction() ? "Функция" : "Текст";
    }

    private static int typeColor(BindManager.Bind b) {
        return b.isItem() ? 0xFFFFB347 : b.isFunction() ? 0xFF6BE08A : Theme.ACCENT;
    }

    // ============================================================ отрисовка

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(): ванильный блюр размывал бы уже нарисованное
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        hits.clear();
        ctx.fill(0, 0, width, height, 0xB0000000);
        ctx.drawText(textRenderer, "Клавиатура биндов", panelX, top + 4, Theme.TEXT, true);
        String sub = "Клик по клавише — назначить текст, функцию или предмет · красные заняты, зелёные свободны";
        ctx.drawText(textRenderer, sub, panelX + panelW - textRenderer.getWidth(sub), top + 5, Theme.TEXT_DIM, false);

        KeyActions.Snapshot snap = KeyActions.snapshot(true);   // бинды, функции, управление Minecraft и модов

        panelTip = null;
        drawPanel(ctx, mx, my, snap);
        String tip = drawKeyboard(ctx, mx, my, snap);
        if (tip == null) tip = panelTip;

        int by = kbY + Math.round(KB_H * unit) + 8;
        button(ctx, kbX, by, 110, 18, "Список биндов", mx, my, () -> {
            BindManager.save();
            if (client != null) client.setScreen(new BindScreen(parent));
        });
        button(ctx, kbX + panelW - 90, by, 90, 18, "Готово", mx, my, this::close);

        super.render(ctx, mx, my, delta);
        if (tip != null) Render2D.tooltip(ctx, textRenderer, tip, mx, my, width);
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String t, int mx, int my, Runnable run) {
        boolean hov = in(mx, my, x, y, w, h);
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2 + 1, Theme.TEXT, false);
        hits.add(new Hit(x, y, w, h, run));
    }

    private String drawKeyboard(DrawContext ctx, int mx, int my, KeyActions.Snapshot snap) {
        String tip = null;
        for (Key kk : keys) {
            int x = kbX + Math.round(kk.x() * unit), y = kbY + Math.round(kk.y() * unit);
            int w = Math.round(kk.w() * unit) - 2, h = Math.round(unit) - 2;
            List<KeyActions.Item> items = snap.on(kk.code());
            boolean busy = !items.isEmpty();
            boolean sel = kk.code() == selKey, hov = in(mx, my, x, y, w, h);
            int bg = sel ? Theme.ACCENT : busy ? (hov ? BUSY_HOV : BUSY) : (hov ? FREE_HOV : FREE);
            Render2D.round(ctx, x, y, w, h, bg);
            if (hov && !sel) Render2D.outline(ctx, x, y, w, h, Theme.ACCENT);
            String lab = textRenderer.trimToWidth(kk.label(), w - 2);
            ctx.drawText(textRenderer, lab, x + (w - textRenderer.getWidth(lab)) / 2, y + (h - 8) / 2 + 1,
                    sel || busy ? Theme.TEXT : 0xFFB4C8B9, false);
            if (items.size() > 1) ctx.drawText(textRenderer, String.valueOf(items.size()), x + 3, y + 2, 0xFFFFD84A, false);
            boolean radial = snap.needsChoice(kk.code()) && BindDispatcher.radialEnabled(kk.code());
            if (radial) ctx.fill(x + w - 6, y + h - 6, x + w - 3, y + h - 3, 0xFF5CD6FF);   // голубая точка — на клавише выбор через колесо
            hits.add(new Hit(x, y, w, h, () -> select(kk.code())));
            if (hov) {
                String kn = BindManager.keyName(kk.code());
                if (!busy) {
                    tip = kn + " — свободна";
                } else {
                    KeyActions.Item f = items.get(0);
                    tip = kn + ": " + trim(f.label(), 30) + (items.size() > 1 ? " (+" + (items.size() - 1) + ")" : "")
                            + (radial ? " · колесо выбора" : "");
                }
            }
        }
        return tip;
    }

    private static String trim(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n - 1) + "…";
    }

    private void drawPanel(DrawContext ctx, int mx, int my, KeyActions.Snapshot snap) {
        Render2D.round(ctx, panelX, panelY, panelW, EH, Theme.bg());
        if (selKey == NONE) {
            String a = "Выбери клавишу на клавиатуре ниже";
            String b = "Красные клавиши заняты (бинды, функции, управление игры), зелёные свободны; число — сколько там действий";
            String c = "Голубая точка — на клавише несколько действий, при нажатии откроется колесо выбора";
            ctx.drawText(textRenderer, a, panelX + (panelW - textRenderer.getWidth(a)) / 2, panelY + EH / 2 - 18, Theme.TEXT, false);
            ctx.drawText(textRenderer, b, panelX + (panelW - textRenderer.getWidth(b)) / 2, panelY + EH / 2 - 4, Theme.TEXT_DIM, false);
            ctx.drawText(textRenderer, c, panelX + (panelW - textRenderer.getWidth(c)) / 2, panelY + EH / 2 + 8, Theme.TEXT_DIM, false);
            return;
        }

        // заголовок
        String kn = BindManager.keyName(selKey);
        String head = "Клавиша: " + kn;
        int hw = textRenderer.getWidth(head) + 14;
        Render2D.round(ctx, panelX + 10, panelY + 6, hw, 14, Theme.ACCENT);
        ctx.drawText(textRenderer, head, panelX + 17, panelY + 9, Theme.TEXT, false);
        String note = msg != null ? msg : conflict;
        if (note != null) {
            int room = leftW - 20 - hw - 8;
            ctx.drawText(textRenderer, textRenderer.trimToWidth(note, Math.max(20, room)), panelX + 10 + hw + 8, panelY + 9, 0xFFFFB347, false);
        }

        // вкладки режима
        String[] tabs = {"Текст", "Функция", "Предмет"};
        for (int i = 0; i < 3; i++) {
            int tx = panelX + 10 + i * 68, ty = panelY + 24, tw = 64;
            boolean s = mode == i, hov = in(mx, my, tx, ty, tw, 16);
            Render2D.round(ctx, tx, ty, tw, 16, s ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD);
            ctx.drawText(textRenderer, tabs[i], tx + (tw - textRenderer.getWidth(tabs[i])) / 2, ty + 4, s ? Theme.TEXT : Theme.TEXT_DIM, false);
            int idx = i;
            hits.add(new Hit(tx, ty, tw, 16, () -> setMode(idx)));
        }

        int lx = panelX + 10, lw = leftW - 20;
        int ly = panelY + 66;
        if (mode == MODE_TEXT) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth("Отправится в чат. Команда: /home. Несколько: /a ;; /b", lw), lx, ly, Theme.TEXT_DIM, false);
        } else if (mode == MODE_ITEM) {
            ItemStack ic = BindManager.icon(itemProbe());
            int ix = input.getX() + input.getWidth() + 4;
            if (!ic.isEmpty()) ctx.drawItem(ic, ix, panelY + 45);
            else ctx.drawText(textRenderer, "?", ix + 5, panelY + 49, Theme.TEXT_DIM, false);
            ctx.drawText(textRenderer, "id предмета; сработает, если он есть в хотбаре", lx, ly, Theme.TEXT_DIM, false);
            button(ctx, lx, ly + 14, 120, 14, "✋ Взять из руки", mx, my, () -> {
                if (client != null && client.player != null && !client.player.getMainHandStack().isEmpty()) {
                    input.setText(Registries.ITEM.getId(client.player.getMainHandStack().getItem()).toString());
                }
            });
        } else {
            drawFuncList(ctx, mx, my, lx, ly, lw);
        }

        // когда срабатывает: нажатие / зажатие / двойное / отжатие
        int cy = panelY + EH - 48;
        int gap = 3, cw = (lw - gap * 3) / 4;
        for (int i = 0; i < 4; i++) {
            BindTrigger t = BindTrigger.values()[i];
            int cx = lx + i * (cw + gap);
            boolean s = trigger == t, hov = in(mx, my, cx, cy, cw, 16);
            Render2D.round(ctx, cx, cy, cw, 16, s ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD);
            String tl = textRenderer.trimToWidth(t.label, cw - 2);
            ctx.drawText(textRenderer, tl, cx + (cw - textRenderer.getWidth(tl)) / 2, cy + 4, s ? Theme.TEXT : Theme.TEXT_DIM, false);
            hits.add(new Hit(cx, cy, cw, 16, () -> trigger = t));
            if (hov) panelTip = "Новый бинд сработает: " + t.full.toLowerCase();
        }

        // нижний ряд: колесо V, колесо выбора на клавише, добавить
        int bY = panelY + EH - 24;
        int addW = 64, tw2 = (lw - addW - 8) / 2;
        boolean wh = in(mx, my, lx, bY, tw2, 16);
        Render2D.round(ctx, lx, bY, tw2, 16, wh ? Theme.CARD_HI : Theme.CARD);
        String wl = textRenderer.trimToWidth(wheel ? "В колесо V ✓" : "В колесо V ✗", tw2 - 2);
        ctx.drawText(textRenderer, wl, lx + (tw2 - textRenderer.getWidth(wl)) / 2, bY + 4, wheel ? Theme.TEXT : Theme.TEXT_DIM, false);
        hits.add(new Hit(lx, bY, tw2, 16, () -> wheel = !wheel));
        if (wh) panelTip = "Показывать этот бинд в общем колесе (клавиша V)";

        int rx2 = lx + tw2 + 4;
        boolean radialOn = BindDispatcher.radialEnabled(selKey);
        boolean rh = in(mx, my, rx2, bY, tw2, 16);
        Render2D.round(ctx, rx2, bY, tw2, 16, rh ? Theme.CARD_HI : Theme.CARD);
        String rl = textRenderer.trimToWidth(radialOn ? "Выбор на клавише ✓" : "Выбор на клавише ✗", tw2 - 2);
        ctx.drawText(textRenderer, rl, rx2 + (tw2 - textRenderer.getWidth(rl)) / 2, bY + 4, radialOn ? Theme.TEXT : Theme.TEXT_DIM, false);
        int key = selKey;
        hits.add(new Hit(rx2, bY, tw2, 16, () -> BindDispatcher.setRadial(key, !BindDispatcher.radialEnabled(key))));
        if (rh) panelTip = radialOn
                ? "Если на клавише несколько действий с одним событием — откроется колесо выбора. Нажми, чтобы выключить: выполнятся все сразу"
                : "Колесо выбора выключено: все действия клавиши выполняются сразу. Нажми, чтобы включить";

        button(ctx, lx + lw - addW, bY, addW, 16, "+ Добавить", mx, my, this::add);

        // разделитель и список всех действий клавиши
        ctx.fill(panelX + leftW, panelY + 8, panelX + leftW + 1, panelY + EH - 8, 0x22FFFFFF);
        List<KeyActions.Item> bl = snap.on(selKey);
        int rx = panelX + leftW + 10, rw = panelW - leftW - 20;
        String listHead = "Всё на клавише (" + bl.size() + ")";
        ctx.drawText(textRenderer, listHead, rx, panelY + 9, Theme.TEXT_DIM, false);
        if (snap.needsChoice(selKey)) {
            String rt = radialOn ? "колесо выбора" : "колесо выкл";
            ctx.drawText(textRenderer, rt, rx + rw - textRenderer.getWidth(rt), panelY + 9, radialOn ? 0xFF5CD6FF : 0xFF6E6E78, false);
        }
        if (bl.isEmpty()) {
            ctx.drawText(textRenderer, "Свободна — на ней пока ничего нет", rx, panelY + 28, 0xFF6EBF86, false);
        }
        int maxRows = (EH - 30 - 6) / 16;
        for (int i = 0; i < bl.size() && i < maxRows; i++) {
            KeyActions.Item it = bl.get(i);
            int ry = panelY + 24 + i * 16;
            boolean hov = in(mx, my, rx, ry, rw, 14);
            Render2D.round(ctx, rx, ry, rw, 14, hov ? Theme.CARD_HI : Theme.CARD);
            ctx.fill(rx, ry + 2, rx + 2, ry + 12, it.color());

            // справа: для бинда — «когда» (клик меняет) и ×, для остальных — кто владелец
            int right = rx + rw - 4;
            if (it.removable()) {
                int xx = rx + rw - 14;
                boolean xh = in(mx, my, xx, ry, 14, 14);
                ctx.drawText(textRenderer, "×", xx + 4, ry + 3, xh ? 0xFFFF6B6B : Theme.TEXT_DIM, false);
                BindManager.Bind b = it.bind;
                hits.add(new Hit(xx, ry, 14, 14, () -> remove(b)));
                BindTrigger bt = it.trigger();
                int tgW = textRenderer.getWidth(bt.label) + 6;
                int tgX = xx - tgW - 2;
                boolean th = in(mx, my, tgX, ry, tgW, 14);
                Render2D.round(ctx, tgX, ry + 1, tgW, 12, th ? Theme.ACCENT : 0x33FFFFFF);
                ctx.drawText(textRenderer, bt.label, tgX + 3, ry + 3, th ? Theme.TEXT : Theme.TEXT_DIM, false);
                hits.add(new Hit(tgX, ry, tgW, 14, () -> { b.trigger = bt.next().id; BindManager.save(); }));
                if (th) panelTip = "Срабатывает: " + bt.full.toLowerCase() + " — клик, чтобы сменить";
                right = tgX - 4;
            } else {
                String ow = textRenderer.trimToWidth(it.owner(), Math.max(30, rw / 3));
                ctx.drawText(textRenderer, ow, rx + rw - 4 - textRenderer.getWidth(ow), ry + 3, 0xFF6E6E78, false);
                right = rx + rw - 8 - textRenderer.getWidth(ow);
            }
            String v = it.label();
            ctx.drawText(textRenderer, textRenderer.trimToWidth(v, Math.max(10, right - (rx + 6))), rx + 6, ry + 3, Theme.TEXT, false);
        }
        if (bl.size() > maxRows) {
            ctx.drawText(textRenderer, "…ещё " + (bl.size() - maxRows) + " (см. «Список биндов»)", rx, panelY + 24 + maxRows * 16, 0xFF6E6E78, false);
        }
    }

    private BindManager.Bind itemProbe() {
        BindManager.Bind p = new BindManager.Bind();
        p.type = BindManager.ITEM;
        p.value = input.getText();
        return p;
    }

    private List<String> filteredModules() {
        String q = input.getText().trim().toLowerCase();
        List<String> r = new ArrayList<>();
        for (Module m : ModuleManager.all()) if (q.isEmpty() || m.name.toLowerCase().contains(q)) r.add(m.name);
        r.sort(String::compareToIgnoreCase);
        return r;
    }

    private int listX, listY, listW;

    private void drawFuncList(DrawContext ctx, int mx, int my, int x, int y, int w) {
        listX = x; listY = y; listW = w;
        List<String> names = filteredModules();
        int h = LIST_ROWS * LIST_ROW_H;
        double max = Math.max(0, names.size() * LIST_ROW_H - h);
        funcScroll = Math.max(0, Math.min(max, funcScroll));
        Render2D.round(ctx, x, y, w, h, 0x40000000);
        ctx.enableScissor(x, y, x + w, y + h);
        if (names.isEmpty()) ctx.drawText(textRenderer, "Ничего не найдено", x + 4, y + 2, Theme.TEXT_DIM, false);
        int ry = y - (int) funcScroll;
        for (String n : names) {
            if (ry + LIST_ROW_H > y && ry < y + h) {
                boolean sel = n.equals(picked);
                int ct = Math.max(ry, y), cb = Math.min(ry + LIST_ROW_H, y + h);
                boolean hov = mx >= x && mx < x + w && my >= ct && my < cb;
                if (sel || hov) ctx.fill(x, ry, x + w, ry + LIST_ROW_H, sel ? Theme.ACCENT : Theme.CARD_HI);
                ctx.drawText(textRenderer, textRenderer.trimToWidth(n, w - 16), x + 4, ry + 2, sel ? Theme.TEXT : 0xFFB4B4BE, false);
                Module m = BindManager.module(n);
                if (m != null && m.isEnabled()) ctx.fill(x + w - 8, ry + 4, x + w - 4, ry + 8, 0xFF50E070);
                hits.add(new Hit(x, ct, w, cb - ct, () -> picked = n));
            }
            ry += LIST_ROW_H;
        }
        ctx.disableScissor();
    }

    // ============================================================ ввод

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (input != null && input.isFocused()) {
                input.setFocused(false);
                setFocused(null);
            } else {
                close();
            }
            return true;
        }
        if (input != null && input.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            add();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (Hit h : hits) {
                if (h.in(mx, my)) {
                    h.run().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (selKey != NONE && mode == MODE_FUNC
                && mx >= listX && mx < listX + listW && my >= listY && my < listY + LIST_ROWS * LIST_ROW_H) {
            funcScroll -= vertical * LIST_ROW_H;
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public void close() {
        BindManager.save();
        if (client != null) client.setScreen(parent);
    }
}
