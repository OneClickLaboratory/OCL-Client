package dev.ocl.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.setting.Setting;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

/** Текущая конфигурация (oclclient.json) и именованные профили (config/oclclient/profiles/*.json). */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("oclclient.json");
    private static final Path PROFILES = FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("profiles");

    private ConfigManager() {}

    // ---------- сериализация ----------
    static JsonObject toJson() {
        JsonObject root = new JsonObject();
        for (Module m : ModuleManager.all()) {
            JsonObject o = new JsonObject();
            o.addProperty("enabled", m.isEnabled());
            JsonObject s = new JsonObject();
            for (Setting st : m.getSettings()) s.add(st.name, st.save());
            o.add("settings", s);
            root.add(m.name, o);
        }
        return root;
    }

    static void fromJson(JsonObject root) {
        for (Module m : ModuleManager.all()) {
            String key = m.name;
            // старое название функции (AdvancedMinecraft → AppleSkin): подтягиваем сохранённые настройки
            if (!root.has(key) && key.equals("AppleSkin") && root.has("AdvancedMinecraft")) key = "AdvancedMinecraft";
            if (!root.has(key)) continue;
            JsonObject o = root.getAsJsonObject(key);
            if (o.has("enabled")) m.setEnabled(o.get("enabled").getAsBoolean());
            if (o.has("settings")) {
                JsonObject s = o.getAsJsonObject("settings");
                for (Setting st : m.getSettings()) {
                    if (s.has(st.name)) st.load(s.get(st.name));
                    else if (st.name.equals("Непрозрачность фона (%)") && s.has("Прозрачность фона (%)"))
                        st.load(s.get("Прозрачность фона (%)"));
                    else if (st.name.equals("Непрозрачность текста (%)") && s.has("Прозрачность текста (%)"))
                        st.load(s.get("Прозрачность текста (%)"));
                }
            }
        }
    }

    private static void write(Path file) { write(file, toJson()); }

    static void write(Path file, JsonObject json) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static boolean read(Path file) {
        try {
            if (!Files.exists(file)) return false;
            JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
            if (root == null) return false;
            fromJson(root);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    // ---------- текущая конфигурация ----------
    public static void save() {
        // пока на сервере применён его конфиг, в основном файле лежит обычная конфигурация, а изменения уходят в конфиг сервера
        if (AutoConfig.active()) {
            write(FILE, AutoConfig.baseline());
            AutoConfig.persistProfile();
        } else {
            write(FILE);
        }
    }
    public static void load() { read(FILE); }

    // ---------- профили ----------
    public static String sanitize(String name) {
        if (name == null) return "";
        return name.trim().replaceAll("[^\\p{L}\\p{N} _\\-]", "").trim();
    }

    static Path profile(String name) { return PROFILES.resolve(sanitize(name) + ".json"); }

    public static List<String> listProfiles() {
        List<String> r = new ArrayList<>();
        try {
            if (!Files.isDirectory(PROFILES)) return r;
            try (Stream<Path> s = Files.list(PROFILES)) {
                s.map(p -> p.getFileName().toString())
                        .filter(n -> n.endsWith(".json"))
                        .map(n -> n.substring(0, n.length() - 5))
                        .forEach(r::add);
            }
        } catch (IOException ignored) {}
        Collections.sort(r, String.CASE_INSENSITIVE_ORDER);
        return r;
    }

    public static boolean saveProfile(String name) {
        if (sanitize(name).isEmpty()) return false;
        write(profile(name));
        return true;
    }

    public static boolean profileExists(String name) {
        return !sanitize(name).isEmpty() && Files.exists(profile(name));
    }

    /** Применяет профиль к текущим настройкам, не трогая основной файл (нужно автоконфигу). */
    static boolean applyProfile(String name) { return read(profile(name)); }

    public static boolean loadProfile(String name) {
        boolean ok = read(profile(name));
        if (ok) save();
        return ok;
    }

    public static boolean deleteProfile(String name) {
        try {
            return Files.deleteIfExists(profile(name));
        } catch (IOException e) {
            return false;
        }
    }
}
