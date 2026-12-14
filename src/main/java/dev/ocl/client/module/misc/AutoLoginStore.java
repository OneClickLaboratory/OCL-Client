package dev.ocl.client.module.misc;

import dev.ocl.client.util.DataStore;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Пароли серверов для автовхода: config/oclclient/autologin.json.
 * Ключ — адрес сервера без порта 25565 (как в AutoConfig), значение — пароль.
 * Пароль хранится локально в открытом виде: это удобно, но не секрет от того,
 * у кого есть доступ к папке config.
 */
public final class AutoLoginStore {
    private static final String FILE = "autologin.json";

    private static final class State {
        Map<String, String> passwords = new LinkedHashMap<>();
    }

    private static State state;

    private AutoLoginStore() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state.passwords == null) state.passwords = new LinkedHashMap<>();
        }
        return state;
    }

    /** Приводит адрес к виду, по которому ищется пароль. */
    public static String normalizeKey(String address) {
        String a = address == null ? "" : address.trim().toLowerCase(Locale.ROOT);
        while (a.startsWith("/")) a = a.substring(1);
        while (a.endsWith("/")) a = a.substring(0, a.length() - 1);
        if (a.endsWith(":25565")) a = a.substring(0, a.length() - 6);
        return a;
    }

    public static String get(String address) {
        String key = normalizeKey(address);
        return key.isEmpty() ? null : st().passwords.get(key);
    }

    public static void put(String address, String password) {
        String key = normalizeKey(address);
        if (key.isEmpty()) return;
        if (password == null || password.isEmpty()) st().passwords.remove(key);
        else st().passwords.put(key, password);
        DataStore.save(FILE, st());
    }

    public static void remove(String address) {
        String key = normalizeKey(address);
        if (key.isEmpty()) return;
        st().passwords.remove(key);
        DataStore.save(FILE, st());
    }

    public static Map<String, String> all() {
        return new LinkedHashMap<>(st().passwords);
    }

    public static boolean isEmpty() {
        return st().passwords.isEmpty();
    }
}
