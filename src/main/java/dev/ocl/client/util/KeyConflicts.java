package dev.ocl.client.util;

import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.Setting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.InputUtil;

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

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options == null) return null;
        String tk;
        try {
            tk = code >= KeybindSetting.MOUSE_BASE
                    ? InputUtil.Type.MOUSE.createFromCode(code - KeybindSetting.MOUSE_BASE).getTranslationKey()
                    : InputUtil.Type.KEYSYM.createFromCode(code).getTranslationKey();
        } catch (Exception e) {
            return null;
        }
        for (KeyBinding kb : mc.options.allKeys) {
            if (kb.isUnbound() || !kb.getBoundKeyTranslationKey().equals(tk)) continue;
            String cat = Compat.keyCategory(kb);
            String owner;
            if (cat.startsWith("key.categories.")) owner = "Minecraft";
            else if (cat.contains("oclclient")) owner = "OCL-Client";
            else owner = "мод «" + I18n.translate(cat) + "»";
            return owner + ": " + I18n.translate(Compat.keyId(kb));
        }
        return null;
    }

    /** Готовая фраза для вывода или null. */
    public static String warning(int code, Object self) {
        String f = find(code, self);
        return f == null ? null : "Клавиша «" + BindManager.keyName(code) + "» уже занята — " + f;
    }
}
