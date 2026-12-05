package dev.ocl.client.gui;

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
import java.util.function.Consumer;

/** Выбор одного предмета из полного списка с поиском: клик — предмет кладётся в слот, экран закрывается. */
public class SlotItemPicker extends OclScreen {
    private static final int CELL = 20;
    private static List<ItemStack> ALL;

    private final Screen parent;
    private final Consumer<ItemStack> onPick;
    private List<ItemStack> shown = new ArrayList<>();
    private TextFieldWidget field;
    private double scroll;
    private int gx, gy, gw, gh, cols;

    public SlotItemPicker(Screen parent, String title, Consumer<ItemStack> onPick) {
        super(Text.literal(title));
        this.parent = parent;
        this.onPick = onPick;
        if (ALL == null) {
            ALL = new ArrayList<>();
            for (Item i : Registries.ITEM) {
                ItemStack s = new ItemStack(i);
                if (!s.isEmpty()) ALL.add(s);
            }
        }
    }

    @Override
    protected void init() {
        int w = Math.min(width - 20, 440);
        int x0 = (width - w) / 2;
        field = new TextFieldWidget(textRenderer, x0, 30, w - 66, 18, Text.empty());
        field.setPlaceholder(Text.literal("Поиск предмета"));
        field.setChangedListener(s -> { refilter(); scroll = 0; });
        addDrawableChild(field);
        setInitialFocus(field);
        addDrawableChild(ButtonWidget.builder(Text.literal("Отмена"), b -> close()).dimensions(x0 + w - 60, 29, 60, 20).build());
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
        for (ItemStack s : ALL) {
            if (!q.isEmpty() && !s.getName().getString().toLowerCase(Locale.ROOT).contains(q)
                    && !Registries.ITEM.getId(s.getItem()).toString().contains(q)) continue;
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
        int w = Math.min(width - 20, 440);
        ctx.drawText(textRenderer, getTitle(), (width - w) / 2, 14, Theme.TEXT, true);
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
            boolean in = mx >= x && mx < x + CELL && my >= Math.max(y, gy) && my < Math.min(y + CELL, gy + gh);
            Render2D.round(ctx, x + 1, y + 1, CELL - 2, CELL - 2, in ? Theme.CARD_HI : Theme.CARD);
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
                onPick.accept(shown.get(i).copy());
                close();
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
        if (client != null) client.setScreen(parent);
    }
}
