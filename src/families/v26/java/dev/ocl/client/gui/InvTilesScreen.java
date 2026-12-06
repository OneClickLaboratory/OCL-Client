package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.misc.CreativeHelperModule;
import dev.ocl.client.util.InvTemplates;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Меню инвентарей плитками с маленькими превью.
 * use = true (Creative helper): ЛКМ — заменить текущий инвентарь, ПКМ — меню (заменить / добавить / изменить / копия / удалить).
 * use = false (шаблоны сортировки): ЛКМ — изменить, ПКМ — меню (изменить / копия / удалить).
 */
public class InvTilesScreen extends OclScreen {
    private static final int TW = 80, TH = 60, GAP = 6, CELL = 8;

    private final InvTemplates.Store store;
    private final boolean use;
    private final Screen parent;
    private final String editorTitle, editorHint;
    private final ContextMenu menu = new ContextMenu();
    private double scroll;
    private int cols, gx, gy, viewH;

    public InvTilesScreen(InvTemplates.Store store, boolean use, Screen parent, String title, String editorTitle, String editorHint) {
        super(Component.literal(title));
        this.store = store;
        this.use = use;
        this.parent = parent;
        this.editorTitle = editorTitle;
        this.editorHint = editorHint;
    }

    @Override
    protected void init() {
        cols = Math.max(1, (width - 30 + GAP) / (TW + GAP));
        gx = (width - (cols * (TW + GAP) - GAP)) / 2;
        gy = 54;
        viewH = height - gy - 10;
        int x0 = gx;
        addRenderableWidget(Button.builder(Component.literal("+ Создать"), b -> {
            InvTemplates.Tpl t = store.create(use ? "Инвентарь" : "Шаблон");
            edit(t);
        }).bounds(x0, 24, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Из моего инвентаря"), b -> {
            if (minecraft == null || minecraft.player == null) return;
            InvTemplates.Tpl t = store.create(use ? "Инвентарь" : "Шаблон");
            t.copyFromPlayer();
            store.save();
            edit(t);
        }).bounds(x0 + 84, 24, 120, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(gx + cols * (TW + GAP) - GAP - 70, 24, 70, 20).build());
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private void edit(InvTemplates.Tpl t) {
        Mc26.setScreen(new InvEditorScreen(store, t, this, editorTitle, editorHint));
    }

    private int tileX(int i) { return gx + (i % cols) * (TW + GAP); }
    private int tileY(int i) { return gy + (i / cols) * (TH + GAP) - (int) scroll; }

    private int tileAt(double mx, double my) {
        if (my < gy || my > gy + viewH) return -1;
        List<InvTemplates.Tpl> list = store.all();
        for (int i = 0; i < list.size(); i++) {
            int x = tileX(i), y = tileY(i);
            if (mx >= x && mx < x + TW && my >= y && my < y + TH) return i;
        }
        return -1;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        super.extractRenderState(ctx, mx, my, delta);
        ctx.text(font, getTitle(), gx, 8, Theme.TEXT, true);
        String h = use ? "ЛКМ — заменить текущий инвентарь  |  ПКМ — меню" : "ЛКМ — изменить  |  ПКМ — меню";
        ctx.text(font, h, gx + font.width(getTitle()) + 12, 8, Theme.TEXT_DIM, false);

        List<InvTemplates.Tpl> list = store.all();
        int rows = (list.size() + cols - 1) / cols;
        double max = Math.max(0, rows * (TH + GAP) - GAP - viewH);
        scroll = Math.max(0, Math.min(max, scroll));
        if (list.isEmpty()) {
            ctx.text(font, "Пока пусто — нажми «+ Создать» или «Из моего инвентаря»", gx, gy + 6, Theme.TEXT_DIM, false);
        }

        boolean blocked = menu.isOpen();
        int hover = blocked ? -1 : tileAt(mx, my);
        ctx.enableScissor(0, gy, width, gy + viewH);
        for (int i = 0; i < list.size(); i++) {
            int x = tileX(i), y = tileY(i);
            if (y + TH < gy || y > gy + viewH) continue;
            InvTemplates.Tpl t = list.get(i);
            Render2D.round(ctx, x, y, TW, TH, i == hover ? Theme.CARD_HI : Theme.CARD);
            if (i == hover) ctx.fill(x + 1, y + TH - 2, x + TW - 1, y + TH - 1, Theme.ACCENT);
            InvPreview.draw(ctx, font, t, x + (TW - InvPreview.width(CELL)) / 2, y + 6, CELL, false, -1);
            String name = font.plainSubstrByWidth(t.name == null ? "" : t.name, TW - 8);
            ctx.text(font, name, x + (TW - font.width(name)) / 2, y + TH - 16, Theme.TEXT, false);
        }
        ctx.disableScissor();
        if (hover >= 0) ctx.setTooltipForNextFrame(font, Component.literal(list.get(hover).name), mx, my);
        menu.render(ctx, font, mx, my);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (menu.isOpen()) { menu.click(mx, my); return true; }
        if (super.mouseClicked(oclClick, oclDbl)) return true;
        int i = tileAt(mx, my);
        if (i < 0) return false;
        InvTemplates.Tpl t = store.all().get(i);
        if (button == 0) {
            if (use) { if (CreativeHelperModule.replaceInventory(t)) onClose(); }
            else edit(t);
            return true;
        }
        if (button == 1) {
            List<ContextMenu.Entry> e = new ArrayList<>();
            if (use) {
                e.add(new ContextMenu.Entry("Заменить текущий", () -> { if (CreativeHelperModule.replaceInventory(t)) onClose(); }));
                e.add(new ContextMenu.Entry("Добавить к инвентарю", () -> { if (CreativeHelperModule.addToInventory(t)) onClose(); }));
            }
            e.add(new ContextMenu.Entry("Изменить", () -> edit(t)));
            e.add(new ContextMenu.Entry("Дублировать", () -> {
                InvTemplates.Tpl c = t.copy();
                c.name = store.uniqueName(t.name + " (копия)", null);
                store.all().add(c);
                store.save();
            }));
            e.add(new ContextMenu.Entry("Удалить", () -> { store.all().remove(t); store.save(); }, 0xFFFF6666));
            menu.open(font, (int) mx, (int) my, width, height, e);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * 24;
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int keyCode = oclKey.key(); int scanCode = 0; int modifiers = oclKey.modifiers();
        if (use && CreativeHelperModule.INSTANCE != null && keyCode == CreativeHelperModule.INSTANCE.key.get()) {
            onClose();
            return true;
        }
        return super.keyPressed(oclKey);
    }

    @Override
    public void onClose() {
        store.save();
        if (minecraft != null) Mc26.setScreen(parent);
    }
}
