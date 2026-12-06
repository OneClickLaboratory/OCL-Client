package dev.ocl.client.gui;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.module.render.ViewModelModule;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Редактор рук: тяни руку мышью (ЛКМ), колесо над рукой меняет размер, ПКМ — сброс этой руки.
 * Правая половина экрана — рука справа, левая — слева.
 */
public class HandEditorScreen extends OclScreen {
    private InteractionHand dragging;
    private int btnY;

    public HandEditorScreen() { super(Component.literal("Редактор рук")); }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void removed() { ConfigManager.save(); }

    private InteractionHand handAt(double mx) {
        boolean rightSide = mx > width / 2.0;
        boolean mainRight = minecraft == null || minecraft.options.mainHand().get() == HumanoidArm.RIGHT;
        return rightSide == mainRight ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        ViewModelModule vm = ViewModelModule.INSTANCE;

        // половина под курсором подсвечивается
        boolean rightSide = mouseX > width / 2.0;
        int hx = rightSide ? width / 2 : 0;
        ctx.fill(hx, 0, hx + width / 2, height, dragging != null ? 0x254C8DFF : 0x124C8DFF);
        ctx.fill(width / 2, 0, width / 2 + 1, height, 0x40FFFFFF);

        // панель сверху
        int pw = 320, px = (width - pw) / 2;
        Render2D.round(ctx, px, 8, pw, 44, Theme.bg());
        ctx.centeredText(font, "Редактор рук", width / 2, 13, Theme.TEXT);
        ctx.centeredText(font, "ЛКМ + тянуть — переместить   |   колесо — размер   |   ПКМ — сброс руки",
                width / 2, 25, Theme.TEXT_DIM);

        btnY = 36;
        drawButton(ctx, px + 8, btnY, 96, "Сбросить всё", mouseX, mouseY);
        drawButton(ctx, px + pw - 104, btnY, 96, "Готово", mouseX, mouseY);

        if (vm != null) {
            InteractionHand h = dragging != null ? dragging : handAt(mouseX);
            boolean main = h == InteractionHand.MAIN_HAND;
            String info = (main ? "Основная" : "Вторая") + ": размер "
                    + String.format("%.2f", (main ? vm.mainScale : vm.offScale).get());
            ctx.centeredText(font, info, width / 2, btnY + 4, Theme.ACCENT);
        }
    }

    private void drawButton(GuiGraphicsExtractor ctx, int x, int y, int w, String text, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + 12;
        Render2D.round(ctx, x, y, w, 12, hov ? Theme.CARD_HI : Theme.CARD);
        ctx.centeredText(font, text, x + w / 2, y + 2, Theme.TEXT);
    }

    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        ViewModelModule vm = ViewModelModule.INSTANCE;
        int pw = 320, px = (width - pw) / 2;
        if (button == 0 && in(mx, my, px + 8, btnY, 96, 12)) { if (vm != null) vm.reset(); return true; }
        if (button == 0 && in(mx, my, px + pw - 104, btnY, 96, 12)) { onClose(); return true; }
        if (in(mx, my, px, 8, pw, 44)) return true;

        if (vm == null) return false;
        if (button == 0) { dragging = handAt(mx); return true; }
        if (button == 1) { vm.resetHand(handAt(mx)); return true; }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent oclClick, double oclDx, double oclDy) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button(); double dx = oclDx; double dy = oclDy;
        ViewModelModule vm = ViewModelModule.INSTANCE;
        if (dragging != null && vm != null) {
            double k = 1.1 / height;               // пиксели экрана -> блоки в пространстве камеры
            vm.move(dragging, dx * k, -dy * k);
            return true;
        }
        return super.mouseDragged(oclClick, oclDx, oclDy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        dragging = null;
        return super.mouseReleased(oclClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        ViewModelModule vm = ViewModelModule.INSTANCE;
        if (vm != null) vm.scale(handAt(mx), vertical * 0.05);
        return true;
    }
}
