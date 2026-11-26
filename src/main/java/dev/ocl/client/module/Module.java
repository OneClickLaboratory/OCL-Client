package dev.ocl.client.module;

import dev.ocl.client.setting.NumberSetting;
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

    public List<Setting> getVisibleSettings() {
        List<Setting> r = new ArrayList<>();
        for (Setting s : settings) if (!s.hidden) r.add(s);
        return r;
    }

    // ---- перемещаемые HUD-элементы ----
    private NumberSetting hudDx, hudDy;

    /** Вызвать в конструкторе, если модуль рисует HUD-блок, который можно двигать. */
    protected void enableHudMove() {
        hudDx = new NumberSetting("hud_dx", 0, -5000, 5000, 1);
        hudDy = new NumberSetting("hud_dy", 0, -5000, 5000, 1);
        hudDx.hidden = true;
        hudDy.hidden = true;
        settings.add(hudDx);
        settings.add(hudDy);
    }

    public boolean isMovable() { return hudDx != null; }
    public int hudOffX() { return hudDx == null ? 0 : hudDx.getInt(); }
    public int hudOffY() { return hudDy == null ? 0 : hudDy.getInt(); }
    public void setHudOffset(int x, int y) {
        if (hudDx == null) return;
        hudDx.set(x);
        hudDy.set(y);
    }

    /** Прямоугольник блока на экране без пользовательского смещения: {x, y, w, h}. null — не перемещается. */
    public int[] hudBounds() { return null; }

    public boolean isEnabled() { return enabled; }
    public void toggle() { setEnabled(!enabled); }

    public void setEnabled(boolean value) {
        if (this.enabled == value) return;
        this.enabled = value;
        if (value) onEnable(); else onDisable();
    }

    public void onEnable() {}
    public void onDisable() {}
    /** В начале тика, до обработки ввода игрока. */
    public void onPreTick() {}
    public void onTick() {}
    /** Каждый кадр перед отрисовкой мира. */
    public void onFrame() {}
    /** 2D-отрисовка поверх игры (HUD). */
    public void renderHud(DrawContext ctx) {}
    /** 3D-отрисовка в мире. */
    public void renderWorld(WorldRenderContext ctx) {}
}
