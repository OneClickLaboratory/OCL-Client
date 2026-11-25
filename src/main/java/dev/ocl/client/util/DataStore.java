package dev.ocl.client.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Простое хранилище JSON-файлов в config/oclclient/. */
public final class DataStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private DataStore() {}

    private static Path dir() { return FabricLoader.getInstance().getConfigDir().resolve("oclclient"); }

    public static <T> T load(String file, Type type, T def) {
        try {
            Path p = dir().resolve(file);
            if (!Files.exists(p)) return def;
            T t = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), type);
            return t == null ? def : t;
        } catch (Exception e) {
            e.printStackTrace();
            return def;
        }
    }

    public static void save(String file, Object o) {
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve(file), GSON.toJson(o), StandardCharsets.UTF_8);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
