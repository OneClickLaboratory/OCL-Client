package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Выбор одного предмета из полного списка с поиском: клик — предмет кладётся в слот, экран закрывается. */
public class SlotItemPicker extends OclScreen {
    private static final int CELL = 20;
    private static List<ItemStack> ALL;

    private final Screen parent;
    private final Consumer<ItemStack> onPick;
    private List<ItemStack> shown = new ArrayList<>();
    private EditBox field;
    private double scroll;
    private int gx, gy, gw, gh, cols;

    public SlotItemPicker(Screen parent, String title, Consumer<ItemStack> onPick) {
        super(Component.literal(title));
        this.parent = parent;
        this.onPick = onPick;
        if (ALL == null) {
            ALL = new ArrayList<>();
            for (Item i : BuiltInRegistries.ITEM) {
                ItemStack s = new ItemStack(i);
                if (!s.isEmpty()) ALL.add(s);
            }
        }
    }

    @Override
    protected void init() {
        int w = Math.min(width - 20, 440);
        int x0 = (width - w) / 2;
        field = new EditBox(font, x0, 30, w - 66, 18, Component.empty());
        field.setHint(Component.literal("Поиск предмета"));
        field.setResponder(s -> { refilter(); scroll = 0; });
        addRenderableWidget(field);
        setInitialFocus(field);
        addRenderableWidget(Button.builder(Component.literal("Отмена"), b -> onClose()).bounds(x0 + w - 60, 29, 60, 20).build());
        gx = x0;
        gy = 56;
        gw = w;
        gh = height - 56 - 12;
        cols = Math.max(1, gw / CELL);
        refilter();
    }

    private void refilter() {
        String q = field == null ? "" : field.getValue().trim().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        for (ItemStack s : ALL) {
            if (!q.isEmpty() && !s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)
                    && !BuiltInRegistries.ITEM.getKey(s.getItem()).toString().contains(q)) continue;
            shown.add(s);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        super.extractRenderState(ctx, mx, my, delta);
        int w = Math.min(width - 20, 440);
        ctx.text(font, getTitle(), (width - w) / 2, 14, Theme.TEXT, true);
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
            ctx.item(s, x + 2, y + 2);
            if (in) hover = s;
        }
        ctx.disableScissor();
        if (hover != null) ctx.setTooltipForNextFrame(font, hover, mx, my);
        if (shown.isEmpty()) ctx.text(font, "Ничего не найдено", gx + 4, gy + 6, Theme.TEXT_DIM, false);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (super.mouseClicked(oclClick, oclDbl)) return true;
        if (button == 0 && mx >= gx && mx < gx + gw && my >= gy && my < gy + gh) {
            int col = (int) ((mx - gx) / CELL);
            int row = (int) ((my - gy + scroll) / CELL);
            int i = row * cols + col;
            if (col < cols && i >= 0 && i < shown.size()) {
                onPick.accept(shown.get(i).copy());
                onClose();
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
    public void onClose() {
        if (minecraft != null) Mc26.setScreen(parent);
    }
}
