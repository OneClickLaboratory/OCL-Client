package dev.ocl.client.gui;

import dev.ocl.client.module.pvp.DeathRecapModule;
import dev.ocl.client.util.FightLog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Окно с разбором последней смерти (открывается по клавише после респавна). */
public class DeathRecapScreen extends OclScreen {
    public DeathRecapScreen() { super(Component.literal("Death Recap")); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                .bounds(width / 2 - 60, height - 28, 120, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        super.extractRenderState(ctx, mx, my, delta);
        FightLog.Report r = FightLog.last;
        if (r == null) {
            ctx.centeredText(font, "Смертей пока не было", width / 2, height / 2, Theme.TEXT_DIM);
            return;
        }
        int w = Math.min(width - 20, 320);
        DeathRecapModule.draw(ctx, r, (width - w) / 2, 16, w, true);
    }
}
