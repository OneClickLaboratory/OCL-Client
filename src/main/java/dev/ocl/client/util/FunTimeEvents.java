package dev.ocl.client.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Клиент публичного API FunTime: ближайшие ивенты на анархиях.
 * Список серверов берётся из servers-info (он живой и меняется), события — из events-info.
 * Запросы идут в одном фоновом потоке, результат кэшируется и обновляется раз в 30 секунд.
 */
public final class FunTimeEvents {
    private FunTimeEvents() {}

    /** Публичный токен из FunTime API. Можно переопределить через -Docl.funtime.token=... */
    private static final String TOKEN = System.getProperty("ocl.funtime.token", "82e3fce25fb3d243dd2b86446f0ef097");
    private static final long REFRESH_MS = 30_000L;
    private static final long SERVERS_REFRESH_MS = 10 * 60_000L;
    private static final int BATCH = 30;

    public static final class Event {
        public final String server;
        public final String id;
        public final String type;
        public final String phase;
        public final String loot;
        public final int x, y, z;
        public final boolean locationAnnounced;
        private final long secondsLeft;
        private final long fetchedAt;

        private Event(String server, String id, String type, String phase, String loot,
                      long secondsLeft, boolean locationAnnounced, int x, int y, int z) {
            this.server = server;
            this.id = id;
            this.type = type;
            this.phase = phase;
            this.loot = loot;
            this.secondsLeft = secondsLeft;
            this.locationAnnounced = locationAnnounced;
            this.x = x;
            this.y = y;
            this.z = z;
            this.fetchedAt = System.currentTimeMillis();
        }

        /** Сколько секунд осталось с учётом времени, прошедшего с момента ответа API. */
        public long secondsLeftNow() {
            long elapsed = (System.currentTimeMillis() - fetchedAt) / 1000L;
            return Math.max(0, secondsLeft - elapsed);
        }

        public boolean running() {
            return "RUNNING".equals(phase);
        }

        /** Ивент уже идёт на сервере (в том числе лутается или завершается). */
        public boolean active() {
            return "RUNNING".equals(phase) || "LOOTING".equals(phase) || "STOPPING".equals(phase);
        }

        public boolean hasUsefulLocation() {
            return locationAnnounced && (x != 0 || z != 0);
        }

        public String name() {
            switch (id) {
                case "deathchest": return "Сундук смерти";
                case "mystic": return "Мистик";
                case "beacon": return "Маяк";
                case "meteor_rain": return "Метеорит";
                case "hellm": return "Шлем ада";
                case "helm": return "Шлем";
                case "altar": return "Алтарь";
                case "altarundead": return "Алтарь нежити";
                case "express": return "Экспресс";
                case "santa": return "Санта";
                case "vulkan": return "Вулкан";
                case "airdrop": return "Аирдроп";
                case "myst_beacon": return "Мист. маяк";
                default: break;
            }
            if ("system".equalsIgnoreCase(type)) return "Системный ивент";
            String base = !id.isEmpty() ? id : type;
            if (base.isEmpty()) return "Ивент";
            String s = base.replace('_', ' ').trim();
            if (s.isEmpty()) return "Ивент";
            return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }

        public String phaseLabel() {
            switch (phase) {
                case "RUNNING": return "идёт";
                case "ACTIVATING":
                case "STARTING": return "старт";
                case "OPENED": return "открыт";
                case "LOOTING": return "лут";
                case "WAITING": return "ожидание";
                case "STOPPING": return "завершение";
                default: return phase.toLowerCase(Locale.ROOT).replace('_', ' ');
            }
        }
    }

