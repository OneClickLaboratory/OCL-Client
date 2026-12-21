package dev.ocl.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.util.math.MathHelper;

/** Цвет RGB. В меню выбирается полосой оттенков (последние ~12% полосы — оттенки серого). */
public class ColorSetting extends Setting {
    /** Доля полосы, отведённая под серую шкалу (белый → чёрный). */
    public static final float GRAY_PART = 0.12f;

    private final int defaultValue;
    private int rgb;
    /** Необязательный обработчик изменения цвета пользователем (не вызывается при загрузке конфига). */
    public Runnable onChange;

    public ColorSetting(String name, int rgb) {
        super(name);
        this.defaultValue = rgb & 0xFFFFFF;
        this.rgb = this.defaultValue;
    }

    public int get() { return rgb; }
    @Override public boolean isDefault() { return rgb == defaultValue; }
    @Override public void reset() { set(defaultValue); }
    public int argb(int alpha) { return (Math.max(0, Math.min(255, alpha)) << 24) | rgb; }
    public void set(int rgb) {
        this.rgb = rgb & 0xFFFFFF;
        if (onChange != null) onChange.run();
    }

    public float r() { return ((rgb >> 16) & 255) / 255f; }
    public float g() { return ((rgb >> 8) & 255) / 255f; }
    public float b() { return (rgb & 255) / 255f; }

    /** Цвет полосы выбора в позиции t (0..1). */
    public static int barColor(float t) {
        t = MathHelper.clamp(t, 0f, 1f);
        float hueEnd = 1f - GRAY_PART;
        if (t >= hueEnd) {
            float g = 1f - (t - hueEnd) / GRAY_PART;
            int v = Math.round(g * 255);
            return (v << 16) | (v << 8) | v;
        }
        return MathHelper.hsvToRgb(t / hueEnd, 1f, 1f) & 0xFFFFFF;
    }

    public void setFromBar(float t) {
        this.rgb = barColor(t);
        if (onChange != null) onChange.run();
    }

    @Override public JsonElement save() { return new JsonPrimitive(rgb); }
    @Override public void load(JsonElement e) { if (e != null && e.isJsonPrimitive()) rgb = e.getAsInt() & 0xFFFFFF; }
}
