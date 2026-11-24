package dev.ocl.client.setting;

import com.google.gson.JsonElement;

public abstract class Setting {
    public final String name;
    /** Скрытые настройки не показываются в меню, но сохраняются в конфиг. */
    public boolean hidden;

    protected Setting(String name) { this.name = name; }

    public abstract JsonElement save();
    public abstract void load(JsonElement element);
}
