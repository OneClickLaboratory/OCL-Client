package dev.ocl.client.util;

import com.google.gson.reflect.TypeToken;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Пресеты клавиш управления Minecraft. Хранятся в config/oclclient/keybind_profiles.json. */
public final class KeybindProfiles {
    private static final String FILE = "keybind_profiles.json";
    private static Map<String, Map<String, String>> profiles;

    private KeybindProfiles() {}

    private static Map<String, Map<String, String>> data() {
        if (profiles == null) {
            profiles = DataStore.load(FILE, new TypeToken<LinkedHashMap<String, Map<String, String>>>() {}.getType(),
                    new LinkedHashMap<String, Map<String, String>>());
        }
        return profiles;
    }

    public static List<String> names() { return new ArrayList<>(data().keySet()); }

    public static boolean saveCurrent(String name) {
        name = name == null ? "" : name.trim();
        if (name.isEmpty()) return false;
        Map<String, String> m = new LinkedHashMap<>();
        for (KeyBinding kb : MinecraftClient.getInstance().options.allKeys) {
            m.put(kb.getTranslationKey(), kb.getBoundKeyTranslationKey());
        }
        data().put(name, m);
        DataStore.save(FILE, data());
        return true;
    }

    public static boolean apply(String name) {
        Map<String, String> m = data().get(name);
        if (m == null) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        for (KeyBinding kb : mc.options.allKeys) {
            String v = m.get(kb.getTranslationKey());
            if (v == null) continue;
            try {
                kb.setBoundKey(InputUtil.fromTranslationKey(v));
            } catch (Exception ignored) {}
        }
        KeyBinding.updateKeysByCode();
        mc.options.write();
        return true;
    }

    public static void delete(String name) {
        if (data().remove(name) != null) DataStore.save(FILE, data());
    }
}
