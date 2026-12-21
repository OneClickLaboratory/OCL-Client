package dev.ocl.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class BoolSetting extends Setting {
    private final boolean defaultValue;
    private boolean value;

    public BoolSetting(String name, boolean def) { super(name); this.defaultValue = def; this.value = def; }

    public boolean get() { return value; }
    public void set(boolean v) { this.value = v; }
    public void toggle() { this.value = !this.value; }
    @Override public boolean isDefault() { return value == defaultValue; }
    @Override public void reset() { this.value = defaultValue; }

    @Override public JsonElement save() { return new JsonPrimitive(value); }
    @Override public void load(JsonElement e) { if (e != null && e.isJsonPrimitive()) value = e.getAsBoolean(); }
}
