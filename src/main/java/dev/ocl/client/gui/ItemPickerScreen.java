package dev.ocl.client.gui;

import dev.ocl.client.util.ItemLists;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Выбор предметов кликом из полного списка с поиском (используется для списка мусора). */
public class ItemPickerScreen extends OclScreen {
    private static final int CELL = 20;

    private final Screen parent;
    private final Set<String> selected;
    private final Runnable onReset;
    private final Runnable onClose;
    private final List<ItemStack> all = new ArrayList<>();
    private List<ItemStack> shown = new ArrayList<>();
    private TextFieldWidget field;
    private boolean onlySelected;
    private double scroll;
    private int gx, gy, gw, gh, cols;

    public ItemPickerScreen(Screen parent, String title, Set<String> selected, Runnable onReset) {
        this(parent, title, selected, onReset, ItemLists::save);
    }

    public ItemPickerScreen(Screen parent, String title, Set<String> selected, Runnable onReset, Runnable onClose) {
        super(Text.literal(title));
        this.parent = parent;
        this.selected = selected;
        this.onReset = onReset;
        this.onClose = onClose;
        for (Item i : Registries.ITEM) {
            ItemStack s = new ItemStack(i);
            if (!s.isEmpty()) all.add(s);
        }
    }

    private String id(ItemStack s) { return Registries.ITEM.getId(s.getItem()).toString(); }

    @Override
    protected void init() {
        int w = Math.min(width - 20, 440);
        int x0 = (width - w) / 2;
        field = new TextFieldWidget(textRenderer, x0, 30, w - 190, 18, Text.empty());
        field.setPlaceholder(Text.literal("Поиск предмета"));
        field.setChangedListener(s -> { refilter(); scroll = 0; });
        addDrawableChild(field);
        addDrawableChild(ButtonWidget.builder(Text.literal(onlySelected ? "Выбранные" : "Все"), b -> {
            onlySelected = !onlySelected;
            b.setMessage(Text.literal(onlySelected ? "Выбранные" : "Все"));
            refilter();
            scroll = 0;
        }).dimensions(x0 + w - 184, 29, 70, 20).build());
        if (onReset != null) {
            addDrawableChild(ButtonWidget.builder(Text.literal("Сброс"), b -> { onReset.run(); refilter(); })
                    .dimensions(x0 + w - 110, 29, 50, 20).build());
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), b -> close())
                .dimensions(x0 + w - 56, 29, 56, 20).build());
        gx = x0;
        gy = 56;
        gw = w;
        gh = height - 56 - 12;
        cols = Math.max(1, gw / CELL);
        refilter();
    }

    private void refilter() {
        String q = field == null ? "" : field.getText().trim().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        for (ItemStack s : all) {
            if (onlySelected && !selected.contains(id(s))) continue;
            if (!q.isEmpty() && !s.getName().getString().toLowerCase(Locale.ROOT).contains(q)
                    && !id(s).contains(q)) continue;
            shown.add(s);
        }
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        ctx.drawText(textRenderer, getTitle(), (width - 440 < 0 ? 10 : (width - Math.min(width - 20, 440)) / 2), 14, Theme.TEXT, true);
        String cnt = "Выбрано: " + selected.size();
        ctx.drawText(textRenderer, cnt, (width + Math.min(width - 20, 440)) / 2 - textRenderer.getWidth(cnt), 14, Theme.TEXT_DIM, false);

        int rows = (shown.size() + cols - 1) / cols;
        double max = Math.max(0, rows * CELL - gh);
        scroll = Math.max(0, Math.min(max, scroll));
        ctx.enableScissor(gx, gy, gx + gw, gy + gh);
        ItemStack hover = null;
        for (int i = 0; i < shown.size(); i++) {
            int x = gx + (i % cols) * CELL;
            int y = gy + (i / cols) * CELL - (int) scroll;
            if (y + CELL < gy || y > gy + gh) continue;
            ItemStack s = shown.get(i);
            boolean sel = selected.contains(id(s));
            boolean in = mx >= x && mx < x + CELL && my >= Math.max(y, gy) && my < Math.min(y + CELL, gy + gh);
            Render2D.round(ctx, x + 1, y + 1, CELL - 2, CELL - 2, sel ? 0xFF2F5FBF : in ? Theme.CARD_HI : Theme.CARD);
            ctx.drawItem(s, x + 2, y + 2);
            if (in) hover = s;
        }
        ctx.disableScissor();
        if (hover != null) ctx.drawItemTooltip(textRenderer, hover, mx, my);
        if (shown.isEmpty()) ctx.drawText(textRenderer, "Ничего не найдено", gx + 4, gy + 6, Theme.TEXT_DIM, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && mx >= gx && mx < gx + gw && my >= gy && my < gy + gh) {
            int col = (int) ((mx - gx) / CELL);
            int row = (int) ((my - gy + scroll) / CELL);
            int i = row * cols + col;
            if (col < cols && i >= 0 && i < shown.size()) {
                String id = id(shown.get(i));
                if (!selected.remove(id)) selected.add(id);
                if (onlySelected) refilter();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * CELL * 2;
        return true;
    }

    @Override
    public void close() {
        if (onClose != null) onClose.run();
        if (client != null) client.setScreen(parent);
    }
}
