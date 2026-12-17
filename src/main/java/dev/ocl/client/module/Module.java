package dev.ocl.client.module;

import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class Module {
    /** Необязательная метка функции в списке меню. */
    public enum Status {
        NONE("", 0x00000000, 0x00000000),
        DEV("Dev", 0xFF4A4A55, 0xFFF0F0F5),
        BETA("beta", 0xFF9B2C32, 0xFFFFE5E5),
        UPDATED("updated", 0xFF1F7A99, 0xFFE6FAFF),
        NEW("new", 0xFF2E8B57, 0xFFE8FFF1);

        public final String label;
        public final int bg;
        public final int fg;

        Status(String label, int bg, int fg) {
            this.label = label;
            this.bg = bg;
            this.fg = fg;
        }
    }

    private static final LocalDate FIRST_ADDED = LocalDate.of(2026, 11, 27);
    private static final DateTimeFormatter ADDED_FMT = DateTimeFormatter.ofPattern("dd.MM.yy");

    public final String name;
    public final String description;
    public final Category category;
    protected final MinecraftClient mc = MinecraftClient.getInstance();
    private final List<Setting> settings = new ArrayList<>();
    private boolean enabled;

    // ---- метаданные функции (показываются по «?» в окне настроек) ----
    private String version = "v1.0";
    private boolean yg;
    private final String addedDate;
    private String author = "OCL";
    private Status status = Status.NONE;

    protected Module(String name, String description, Category category) {
        this.name = name;
        this.description = description;
        this.category = category;
        // стабильная «случайная» дата в диапазоне 27.11.26 – 16.12.26
        int days = Math.floorMod((name + "|" + category.name()).hashCode(), 20);
        this.addedDate = FIRST_ADDED.plusDays(days).format(ADDED_FMT);
    }

    public String version() { return version; }
    public void setVersion(String v) { if (v != null && !v.isBlank()) version = v; }
    public boolean yg() { return yg; }
    public void setYg(boolean v) { yg = v; }
    public String addedDate() { return addedDate; }
    public String author() { return author; }
    public void setAuthor(String v) { if (v != null && !v.isBlank()) author = v; }
    public Status status() { return status; }
    public void setStatus(Status s) { status = s == null ? Status.NONE : s; }

    protected <T extends Setting> T add(T setting) { settings.add(setting); return setting; }
    public List<Setting> getSettings() { return Collections.unmodifiableList(settings); }

    public List<Setting> getVisibleSettings() {
        List<Setting> r = new ArrayList<>();
        for (Setting s : settings) if (!s.hidden) r.add(s);
        return r;
    }

    // ---- перемещаемые HUD-элементы ----
    private NumberSetting hudDx, hudDy, hudScale;

    /** Вызвать в конструкторе, если модуль рисует HUD-блок, который можно двигать. */
    protected void enableHudMove() {
        hudDx = new NumberSetting("hud_dx", 0, -5000, 5000, 1);
        hudDy = new NumberSetting("hud_dy", 0, -5000, 5000, 1);
        hudScale = new NumberSetting("hud_scale", 100, 50, 200, 5);
        hudDx.hidden = true;
        hudDy.hidden = true;
        hudScale.hidden = true;
        settings.add(hudDx);
        settings.add(hudDy);
        settings.add(hudScale);
    }

    public boolean isMovable() { return hudDx != null; }
    public int hudOffX() { return hudDx == null ? 0 : hudDx.getInt(); }
    public int hudOffY() { return hudDy == null ? 0 : hudDy.getInt(); }
    public int hudScalePercent() { return hudScale == null ? 100 : hudScale.getInt(); }
    public float hudScaleFactor() { return hudScalePercent() / 100f; }
    public void setHudScale(int percent) { if (hudScale != null) hudScale.set(percent); }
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
