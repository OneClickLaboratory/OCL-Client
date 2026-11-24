package dev.ocl.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;

/** Кнопка в настройках модуля (ничего не сохраняет). */
public class ButtonSetting extends Setting {
    public final Runnable action;

    public ButtonSetting(String name, Runnable action) { super(name); this.action = action; }

    @Override public JsonElement save() { return JsonNull.INSTANCE; }
    @Override public void load(JsonElement element) {}
}
