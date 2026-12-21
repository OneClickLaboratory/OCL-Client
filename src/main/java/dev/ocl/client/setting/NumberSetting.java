package dev.ocl.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class NumberSetting extends Setting {
    public final double min, max, step;
    private final double defaultValue;
    private double value;

    public NumberSetting(String name, double def, double min, double max, double step) {
        super(name);
        this.min = min; this.max = max; this.step = step;
        this.defaultValue = def;
        this.value = def;
    }

    public double get() { return value; }
    public int getInt() { return (int) Math.round(value); }
    @Override public boolean isDefault() { return Math.abs(value - defaultValue) < 1e-9; }
    @Override public void reset() { this.value = defaultValue; }

    public void set(double v) {
        v = Math.max(min, Math.min(max, v));
        if (step > 0) v = Math.round((v - min) / step) * step + min;
        this.value = Math.max(min, Math.min(max, v));
    }

    @Override public JsonElement save() { return new JsonPrimitive(value); }
    @Override public void load(JsonElement e) { if (e != null && e.isJsonPrimitive()) set(e.getAsDouble()); }
}
