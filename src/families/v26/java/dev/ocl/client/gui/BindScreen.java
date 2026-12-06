package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.BindManager;
import dev.ocl.client.util.KeyConflicts;
import dev.ocl.client.util.GLFW;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Меню биндов: команда или предмет → клавиша и/или колесо. */
public class BindScreen extends OclScreen {
    private static final int PER = 7;

    private final Screen parent;
    private int page;
    private BindManager.Bind listening;
    private String warning;
    private final Map<BindManager.Bind, Button> keyButtons = new LinkedHashMap<>();

    public BindScreen(Screen parent) {
        super(Component.literal("Биндер"));
        this.parent = parent;
    }

    private int[] layout() {
        int w = Math.min(width - 16, 560);
        int x0 = (width - w) / 2;
        int rem = w - 278;
        int nameW = Math.max(40, rem * 3 / 10), valW = Math.max(60, rem - nameW);
        int nameX = x0 + 24;
        int typeX = nameX + nameW + 4;
        int valX = typeX + 68;
        int keyX = valX + valW + 4;
        int wheelX = keyX + 74;
        int handX = wheelX + 60;
        int delX = handX + 24;
        return new int[]{x0, nameX, nameW, typeX, valX, valW, keyX, wheelX, handX, delX, w};
    }

    @Override
    protected void init() {
        keyButtons.clear();
        List<BindManager.Bind> list = BindManager.all();
        int pages = Math.max(1, (list.size() + PER - 1) / PER);
        page = Math.max(0, Math.min(page, pages - 1));
        int[] L = layout();

        for (int i = 0; i < PER; i++) {
            int idx = page * PER + i;
            if (idx >= list.size()) break;
            BindManager.Bind b = list.get(idx);
            int y = 58 + i * 24;

            EditBox name = new EditBox(font, L[1], y, L[2], 18, Component.empty());
            name.setMaxLength(32);
            name.setHint(Component.literal("Название"));
            name.setValue(b.name == null ? "" : b.name);
            name.setResponder(s -> b.name = s);
            addRenderableWidget(name);

            addRenderableWidget(Button.builder(Component.literal(b.isItem() ? "Предмет" : b.isFunction() ? "Функция" : "Команда"), btn -> {
                b.type = b.isItem() ? BindManager.FUNCTION : b.isFunction() ? BindManager.COMMAND : BindManager.ITEM;
                rebuildWidgets();
            }).bounds(L[3], y - 1, 64, 20).build());

            EditBox val = new EditBox(font, L[4], y, L[5], 18, Component.empty());
            val.setMaxLength(256);
            val.setHint(Component.literal(b.isItem() ? "golden_apple" : b.isFunction() ? "название функции, например Fullbright" : "/home  (несколько: /a ;; /b)"));
            val.setValue(b.value == null ? "" : b.value);
            val.setResponder(s -> b.value = s);
            addRenderableWidget(val);

            Button kb = Button.builder(Component.literal(BindManager.keyName(b.key)), btn -> listening = b)
                    .bounds(L[6], y - 1, 70, 20).build();
            keyButtons.put(b, kb);
            addRenderableWidget(kb);

            addRenderableWidget(Button.builder(Component.literal(b.wheel ? "Колесо ✓" : "Колесо ✗"), btn -> {
                b.wheel = !b.wheel;
                btn.setMessage(Component.literal(b.wheel ? "Колесо ✓" : "Колесо ✗"));
            }).bounds(L[7], y - 1, 56, 20).build());

            if (b.isItem()) {
                addRenderableWidget(Button.builder(Component.literal("✋"), btn -> {
                    if (minecraft != null && minecraft.player != null && !minecraft.player.getMainHandItem().isEmpty()) {
                        b.value = BuiltInRegistries.ITEM.getKey(minecraft.player.getMainHandItem().getItem()).toString();
                        rebuildWidgets();
                    }
                }).bounds(L[8], y - 1, 20, 20).build());
            }

            addRenderableWidget(Button.builder(Component.literal("×"), btn -> {
                list.remove(b);
                rebuildWidgets();
            }).bounds(L[9], y - 1, 20, 20).build());
        }

        int by = 58 + PER * 24 + 6;
        addRenderableWidget(Button.builder(Component.literal("+ Добавить"), btn -> {
            list.add(new BindManager.Bind());
            page = (list.size() - 1) / PER;
            rebuildWidgets();
        }).bounds(L[0], by, 90, 20).build());
        Button prevB = addRenderableWidget(Button.builder(Component.literal("◀"), btn -> { page--; rebuildWidgets(); })
                .bounds(L[0] + 96, by, 24, 20).build());
        prevB.active = page > 0;
        Button nextB = addRenderableWidget(Button.builder(Component.literal("▶"), btn -> { page++; rebuildWidgets(); })
                .bounds(L[0] + 124, by, 24, 20).build());
        nextB.active = page < pages - 1;
        addRenderableWidget(Button.builder(Component.literal("Клавиатура"), btn -> {
            BindManager.save();
            if (minecraft != null) Mc26.setScreen(new BindKeyboardScreen(parent));
        }).bounds(L[0] + 154, by, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), btn -> onClose())
                .bounds(L[0] + L[10] - 90, by, 90, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        for (Map.Entry<BindManager.Bind, Button> e : keyButtons.entrySet()) {
            e.getValue().setMessage(Component.literal(listening == e.getKey() ? "..." : BindManager.keyName(e.getKey().key)));
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        int[] L = layout();
        ctx.text(font, getTitle(), L[0], 10, Theme.TEXT, true);
        ctx.text(font, "Команда: /home или текст чата. Предмет: id (golden_apple) — берётся из хотбара, если он там есть.",
                L[0], 24, Theme.TEXT_DIM, false);
        ctx.text(font, "Клавиша: нажми кнопку, затем клавишу (Backspace — очистить, Esc — отмена). Колесо: открывается по V.",
                L[0], 35, Theme.TEXT_DIM, false);
        ctx.text(font, "Название", L[1], 47, Theme.TEXT_DIM, false);
        ctx.text(font, "Что выполнить", L[4], 47, Theme.TEXT_DIM, false);
        ctx.text(font, "Клавиша", L[6], 47, Theme.TEXT_DIM, false);

        List<BindManager.Bind> list = BindManager.all();
        for (int i = 0; i < PER; i++) {
            int idx = page * PER + i;
            if (idx >= list.size()) break;
            BindManager.Bind b = list.get(idx);
            int y = 58 + i * 24;
            ItemStack icon = BindManager.icon(b);
            if (!icon.isEmpty()) ctx.item(icon, L[0] + 2, y);
            else if (b.isItem()) ctx.text(font, "?", L[0] + 7, y + 5, 0xFFFF5555, false);
            else ctx.text(font, "/", L[0] + 7, y + 5, Theme.TEXT_DIM, false);
        }
        if (warning != null) {
            ctx.text(font, font.plainSubstrByWidth(warning, L[10]), L[0], Math.min(58 + PER * 24 + 32, height - 12), 0xFFFFB347, false);
        }
        int pages = Math.max(1, (list.size() + PER - 1) / PER);
        ctx.text(font, (page + 1) + " / " + pages, L[0] + 250, 58 + PER * 24 + 12, Theme.TEXT_DIM, false);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int keyCode = oclKey.key(); int scanCode = 0; int modifiers = oclKey.modifiers();
        if (listening != null) {
            if (keyCode != GLFW.GLFW_KEY_ESCAPE) {
                listening.key = keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE ? -1 : keyCode;
                warning = KeyConflicts.warning(listening.key, listening);
            }
            listening = null;
            return true;
        }
        return super.keyPressed(oclKey);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (listening != null) {
            if (button >= 2) {
                listening.key = BindManager.MOUSE_BASE + button;
                warning = KeyConflicts.warning(listening.key, listening);
                listening = null;
                return true;
            }
            listening = null; // клик по интерфейсу отменяет ожидание клавиши
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public void onClose() {
        BindManager.save();
        if (minecraft != null) Mc26.setScreen(parent);
    }
}
