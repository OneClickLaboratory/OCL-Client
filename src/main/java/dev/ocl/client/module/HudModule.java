package dev.ocl.client.module;

import net.minecraft.client.gui.DrawContext;

public abstract class HudModule extends Module {
    protected HudModule(String name, String description) {
        super(name, description, Category.HUD);
    }

    public abstract void render(DrawContext ctx);
}
