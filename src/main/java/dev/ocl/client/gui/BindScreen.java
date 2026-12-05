package dev.ocl.client.gui;

import dev.ocl.client.util.BindManager;
import dev.ocl.client.util.KeyConflicts;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Меню биндов: команда или предмет → клавиша и/или колесо. */
public class BindScreen extends OclScreen {
    private static final int PER = 7;

    private final Screen parent;
    private int page;
    private BindManager.Bind listening;
    private String warning;
    private final Map<BindManager.Bind, ButtonWidget> keyButtons = new LinkedHashMap<>();

    public BindScreen(Screen parent) {
        super(Text.literal("Биндер"));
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

            TextFieldWidget name = new TextFieldWidget(textRenderer, L[1], y, L[2], 18, Text.empty());
            name.setMaxLength(32);
            name.setPlaceholder(Text.literal("Название"));
            name.setText(b.name == null ? "" : b.name);
            name.setChangedListener(s -> b.name = s);
            addDrawableChild(name);

            addDrawableChild(ButtonWidget.builder(Text.literal(b.isItem() ? "Предмет" : b.isFunction() ? "Функция" : "Команда"), btn -> {
                b.type = b.isItem() ? BindManager.FUNCTION : b.isFunction() ? BindManager.COMMAND : BindManager.ITEM;
                clearAndInit();
            }).dimensions(L[3], y - 1, 64, 20).build());

            TextFieldWidget val = new TextFieldWidget(textRenderer, L[4], y, L[5], 18, Text.empty());
            val.setMaxLength(256);
            val.setPlaceholder(Text.literal(b.isItem() ? "golden_apple" : b.isFunction() ? "название функции, например Fullbright" : "/home  (несколько: /a ;; /b)"));
            val.setText(b.value == null ? "" : b.value);
            val.setChangedListener(s -> b.value = s);
            addDrawableChild(val);

            ButtonWidget kb = ButtonWidget.builder(Text.literal(BindManager.keyName(b.key)), btn -> listening = b)
                    .dimensions(L[6], y - 1, 70, 20).build();
            keyButtons.put(b, kb);
            addDrawableChild(kb);

            addDrawableChild(ButtonWidget.builder(Text.literal(b.wheel ? "Колесо ✓" : "Колесо ✗"), btn -> {
                b.wheel = !b.wheel;
                btn.setMessage(Text.literal(b.wheel ? "Колесо ✓" : "Колесо ✗"));
            }).dimensions(L[7], y - 1, 56, 20).build());

            if (b.isItem()) {
                addDrawableChild(ButtonWidget.builder(Text.literal("✋"), btn -> {
                    if (client != null && client.player != null && !client.player.getMainHandStack().isEmpty()) {
                        b.value = Registries.ITEM.getId(client.player.getMainHandStack().getItem()).toString();
                        clearAndInit();
                    }
                }).dimensions(L[8], y - 1, 20, 20).build());
            }

            addDrawableChild(ButtonWidget.builder(Text.literal("×"), btn -> {
                list.remove(b);
                clearAndInit();
            }).dimensions(L[9], y - 1, 20, 20).build());
        }

        int by = 58 + PER * 24 + 6;
        addDrawableChild(ButtonWidget.builder(Text.literal("+ Добавить"), btn -> {
            list.add(new BindManager.Bind());
            page = (list.size() - 1) / PER;
            clearAndInit();
        }).dimensions(L[0], by, 90, 20).build());
        ButtonWidget prevB = addDrawableChild(ButtonWidget.builder(Text.literal("◀"), btn -> { page--; clearAndInit(); })
                .dimensions(L[0] + 96, by, 24, 20).build());
        prevB.active = page > 0;
        ButtonWidget nextB = addDrawableChild(ButtonWidget.builder(Text.literal("▶"), btn -> { page++; clearAndInit(); })
                .dimensions(L[0] + 124, by, 24, 20).build());
        nextB.active = page < pages - 1;
        addDrawableChild(ButtonWidget.builder(Text.literal("Клавиатура"), btn -> {
            BindManager.save();
            if (client != null) client.setScreen(new BindKeyboardScreen(parent));
        }).dimensions(L[0] + 154, by, 90, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), btn -> close())
                .dimensions(L[0] + L[10] - 90, by, 90, 20).build());
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        for (Map.Entry<BindManager.Bind, ButtonWidget> e : keyButtons.entrySet()) {
            e.getValue().setMessage(Text.literal(listening == e.getKey() ? "..." : BindManager.keyName(e.getKey().key)));
        }
        super.render(ctx, mouseX, mouseY, delta);
        int[] L = layout();
        ctx.drawText(textRenderer, getTitle(), L[0], 10, Theme.TEXT, true);
        ctx.drawText(textRenderer, "Команда: /home или текст чата. Предмет: id (golden_apple) — берётся из хотбара, если он там есть.",
                L[0], 24, Theme.TEXT_DIM, false);
        ctx.drawText(textRenderer, "Клавиша: нажми кнопку, затем клавишу (Backspace — очистить, Esc — отмена). Колесо: открывается по V.",
                L[0], 35, Theme.TEXT_DIM, false);
        ctx.drawText(textRenderer, "Название", L[1], 47, Theme.TEXT_DIM, false);
        ctx.drawText(textRenderer, "Что выполнить", L[4], 47, Theme.TEXT_DIM, false);
        ctx.drawText(textRenderer, "Клавиша", L[6], 47, Theme.TEXT_DIM, false);

        List<BindManager.Bind> list = BindManager.all();
        for (int i = 0; i < PER; i++) {
            int idx = page * PER + i;
            if (idx >= list.size()) break;
            BindManager.Bind b = list.get(idx);
            int y = 58 + i * 24;
            ItemStack icon = BindManager.icon(b);
            if (!icon.isEmpty()) ctx.drawItem(icon, L[0] + 2, y);
            else if (b.isItem()) ctx.drawText(textRenderer, "?", L[0] + 7, y + 5, 0xFFFF5555, false);
            else ctx.drawText(textRenderer, "/", L[0] + 7, y + 5, Theme.TEXT_DIM, false);
        }
        if (warning != null) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(warning, L[10]), L[0], Math.min(58 + PER * 24 + 32, height - 12), 0xFFFFB347, false);
        }
        int pages = Math.max(1, (list.size() + PER - 1) / PER);
        ctx.drawText(textRenderer, (page + 1) + " / " + pages, L[0] + 250, 58 + PER * 24 + 12, Theme.TEXT_DIM, false);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (listening != null) {
            if (keyCode != GLFW.GLFW_KEY_ESCAPE) {
                listening.key = keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE ? -1 : keyCode;
                warning = KeyConflicts.warning(listening.key, listening);
            }
            listening = null;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (listening != null) {
            if (button >= 2) {
                listening.key = BindManager.MOUSE_BASE + button;
                warning = KeyConflicts.warning(listening.key, listening);
                listening = null;
                return true;
            }
            listening = null; // клик по интерфейсу отменяет ожидание клавиши
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void close() {
        BindManager.save();
        if (client != null) client.setScreen(parent);
    }
}
