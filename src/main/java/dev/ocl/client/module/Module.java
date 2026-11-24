package dev.ocl.client.module;

import dev.ocl.client.setting.Setting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class Module {
    public final String name;
    public final String description;
    public final Category category;
    protected final MinecraftClient mc = MinecraftClient.getInstance();
    private final List<Setting> settings = new ArrayList<>();
    private boolean enabled;

    protected Module(String name, String description, Category category) {
        this.name = name;
        this.description = description;
        this.category = category;
    }

    protected <T extends Setting> T add(T setting) { settings.add(setting); return setting; }
    public List<Setting> getSettings() { return Collections.unmodifiableList(settings); }

    public boolean isEnabled() { return enabled; }
    public void toggle() { setEnabled(!enabled); }

    public void setEnabled(boolean value) {
        if (this.enabled == value) return;
        this.enabled = value;
        if (value) onEnable(); else onDisable();
    }

    public void onEnable() {}
    public void onDisable() {}
    public void onTick() {}
    /** Каждый кадр перед отрисовкой мира. */
    public void onFrame() {}
    /** 2D-отрисовка поверх игры (HUD). */
    public void renderHud(DrawContext ctx) {}
    /** 3D-отрисовка в мире. */
    public void renderWorld(WorldRenderContext ctx) {}
}
