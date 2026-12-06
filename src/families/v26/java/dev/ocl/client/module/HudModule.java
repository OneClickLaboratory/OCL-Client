package dev.ocl.client.module;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public abstract class HudModule extends Module {
    protected HudModule(String name, String description) {
        this(name, description, Category.HUD);
    }

    protected HudModule(String name, String description, Category category) {
        super(name, description, category);
        enableHudMove();
    }

    public abstract void render(GuiGraphicsExtractor ctx);

    @Override
    public void renderHud(GuiGraphicsExtractor ctx) { render(ctx); }
}
