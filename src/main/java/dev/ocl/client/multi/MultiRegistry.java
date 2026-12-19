package dev.ocl.client.multi;

import com.google.gson.Gson;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Общий для всех инстансов каталог ~/.oclclient/multi: каждый процесс пишет свой
 * heartbeat-файл, остальные читают список запущенных инстансов.
 */
public final class MultiRegistry {
    public static final String DIR_PROP = "oclclient.multi.dir";
    private static final long STALE_MS = 6000;
    private static final Gson GSON = new Gson();

    private static File dir;
    private static File instancesDir;

    private MultiRegistry() {}

    public static synchronized void init() {
        if (dir != null) return;
        String custom = System.getProperty(DIR_PROP);
        if (custom != null && !custom.isBlank()) dir = new File(custom);
        else dir = new File(System.getProperty("user.home"), ".oclclient" + File.separator + "multi");
        instancesDir = new File(dir, "instances");
        instancesDir.mkdirs();
    }

    public static File dir() {
        init();
        return dir;
    }

    private static File instancesDir() {
        init();
        return instancesDir;
    }

    public static void write(InstanceInfo info) {
        try {
            String json = GSON.toJson(info);
            File target = new File(instancesDir(), info.id + ".json");
            File tmp = new File(instancesDir(), info.id + ".json.tmp");
            Files.writeString(tmp.toPath(), json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Throwable ignored) {
            // общий каталог может быть временно недоступен — следующий heartbeat повторит попытку
        }
    }

    public static void remove(String id) {
        if (id == null || id.isEmpty()) return;
        try {
            Files.deleteIfExists(new File(instancesDir(), id + ".json").toPath());
        } catch (Throwable ignored) {}
    }

    /** Все живые чужие инстансы (файлы с устаревшим heartbeat или мёртвым pid игнорируются). */
    public static List<InstanceInfo> list() {
        List<InstanceInfo> out = new ArrayList<>();
        File[] files = instancesDir().listFiles((d, name) -> name.endsWith(".json"));
        if (files == null) return out;
        long now = System.currentTimeMillis();
        for (File f : files) {
            try {
                String json = Files.readString(f.toPath(), StandardCharsets.UTF_8);
                InstanceInfo info = GSON.fromJson(json, InstanceInfo.class);
                if (info == null || info.id == null || info.id.isEmpty()) continue;
                if (now - info.heartbeat > STALE_MS) {
                    // давно не обновлялся — считаем процесс упавшим и подчищаем файл
                    if (now - info.heartbeat > STALE_MS * 3) {
                        try { Files.deleteIfExists(f.toPath()); } catch (Throwable ignored) {}
                    }
                    continue;
                }
                if (info.pid > 0 && ProcessHandle.of(info.pid).map(ph -> !ph.isAlive()).orElse(true)) {
                    try { Files.deleteIfExists(f.toPath()); } catch (Throwable ignored) {}
                    continue;
                }
                if (info.port <= 0) continue;
                out.add(info);
            } catch (Throwable ignored) {}
        }
        out.sort(Comparator.comparingLong((InstanceInfo i) -> i.started).thenComparing(i -> i.id));
        return out;
    }

    public static InstanceInfo find(String id) {
        if (id == null) return null;
        for (InstanceInfo i : list()) if (id.equals(i.id)) return i;
        return null;
    }
}
