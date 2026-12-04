package dev.ocl.client.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

/**
 * Какие разрешения выданы скриптам. Разрешение привязано к имени файла и к хэшу его текста:
 * если файл изменился (например, его подменили), права сбрасываются и нужно разрешить заново.
 */
public final class ScriptPerms {
    /** Разрешения, которые вообще существуют. */
    public static final Set<String> KNOWN = Set.of("java");

    static final class Entry {
        String hash = "";
        List<String> perms = new ArrayList<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Map<String, Entry> map;

    private ScriptPerms() {}

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("script_perms.json"); }

    public static String sha256(String text) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static synchronized Map<String, Entry> map() {
        if (map != null) return map;
        map = new LinkedHashMap<>();
        try {
            if (Files.exists(file())) {
                Map<String, Entry> m = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), new TypeToken<Map<String, Entry>>() {}.getType());
                if (m != null) map.putAll(m);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return map;
    }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(map()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Выданные этому файлу разрешения; пусто, если файл менялся после выдачи. */
    public static synchronized Set<String> granted(String file, String hash) {
        Entry e = map().get(file);
        if (e == null || hash.isEmpty() || !hash.equals(e.hash)) return Set.of();
        Set<String> r = new HashSet<>(e.perms);
        r.retainAll(KNOWN);
        return r;
    }

    public static synchronized void grant(String file, String hash, Collection<String> perms) {
        Entry e = new Entry();
        e.hash = hash;
        for (String p : perms) if (KNOWN.contains(p) && !e.perms.contains(p)) e.perms.add(p);
        map().put(file, e);
        save();
    }

    public static synchronized boolean revoke(String file) {
        boolean had = map().remove(file) != null;
        if (had) save();
        return had;
    }
}
