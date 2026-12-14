package dev.ocl.client.maker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Проекты Maker на диске: config/oclclient/maker/{skins,crosshairs,cursors,textures}. */
public final class MakerStore {
    public static final String SKINS = "skins", CROSSHAIRS = "crosshairs", CURSORS = "cursors", TEXTURES = "textures";
    private static final Gson GSON = new GsonBuilder().create();

    private MakerStore() {}

    public static Path root() {
        return FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("maker");
    }

    public static Path dir(String kind) {
        Path d = root().resolve(kind);
        try { Files.createDirectories(d); } catch (IOException ignored) {}
        return d;
    }

    /** Имя проекта → безопасное имя файла. */
    public static String safe(String name) {
        String s = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|.]", "_").trim();
        if (s.length() > 40) s = s.substring(0, 40).trim();
        return s.isEmpty() ? "Проект" : s;
    }

    /** Имена проектов вида (имя + ext), по алфавиту. */
    public static List<String> names(String kind, String ext) {
        List<String> r = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir(kind))) {
            for (Path p : s.toList()) {
                String fn = p.getFileName().toString();
                if (fn.toLowerCase(Locale.ROOT).endsWith(ext)) r.add(fn.substring(0, fn.length() - ext.length()));
            }
        } catch (IOException ignored) {}
        r.sort(String::compareToIgnoreCase);
        return r;
    }

    public static boolean exists(String kind, String file) { return Files.exists(dir(kind).resolve(file)); }

    public static void write(String kind, String file, byte[] data) throws IOException {
        Files.write(dir(kind).resolve(file), data);
    }

    public static byte[] read(String kind, String file) {
        try {
            Path p = dir(kind).resolve(file);
            return Files.isRegularFile(p) ? Files.readAllBytes(p) : null;
        } catch (IOException e) {
            return null;
        }
    }

    public static void saveJson(String kind, String file, Object o) throws IOException {
        write(kind, file, GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
    }

    public static <T> T loadJson(String kind, String file, Class<T> type) {
        byte[] b = read(kind, file);
        if (b == null) return null;
        try {
            return GSON.fromJson(new String(b, StandardCharsets.UTF_8), type);
        } catch (Exception e) {
            return null;
        }
    }

    public static void delete(String kind, String file) {
        try { Files.deleteIfExists(dir(kind).resolve(file)); } catch (IOException ignored) {}
    }

    /** Файл из ресурсов игры: textures/&lt;rel&gt; (учитывает включённые ресурспаки). null, если нет. */
    public static byte[] gameTexture(String rel) {
        try {
            var res = MinecraftClient.getInstance().getResourceManager().getResource(Identifier.of("minecraft", "textures/" + rel));
            if (res.isEmpty()) return null;
            try (InputStream in = res.get().getInputStream()) { return in.readAllBytes(); }
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- форматы проектов

    public static final class SkinMeta {
        public boolean slim;
    }

    public static final class TexProject {
        public String target = "";
        public int w = 16, h = 16;
        public List<int[]> frames = new ArrayList<>();
        public int frametime = 2;
        public boolean interpolate;
    }
}
