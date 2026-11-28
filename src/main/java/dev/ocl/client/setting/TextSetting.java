package dev.ocl.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** Строка текста, которую можно править прямо в меню (клик по полю — ввод, Enter/Esc — готово). */
public class TextSetting extends Setting {
    public final int maxLength;
    public boolean editing;
    private String value;

    public TextSetting(String name, String def, int maxLength) {
        super(name);
        this.value = def == null ? "" : def;
        this.maxLength = maxLength;
    }

    public String get() { return value; }

    public void set(String v) {
        if (v == null) v = "";
        this.value = v.length() > maxLength ? v.substring(0, maxLength) : v;
    }

    @Override public JsonElement save() { return new JsonPrimitive(value); }
    @Override public void load(JsonElement e) { if (e != null && e.isJsonPrimitive()) set(e.getAsString()); }
}
