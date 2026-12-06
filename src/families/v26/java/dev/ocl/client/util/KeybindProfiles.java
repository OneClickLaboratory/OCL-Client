package dev.ocl.client.util;

import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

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
        for (KeyMapping kb : Minecraft.getInstance().options.keyMappings) {
            m.put(Compat.keyId(kb), kb.saveString());
        }
        data().put(name, m);
        DataStore.save(FILE, data());
        return true;
    }

    public static boolean apply(String name) {
        Map<String, String> m = data().get(name);
        if (m == null) return false;
        Minecraft mc = Minecraft.getInstance();
        for (KeyMapping kb : mc.options.keyMappings) {
            String v = m.get(Compat.keyId(kb));
            if (v == null) continue;
            try {
                kb.setKey(InputConstants.getKey(v));
            } catch (Exception ignored) {}
        }
        KeyMapping.resetMapping();
        mc.options.save();
        return true;
    }

    public static void delete(String name) {
        if (data().remove(name) != null) DataStore.save(FILE, data());
    }
}
