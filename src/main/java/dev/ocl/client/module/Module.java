package dev.ocl.client.module;

import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import com.google.gson.JsonElement;
import dev.ocl.client.setting.Setting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    // ---- стиль HUD (вкладка «Стиль» в редакторе HUD) ----
    private ModeSetting hudFont, hudTextShadow, hudBgStyle;
    private BoolSetting hudBold, hudItalic, hudUnderline;
    private BoolSetting hudTextColorOn, hudUppercase;
    private ColorSetting hudTextColor, hudBgColor, hudBgBorderColor;
    private NumberSetting hudTextOpacity, hudBgOpacity, hudBgRadius, hudBgBorderWidth;
    private BoolSetting hudBgBorder, hudAccentBar;
    private final List<Setting> hudTextSettings = new ArrayList<>();
    private final List<Setting> hudBgSettings = new ArrayList<>();

    /** Вызвать в конструкторе, если модуль рисует HUD-блок, который можно двигать. */
    protected void enableHudMove() {
        hudDx = addHidden(new NumberSetting("hud_dx", 0, -5000, 5000, 1));
        hudDy = addHidden(new NumberSetting("hud_dy", 0, -5000, 5000, 1));
        hudScale = addHidden(new NumberSetting("hud_scale", 100, 50, 200, 5));

        // Текст
        hudFont = addTextStyle(new ModeSetting("Шрифт", "Стандартный",
                "Стандартный", "Inter", "Roboto", "Unicode", "Галактический", "Иллигеральт"));
        hudBold = addHidden(new BoolSetting("Жирный", false));
        hudItalic = addHidden(new BoolSetting("Курсив", false));
        hudUnderline = addHidden(new BoolSetting("Подчёркнутый", false));
        hudTextShadow = addTextStyle(new ModeSetting("Тень текста", "Как в модуле",
                "Как в модуле", "Включена", "Выключена"));
        hudUppercase = addTextStyle(new BoolSetting("ВЕРХНИЙ РЕГИСТР", false));
        hudTextColorOn = addHidden(new BoolSetting("Свой цвет текста", false));
        hudTextColor = addTextStyle(new ColorSetting("Цвет текста", 0xFFFFFF));
        hudTextColor.onChange = () -> { if (hudTextColorOn != null) hudTextColorOn.set(true); };
        hudTextOpacity = addTextStyle(new NumberSetting("Непрозрачность текста (%)", 100, 10, 100, 5));

        // Фон
        hudBgStyle = addBgStyle(new ModeSetting("Фон", "Как в модуле",
                "Как в модуле", "Свой цвет", "Без фона"));
        hudBgColor = addBgStyle(new ColorSetting("Цвет фона", 0x101014));
        hudBgColor.onChange = () -> { if (hudBgStyle != null) hudBgStyle.set("Свой цвет"); };
        hudBgOpacity = addBgStyle(new NumberSetting("Непрозрачность фона (%)", 100, 0, 100, 5));
        hudBgRadius = addBgStyle(new NumberSetting("Скругление", 1, 0, 16, 1));
        hudBgBorder = addBgStyle(new BoolSetting("Обводка", false));
        hudBgBorderColor = addBgStyle(new ColorSetting("Цвет обводки", 0x3A3A55));
        hudBgBorderColor.onChange = () -> { if (hudBgBorder != null) hudBgBorder.set(true); };
        hudBgBorderWidth = addBgStyle(new NumberSetting("Толщина обводки", 1, 1, 3, 1));
        hudAccentBar = addBgStyle(new BoolSetting("Полоса слева", false));

        ButtonSetting reset = new ButtonSetting("Сбросить стиль", this::resetHudStyle);
        addHidden(reset);
        hudTextSettings.add(reset);
        hudBgSettings.add(reset);
    }

    private <T extends Setting> T addHidden(T setting) {
        setting.hidden = true;
        settings.add(setting);
        return setting;
    }

    private <T extends Setting> T addTextStyle(T setting) {
        addHidden(setting);
        hudTextSettings.add(setting);
        return setting;
    }

    private <T extends Setting> T addBgStyle(T setting) {
        addHidden(setting);
        hudBgSettings.add(setting);
        return setting;
    }

    private void resetHudStyle() {
        if (hudFont != null) hudFont.set("Стандартный");
        if (hudBold != null) hudBold.set(false);
        if (hudItalic != null) hudItalic.set(false);
        if (hudUnderline != null) hudUnderline.set(false);
        if (hudTextShadow != null) hudTextShadow.set("Как в модуле");
        if (hudUppercase != null) hudUppercase.set(false);
        // ColorSetting.set() сам включает «свой цвет»/«свой фон», поэтому сбрасываем флаги после цвета
        if (hudTextColor != null) hudTextColor.set(0xFFFFFF);
        if (hudTextColorOn != null) hudTextColorOn.set(false);
        if (hudTextOpacity != null) hudTextOpacity.set(100);

        if (hudBgColor != null) hudBgColor.set(0x101014);
        if (hudBgStyle != null) hudBgStyle.set("Как в модуле");
        if (hudBgOpacity != null) hudBgOpacity.set(100);
        if (hudBgRadius != null) hudBgRadius.set(1);
        if (hudBgBorderColor != null) hudBgBorderColor.set(0x3A3A55);
        if (hudBgBorder != null) hudBgBorder.set(false);
        if (hudBgBorderWidth != null) hudBgBorderWidth.set(1);
        if (hudAccentBar != null) hudAccentBar.set(false);
    }

    public List<Setting> getHudTextStyleSettings() { return Collections.unmodifiableList(hudTextSettings); }
    public List<Setting> getHudBgStyleSettings() { return Collections.unmodifiableList(hudBgSettings); }

    /** Снимок стиля HUD (текст и фон) для копирования/вставки между элементами. */
    public Map<String, JsonElement> saveHudStyle() {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        for (Setting s : hudTextSettings) {
            if (s instanceof ButtonSetting) continue;
            out.put("text:" + s.name, s.save());
        }
        for (Setting s : hudBgSettings) {
            if (s instanceof ButtonSetting) continue;
            out.put("bg:" + s.name, s.save());
        }
        return out;
    }

    /** Применяет сохранённый стиль HUD. Неизвестные/отсутствующие настройки пропускаются. */
    public void applyHudStyle(Map<String, JsonElement> style) {
        if (style == null || style.isEmpty()) return;
        for (Setting s : hudTextSettings) {
            if (s instanceof ButtonSetting) continue;
            JsonElement e = style.get("text:" + s.name);
            if (e != null) s.load(e);
        }
        for (Setting s : hudBgSettings) {
            if (s instanceof ButtonSetting) continue;
            JsonElement e = style.get("bg:" + s.name);
            if (e != null) s.load(e);
        }
    }
    public String hudFontMode() { return hudFont == null ? "Стандартный" : hudFont.get(); }
    public String hudTextShadowMode() { return hudTextShadow == null ? "Как в модуле" : hudTextShadow.get(); }
    public boolean hudBold() { return hudBold != null && hudBold.get(); }
    public boolean hudItalic() { return hudItalic != null && hudItalic.get(); }
    public boolean hudUnderline() { return hudUnderline != null && hudUnderline.get(); }
    public void toggleHudBold() { if (hudBold != null) hudBold.toggle(); }
    public void toggleHudItalic() { if (hudItalic != null) hudItalic.toggle(); }
    public void toggleHudUnderline() { if (hudUnderline != null) hudUnderline.toggle(); }
    public boolean hudTextColorEnabled() { return hudTextColorOn != null && hudTextColorOn.get(); }
    public boolean hudUppercase() { return hudUppercase != null && hudUppercase.get(); }
    public int hudTextColorRgb() { return hudTextColor == null ? 0xFFFFFF : hudTextColor.get(); }
    public int hudTextOpacityPercent() { return hudTextOpacity == null ? 100 : hudTextOpacity.getInt(); }
    public String hudBgMode() { return hudBgStyle == null ? "Как в модуле" : hudBgStyle.get(); }
    public int hudBgColorRgb() { return hudBgColor == null ? 0x101014 : hudBgColor.get(); }
    public int hudBgOpacityPercent() { return hudBgOpacity == null ? 100 : hudBgOpacity.getInt(); }
    public int hudBgRadius() { return hudBgRadius == null ? 1 : hudBgRadius.getInt(); }
    public boolean hudBgBorderEnabled() { return hudBgBorder != null && hudBgBorder.get(); }
    public int hudBgBorderColorRgb() { return hudBgBorderColor == null ? 0x3A3A55 : hudBgBorderColor.get(); }
    public int hudBgBorderWidth() { return hudBgBorderWidth == null ? 1 : hudBgBorderWidth.getInt(); }
    public boolean hudAccentBarEnabled() { return hudAccentBar != null && hudAccentBar.get(); }

    /** Меняет ли стиль начертание/шрифт/регистр (нужно для пересчёта ширины текста). */
    public boolean hudHasFontStyle() {
        return (hudFont != null && !"Стандартный".equals(hudFont.get()))
                || hudBold() || hudItalic() || hudUnderline() || hudUppercase();
    }

    /** Есть ли вообще активный стиль текста (иначе строки рисуются старым быстрым путём). */
    public boolean hudHasTextStyle() {
        return hudHasFontStyle()
                || hudTextColorEnabled()
                || (hudTextShadow != null && !"Как в модуле".equals(hudTextShadow.get()))
                || hudTextOpacityPercent() < 100;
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
