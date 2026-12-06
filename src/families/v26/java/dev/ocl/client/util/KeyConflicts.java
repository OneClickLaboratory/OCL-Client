package dev.ocl.client.util;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

/** Ищет, чем уже занята клавиша: функцией или биндом OCL-Client, обычным управлением Minecraft или другим модом. */
public final class KeyConflicts {
    private KeyConflicts() {}

    /**
     * @param code клавиша (коды >= 1000 — кнопки мыши)
     * @param self настройка или бинд, которому назначаем клавишу (его самого не считаем)
     * @return описание того, что занимает клавишу, или null, если свободна
     */
    public static String find(int code, Object self) { return find(code, self, true); }

    /** То же, но без биндов Биндера — только функции, управление Minecraft и другие моды. */
    public static String findExternal(int code) { return find(code, null, false); }

    private static String find(int code, Object self, boolean withBinds) {
        if (code < 0) return null;

        for (Module m : ModuleManager.all()) {
            for (Setting s : m.getSettings()) {
                if (s instanceof KeybindSetting k && k != self && k.get() == code) {
                    return "OCL-Client: функция «" + m.name + "» (" + k.name + ")";
                }
            }
        }
        if (withBinds) for (BindManager.Bind b : BindManager.all()) {
            if (b != self && b.key == code) return "OCL-Client: бинд «" + BindManager.label(b) + "» в Биндере";
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return null;
        String tk;
        try {
            tk = code >= KeybindSetting.MOUSE_BASE
                    ? InputConstants.Type.MOUSE.getOrCreate(code - KeybindSetting.MOUSE_BASE).getName()
                    : InputConstants.Type.KEYSYM.getOrCreate(code).getName();
        } catch (Exception e) {
            return null;
        }
        for (KeyMapping kb : mc.options.keyMappings) {
            if (kb.isUnbound() || !kb.saveString().equals(tk)) continue;
            String cat = Compat.keyCategory(kb);
            String owner;
            if (cat.startsWith("key.categories.")) owner = "Minecraft";
            else if (cat.contains("oclclient")) owner = "OCL-Client";
            else owner = "мод «" + I18n.get(cat) + "»";
            return owner + ": " + I18n.get(Compat.keyId(kb));
        }
        return null;
    }

    /** Готовая фраза для вывода или null. */
    public static String warning(int code, Object self) {
        String f = find(code, self);
        return f == null ? null : "Клавиша «" + BindManager.keyName(code) + "» уже занята — " + f;
    }
}
