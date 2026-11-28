package dev.ocl.client.config;

import com.google.gson.JsonObject;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Автоконфиг: у каждого сервера свой конфиг.
 * Заходишь на сервер: если для него есть привязанный профиль — он применяется, если нет — профиль создаётся
 * из текущих настроек и привязывается. Выходишь: изменения сохраняются в конфиг сервера (по желанию),
 * а настройки возвращаются к тем, что были до входа. Привязки лежат в config/oclclient/autoconfig.json.
 */
public final class AutoConfig {
    private static final String FILE = "autoconfig.json";

    private static final class State {
        boolean enabled = true;
        boolean saveBack = true;
        Map<String, String> binds = new LinkedHashMap<>();
    }

    private static State state;
    private static JsonObject baseline;
    private static String server, profile;

    private AutoConfig() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state.binds == null) state.binds = new LinkedHashMap<>();
        }
        return state;
    }

    private static void saveState() { DataStore.save(FILE, st()); }

    // ---------- настройки ----------
    public static boolean enabled() { return st().enabled; }
    public static boolean saveBack() { return st().saveBack; }

    public static void setEnabled(boolean v) {
        st().enabled = v;
        saveState();
        if (v) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (server == null && mc.getCurrentServerEntry() != null) onJoin();
        }
    }

    public static void setSaveBack(boolean v) {
        st().saveBack = v;
        saveState();
    }

    // ---------- состояние ----------
    public static boolean active() { return server != null && baseline != null; }
    static JsonObject baseline() { return baseline; }
    /** Адрес сервера, для которого сейчас применён конфиг (или null). */
    public static String currentServer() { return server; }
    public static String currentProfile() { return profile; }
    public static boolean isBound(String profileName) { return active() && profileName != null && profileName.equals(profile); }

    /** Подключён ли ты к серверу (в одиночной игре автоконфиг не работает). */
    public static boolean onServer() { return MinecraftClient.getInstance().getCurrentServerEntry() != null; }

    public static String keyOf(ServerInfo si) {
        String a = si.address == null ? "" : si.address.trim().toLowerCase(Locale.ROOT);
        if (a.endsWith(":25565")) a = a.substring(0, a.length() - 6);
        return a;
    }

    // ---------- вход / выход ----------
    public static void onJoin() {
        if (!st().enabled) return;
        ServerInfo si = MinecraftClient.getInstance().getCurrentServerEntry();
        if (si == null) return;
        if (server != null) onLeave();
        String key = keyOf(si);
        if (key.isEmpty()) return;

        baseline = ConfigManager.toJson();
        String prof = st().binds.get(key);
        boolean created = false;
        if (prof == null || !ConfigManager.profileExists(prof)) {
            prof = "Сервер " + key.replace('.', '_').replace(':', '_');
            st().binds.put(key, prof);
            saveState();
            ConfigManager.saveProfile(prof);
            created = true;
        } else {
            ConfigManager.applyProfile(prof);
        }
        server = key;
        profile = prof;
        Toasts.push(created ? "Автоконфиг: создан конфиг сервера" : "Автоконфиг: " + prof);
    }

    public static void onLeave() {
        if (server == null) return;
        try {
            persistProfile();
            if (baseline != null) ConfigManager.fromJson(baseline);
        } finally {
            baseline = null;
            server = null;
            profile = null;
        }
    }

    /** Сохраняет текущие настройки в конфиг сервера (если включено «сохранять изменения»). */
    static void persistProfile() {
        if (server != null && profile != null && st().saveBack) ConfigManager.saveProfile(profile);
    }

    /** Привязывает выбранный профиль к серверу, на котором ты сейчас, и сразу применяет его. */
    public static boolean bindCurrent(String prof) {
        if (!active() || prof == null || !ConfigManager.profileExists(prof)) return false;
        if (!prof.equals(profile)) persistProfile();
        ConfigManager.applyProfile(prof);
        st().binds.put(server, prof);
        saveState();
        profile = prof;
        return true;
    }
}
