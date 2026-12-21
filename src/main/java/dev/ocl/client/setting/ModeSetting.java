package dev.ocl.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class ModeSetting extends Setting {
    public String[] modes;
    private final String defaultMode;
    private int index;

    public ModeSetting(String name, String def, String... modes) {
        super(name);
        this.modes = modes;
        this.defaultMode = def;
        for (int i = 0; i < modes.length; i++) if (modes[i].equals(def)) index = i;
    }

    public String get() { return modes[index]; }
    public boolean is(String mode) { return get().equals(mode); }
    @Override public boolean isDefault() { return get().equals(defaultMode); }
    @Override public void reset() { set(defaultMode); }
    public void cycle() { index = (index + 1) % modes.length; }

    /** Выбирает вариант по названию (если такой есть). */
    public void set(String mode) {
        for (int i = 0; i < modes.length; i++) if (modes[i].equals(mode)) index = i;
    }

    /** Меняет список вариантов (например, список файлов); выбранное значение сохраняется, если оно ещё есть. */
    public void setModes(String... newModes) {
        String cur = get();
        this.modes = newModes;
        index = 0;
        for (int i = 0; i < modes.length; i++) if (modes[i].equals(cur)) index = i;
    }

    @Override public JsonElement save() { return new JsonPrimitive(get()); }
    @Override public void load(JsonElement e) {
        if (e == null || !e.isJsonPrimitive()) return;
        String s = e.getAsString();
        for (int i = 0; i < modes.length; i++) if (modes[i].equals(s)) index = i;
    }
}
