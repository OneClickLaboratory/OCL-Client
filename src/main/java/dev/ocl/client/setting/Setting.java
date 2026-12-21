package dev.ocl.client.setting;

import com.google.gson.JsonElement;

public abstract class Setting {
    public final String name;
    /** Скрытые настройки не показываются в меню, но сохраняются в конфиг. */
    public boolean hidden;

    protected Setting(String name) { this.name = name; }

    /** Совпадает ли значение с заводским (тогда кнопка сброса не нужна). */
    public boolean isDefault() { return true; }
    /** Вернуть значение по умолчанию. */
    public void reset() {}

    public abstract JsonElement save();
    public abstract void load(JsonElement element);
}
