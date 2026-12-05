package dev.ocl.client.gui;

import dev.ocl.client.module.pvp.DeathRecapModule;
import dev.ocl.client.util.FightLog;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Окно с разбором последней смерти (открывается по клавише после респавна). */
public class DeathRecapScreen extends OclScreen {
    public DeathRecapScreen() { super(Text.literal("Death Recap")); }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        addDrawableChild(ButtonWidget.builder(Text.literal("Закрыть"), b -> close())
                .dimensions(width / 2 - 60, height - 28, 120, 20).build());
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        FightLog.Report r = FightLog.last;
        if (r == null) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Смертей пока не было", width / 2, height / 2, Theme.TEXT_DIM);
            return;
        }
        int w = Math.min(width - 20, 320);
        DeathRecapModule.draw(ctx, r, (width - w) / 2, 16, w, true);
    }
}
