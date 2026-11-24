package dev.ocl.client.module;

import net.minecraft.client.gui.DrawContext;

public abstract class HudModule extends Module {
    protected HudModule(String name, String description) {
        this(name, description, Category.HUD);
    }

    protected HudModule(String name, String description, Category category) {
        super(name, description, category);
        enableHudMove();
    }

    public abstract void render(DrawContext ctx);

    @Override
    public void renderHud(DrawContext ctx) { render(ctx); }
}