    private static final Object LOCK = new Object();
    private static final List<Event> EVENTS = new ArrayList<>();
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "OCL-FunTimeEvents");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean fetching;
    private static volatile String status = "Загрузка…";
    private static volatile long lastAttempt;
    private static volatile long lastSuccess;
    private static volatile List<String> serverCache = Collections.emptyList();
    private static volatile long serversFetchedAt;

    /** Обновляет список, если прошло больше 30 секунд с прошлой попытки. */
    public static void ensureFresh() {
        if (!fetching && System.currentTimeMillis() - lastAttempt >= REFRESH_MS) refresh();
    }

    /** Принудительно обновляет список в фоне. */
    public static void refresh() {
        if (fetching) return;
        fetching = true;
        lastAttempt = System.currentTimeMillis();
        status = "Обновление…";
        EXEC.submit(() -> {
            try {
                long now = System.currentTimeMillis();
                List<String> servers = serverCache;
                if (servers.isEmpty() || now - serversFetchedAt > SERVERS_REFRESH_MS) {
                    servers = fetchServers();
                    serverCache = servers;
                    serversFetchedAt = now;
                }
                if (servers.isEmpty()) {
                    status = "Серверы FunTime не найдены";
                    return;
                }

                List<Event> all = new ArrayList<>();
                for (int i = 0; i < servers.size(); i += BATCH) {
                    List<String> batch = servers.subList(i, Math.min(i + BATCH, servers.size()));
                    all.addAll(fetchBatch(batch));
                }
                synchronized (LOCK) {
                    EVENTS.clear();
                    EVENTS.addAll(all);
                }
                status = all.isEmpty() ? "Ивентов сейчас нет" : "";
                lastSuccess = System.currentTimeMillis();
            } catch (ApiException ex) {
                status = ex.getMessage();
            } catch (Exception ex) {
                status = "Ошибка сети: " + shortMessage(ex);
            } finally {
                fetching = false;
            }
        });
    }

    public static List<Event> snapshot() {
        synchronized (LOCK) {
            return new ArrayList<>(EVENTS);
        }
    }

    /** Отсортированная копия для интерфейса. */
    public static List<Event> snapshot(boolean onlyPending, boolean byServer) {
        List<Event> list = snapshot();
        if (onlyPending) list.removeIf(Event::active);
        if (byServer) {
            list.sort(Comparator.comparing(e -> e.server));
        } else {
            list.sort(Comparator.comparingLong(Event::secondsLeftNow));
        }
        return list;
    }

    public static String status() {
        return status;
    }

    public static boolean fetching() {
        return fetching;
    }

    public static long lastSuccess() {
        return lastSuccess;
    }

    public static String shortServer(String server) {
        return server.replace("anarchy", "an");
    }

    public static String formatTime(long seconds) {
        if (seconds <= 0) return "сейчас";
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return h + "ч " + String.format(Locale.ROOT, "%02dм", m);
        if (m > 0) return m + "м " + String.format(Locale.ROOT, "%02dс", s);
        return s + "с";
    }

    private static List<String> fetchServers() throws Exception {
        JsonObject root = request("https://api.funtime.su/method/servers-info");
        JsonArray response = root.has("response") ? root.getAsJsonArray("response") : null;
        if (response == null) return Collections.emptyList();
        List<String> servers = new ArrayList<>();
        for (JsonElement el : response) {
            if (!el.isJsonPrimitive()) continue;
            String name = el.getAsString();
            if (!name.isEmpty()) servers.add(name);
        }
        Collections.sort(servers);
        return servers;
    }

    private static List<Event> fetchBatch(List<String> servers) throws Exception {
        String urlStr = "https://api.funtime.su/method/events-info?event-type=all&server-type="
                + String.join(",", servers);
        JsonObject root = request(urlStr);
        JsonArray response = root.has("response") ? root.getAsJsonArray("response") : null;
        if (response == null) return new ArrayList<>();

        List<Event> result = new ArrayList<>();
        for (JsonElement serverEl : response) {
            if (!serverEl.isJsonObject()) continue;
            JsonObject serverObj = serverEl.getAsJsonObject();
            String server = optString(serverObj, "server", "?");
            JsonArray events = serverObj.has("events") ? serverObj.getAsJsonArray("events") : null;
            if (events == null) continue;

            for (JsonElement eventEl : events) {
                if (!eventEl.isJsonObject()) continue;
                JsonObject event = eventEl.getAsJsonObject();

                String phase = optString(event, "phase", "");
                String id = optString(event, "id", "");
                // Служебные системные записи без id/phase (просто таймер сервера) не показываем.
                if (id.isEmpty() || phase.isEmpty()) continue;
                if ("CLOSED".equals(phase) || "FINISHED".equals(phase) || "ENDED".equals(phase)) continue;
                if ("myst_beacon".equals(id)) continue;

                String type = optString(event, "event-type", "");
                long secondsLeft = event.has("time-seconds-left") && !event.get("time-seconds-left").isJsonNull()
                        ? event.get("time-seconds-left").getAsLong() : 0L;
                String loot = optString(event, "loot", "");
                if ("null".equals(loot)) loot = "";

                boolean announced = event.has("location-announced")
                        && !event.get("location-announced").isJsonNull()
                        && event.get("location-announced").getAsBoolean();
                int lx = 0, ly = 0, lz = 0;
                if (announced && event.has("location-event") && event.get("location-event").isJsonObject()) {
                    JsonObject loc = event.getAsJsonObject("location-event");
                    lx = optInt(loc, "x", 0);
                    ly = optInt(loc, "y", 0);
                    lz = optInt(loc, "z", 0);
                }

                result.add(new Event(server, id, type, phase, loot, secondsLeft, announced, lx, ly, lz));
            }
        }
        return result;
    }

    private static JsonObject request(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Authorization-Token", TOKEN);
        conn.setRequestProperty("Accept", "application/json");
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);

        int code = conn.getResponseCode();
        String body = read(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());

        if (code == 401) throw new ApiException("Неверный токен FunTime");
        if (code == 402) throw new ApiException("Лимит запросов FunTime");
        if (code != 200) throw new ApiException("Ошибка FunTime: HTTP " + code);

        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        if (root.has("success") && !root.get("success").getAsBoolean()) {
            String msg = root.has("error-message") ? root.get("error-message").getAsString() : "Ошибка FunTime";
            throw new ApiException(msg);
        }
        return root;
    }

    private static String optString(JsonObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        return obj.get(key).getAsString();
    }

    private static int optInt(JsonObject obj, String key, int fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        try {
            return obj.get(key).getAsInt();
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String read(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    private static String shortMessage(Exception ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isEmpty()) return ex.getClass().getSimpleName();
        return msg.length() > 80 ? msg.substring(0, 80) + "…" : msg;
    }

    private static final class ApiException extends Exception {
        private ApiException(String message) {
            super(message);
        }
    }
}
