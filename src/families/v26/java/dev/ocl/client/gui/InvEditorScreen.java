package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.InvTemplates;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Редактор шаблона инвентаря. Сетка 9×4 выглядит как инвентарь: слоты, а в слотах — предметы.
 * ЛКМ по слоту — выбрать предмет, ПКМ — очистить, колесо — количество.
 */
public class InvEditorScreen extends OclScreen {
    private static final int CELL = 20;

    private final InvTemplates.Store store;
    private final InvTemplates.Tpl tpl;
    private final Screen parent;
    private final String hint;
    private EditBox nameField;
    private int gx, gy;

    public InvEditorScreen(InvTemplates.Store store, InvTemplates.Tpl tpl, Screen parent, String title, String hint) {
        super(Component.literal(title));
        this.store = store;
        this.tpl = tpl;
        this.parent = parent;
        this.hint = hint;
    }

    @Override
    protected void init() {
        int w = InvPreview.width(CELL);
        gx = (width - w) / 2;
        gy = 74;
        nameField = new EditBox(font, gx, 34, w, 18, Component.empty());
        nameField.setMaxLength(24);
        nameField.setHint(Component.literal("Название"));
        nameField.setValue(tpl.name == null ? "" : tpl.name);
        nameField.setResponder(s -> tpl.name = s);
        addRenderableWidget(nameField);

        int by = gy + InvPreview.height(CELL) + 10 + CELL + 6 + 12;
        int bw = (w - 8) / 3;
        addRenderableWidget(Button.builder(Component.literal("Скопировать с моего инвентаря"), b -> {
            if (minecraft == null || minecraft.player == null) return;
            tpl.copyFromPlayer();
            Toasts.push("Скопировано из инвентаря");
        }).bounds(gx, by, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Очистить"), b -> tpl.clear())
                .bounds(gx, by + 24, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(gx + w - bw, by + 24, bw, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        super.extractRenderState(ctx, mx, my, delta);
        int w = InvPreview.width(CELL);
        ctx.text(font, getTitle(), gx, 14, Theme.TEXT, true);
        ctx.text(font, hint, gx, 58, Theme.TEXT_DIM, false);
        ctx.fill(gx - 4, gy - 4, gx + w + 3, InvPreview.extraY(gy, CELL) + CELL + 3, 0xFF14141A);

        int hover = slotAt(mx, my);
        InvPreview.draw(ctx, font, tpl, gx, gy, CELL, true, hover);
        InvPreview.drawExtras(ctx, font, tpl, gx, gy, CELL, hover);
        InvPreview.outlineSelected(ctx, gx, gy, CELL, tpl.selected);
        ctx.text(font, "СКМ по хотбару — что в основной руке (рамка)", gx, InvPreview.extraY(gy, CELL) + CELL + 6, Theme.TEXT_DIM, false);
        if (hover >= 0 && !tpl.get(hover).isEmpty()) ctx.setTooltipForNextFrame(font, tpl.get(hover), mx, my);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (super.mouseClicked(oclClick, oclDbl)) return true;
        int idx = slotAt(mx, my);
        if (idx < 0) return false;
        if (button == 2) {
            if (idx < 9) tpl.selected = tpl.selected == idx ? -1 : idx;
            return true;
        }
        if (button == 0) {
            ItemStack old = tpl.get(idx);
            int keepCount = old.isEmpty() ? 1 : old.getCount();
            Mc26.setScreen(new SlotItemPicker(this, "Предмет для слота", st -> {
                st.setCount(Math.max(1, Math.min(keepCount, st.getMaxStackSize())));
                tpl.set(idx, st);
            }));
            return true;
        }
        if (button == 1) {
            tpl.set(idx, ItemStack.EMPTY);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        int idx = slotAt(mx, my);
        if (idx < 0) return super.mouseScrolled(mx, my, horizontal, vertical);
        ItemStack s = tpl.get(idx);
        if (s.isEmpty()) return true;
        ItemStack n = s.copy();
        n.setCount(Math.max(1, Math.min(n.getMaxStackSize(), n.getCount() + (vertical > 0 ? 1 : -1))));
        tpl.set(idx, n);
        return true;
    }

    /** Слот под курсором: 0–35 — инвентарь, 36–40 — броня и вторая рука, -1 — ничего. */
    private int slotAt(double mx, double my) {
        int i = InvPreview.hit(gx, gy, CELL, mx, my);
        return i >= 0 ? i : InvPreview.extraHit(gx, gy, CELL, mx, my);
    }

    @Override
    public void onClose() {
        tpl.name = store.uniqueName(tpl.name, tpl);
        store.save();
        if (minecraft != null) Mc26.setScreen(parent);
    }
}
