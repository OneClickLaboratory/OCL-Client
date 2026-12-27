package dev.ocl.client.cloud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.Toasts;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Облачный аккаунт OCL (сайт и API на SpaceWeb): вход через сайт (connect.html, device flow), каталог косметики,
 * привязка Minecraft-профиля, синхронизация надетой косметики и её отображение у других игроков.
 * Все сетевые запросы идут в фоне; состояние хранится в config/oclclient/ocl_account.json.
 */
public final class OclCloud {
    /** Адрес сайта и API. Можно поменять здесь или в config/oclclient/ocl_account.json → apiBase. */
    public static final String DEFAULT_API_BASE = "http://fedorbovin.temp.swtest.ru";

    private static final String STATE_FILE = "ocl_account.json";
    private static final String CATALOG_FILE = "ocl_catalog.json";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final Object LOCK = new Object();

    // ------------------------------------------------------------------ данные

    public static final class State {
        public String apiBase = "";
        public String token = "";
        public String tokenExpiresAt = "";
        public String userId = "";
        public String username = "";
        public String telegramUsername = "";
        public String role = "user";
        public String tier = "free";
        public String premiumUntil = "";
        public boolean premiumActive = false;
        public int premiumTier = 0;
        public List<String> owned = new ArrayList<>();
        public String installId = "";
        public String mcUuid = "";
        public String mcUsername = "";
        public String equippedCape = "";
        public String equippedBandana = "";
        public String equippedShield = "";
    }

    public static final class User {
        public String id;
        public String username;
        public String role;
        public String tier;
        public String telegram_username;
        public String premium_until;
        public boolean premium_active;
        public int premium_tier;
        public String premium_tier_label;
        public List<String> owned;
        public long telegram_id;
    }

    public static final class OwnedEntry {
        public String item_id;
        public String source;
        public String acquired_at;
    }

    public static final class EquippedDto {
        public String cape;
        public String bandana;
        public String shield;
        public String updated_at;
    }

    public static final class MinecraftDto {
        public String uuid;
        public String username;
        public String linked_at;
    }

    public static final class RemoteItem {
        public String id = "";
        public String title = "";
        public String slot = "";
        public boolean bundled = false;
        public int price_cents = 0;
        public boolean premium_only = false;
        public int tier_level = 1;
        public String tier_label = "";
        public int texture_w = 0;
        public int texture_h = 0;
        public int icon_w = 64;
        public int icon_h = 64;
        public String texture_url;
        public String icon_url;
        public boolean active = true;
        public int sort = 0;
    }

    private static final class MeResponse {
        User user;
        List<OwnedEntry> owned;
        EquippedDto equipped;
        MinecraftDto minecraft;
    }

    private static final class CatalogResponse {
        List<RemoteItem> items;
    }

    private static final class CatalogCache {
        List<RemoteItem> items = new ArrayList<>();
    }

    public static final class AuthFlow {
        public final String requestId;
        public final String pollToken;
        public final String botUrl;
        public final String tgUrl;
        public final String loginCommand;
        public final long expiresAt;
        /** Вход через сайт (connect.html): код устройства, код для показа и ссылка на connect.html. */
        public final String deviceCode;
        public final String userCode;
        public final String verificationUrl;
        public final boolean site;

        AuthFlow(String requestId, String pollToken, String botUrl, String tgUrl, String loginCommand, long expiresAt) {
            this.requestId = requestId;
            this.pollToken = pollToken;
            this.botUrl = botUrl;
            this.tgUrl = tgUrl;
            this.loginCommand = loginCommand;
            this.expiresAt = expiresAt;
            this.deviceCode = "";
            this.userCode = "";
            this.verificationUrl = "";
            this.site = false;
        }

        AuthFlow(String deviceCode, String userCode, String verificationUrl, long expiresAt) {
            this.requestId = "";
            this.pollToken = "";
            this.botUrl = "";
            this.tgUrl = "";
            this.loginCommand = "";
            this.expiresAt = expiresAt;
            this.deviceCode = deviceCode;
            this.userCode = userCode;
            this.verificationUrl = verificationUrl;
            this.site = true;
        }
    }

    private record Resp(int status, String body) {}
    private record TokenUser(String token, User user) {}

    private static volatile State state;
    private static volatile AuthFlow authFlow;
    private static volatile String status = "";
    private static volatile boolean busy;
    private static volatile List<String> trackedUuids = List.of();
    private static volatile Map<String, RemoteItem> catalogById = Map.of();
    private static volatile CatalogCache catalogCache = new CatalogCache();
    private static volatile String lastEquippedPayload;
    private static volatile String retryPayload;
    private static volatile long retryAfter;
    private static volatile long nextLinkAttemptAt;
    private static volatile long nextHeartbeatAt;

    private static ScheduledExecutorService exec;
    private static final AtomicBoolean catalogBusy = new AtomicBoolean();
    private static final AtomicBoolean meBusy = new AtomicBoolean();
    private static final Object REFRESH_WAITERS_LOCK = new Object();
    private static final List<java.util.function.Consumer<Boolean>> refreshWaiters = new CopyOnWriteArrayList<>();
    private static volatile boolean initialized;

    // главный поток
    private static String lastLinkRequestKey = "";
    private static String rejectedLinkKey = "";
    private static String linkedPushKey = "";
    private static boolean hadTrackedPlayers;

    private OclCloud() {}

    // ------------------------------------------------------------------ состояние

    private static State st() {
        State s = state;
        if (s == null) {
            synchronized (LOCK) {
                s = state;
                if (s == null) {
                    s = DataStore.load(STATE_FILE, State.class, new State());
                    if (s == null) s = new State();
                    if (s.apiBase == null) s.apiBase = "";
                    if (s.token == null) s.token = "";
                    if (s.tokenExpiresAt == null) s.tokenExpiresAt = "";
                    if (s.userId == null) s.userId = "";
                    if (s.username == null) s.username = "";
                    if (s.telegramUsername == null) s.telegramUsername = "";
                    if (s.role == null || s.role.isEmpty()) s.role = "user";
                    if (s.tier == null || s.tier.isEmpty()) s.tier = "free";
                    if (s.premiumUntil == null) s.premiumUntil = "";
                    if (s.owned == null) s.owned = new ArrayList<>();
                    if (s.installId == null) s.installId = "";
                    if (s.mcUuid == null) s.mcUuid = "";
                    if (s.mcUsername == null) s.mcUsername = "";
                    if (s.equippedCape == null) s.equippedCape = "";
                    if (s.equippedBandana == null) s.equippedBandana = "";
                    if (s.equippedShield == null) s.equippedShield = "";
                    state = s;
                }
            }
        }
        return s;
    }

    private static void saveState() {
        synchronized (LOCK) {
            DataStore.save(STATE_FILE, st());
        }
    }

    private static String apiBase() {
        String b = st().apiBase;
        if (b == null || b.trim().isEmpty()) {
            String sys = System.getProperty("ocl.apiBase", "");
            b = sys.isEmpty() ? DEFAULT_API_BASE : sys;
        }
        b = b.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    private static String token() {
        String t = st().token;
        return t == null ? "" : t;
    }

    public static boolean loggedIn() { return !token().isEmpty(); }
    public static String username() { return st().username; }
    public static String telegramUsername() { return st().telegramUsername; }
    public static String role() { return st().role; }
    public static boolean isAdmin() { return "admin".equals(st().role); }
    public static String mcUuid() { return st().mcUuid; }
    public static String mcUsername() { return st().mcUsername; }
    public static String status() { return status; }
    public static boolean busy() { return busy; }
    public static AuthFlow authFlow() { return authFlow; }
    public static String apiBaseUrl() { return apiBase(); }
    public static String storeUrl() { return apiBase() + "/cosmetics.html"; }

    public static boolean premiumActive() {
        State s = st();
        if (!s.premiumActive) return false;
        if (s.premiumUntil == null || s.premiumUntil.isEmpty()) return true;
        try {
            return java.time.Instant.parse(s.premiumUntil).toEpochMilli() > System.currentTimeMillis();
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static String premiumUntil() { return st().premiumUntil; }

    /** Уровень активной подписки OCL: 0 — нет подписки, 1..3 — Tier Ⅰ..Ⅲ. */
    public static int premiumTier() {
        if (!premiumActive()) return 0;
        int t = st().premiumTier;
        if (t < 1) return 1;
        return Math.min(t, 3);
    }

    /** Подпись активного Tier («Tier Ⅱ»), пустая строка без подписки. */
    public static String premiumTierLabel() {
        int t = premiumTier();
        return t <= 0 ? "" : tierLabel(t);
    }

    /** Подпись уровня Tier: 1 → «Tier Ⅰ», 2 → «Tier Ⅱ», 3 → «Tier Ⅲ». */
    public static String tierLabel(int level) {
        if (level == 1) return "Tier Ⅰ";
        if (level == 2) return "Tier Ⅱ";
        if (level == 3) return "Tier Ⅲ";
        return "";
    }

    public static int ownedCount() {
        synchronized (LOCK) { return st().owned.size(); }
    }

    public static boolean owns(String itemId) {
        if (itemId == null || itemId.isEmpty()) return false;
        synchronized (LOCK) { return st().owned.contains(itemId); }
    }

    private static void setStatus(String s) {
        status = s == null ? "" : s;
    }

    private static void toast(String text) {
        if (text == null || text.isEmpty()) return;
        runMain(() -> Toasts.push(text));
    }

    private static void runMain(Runnable r) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) mc.execute(r);
        } catch (Throwable ignored) {}
    }

    private static ScheduledExecutorService exec() {
        ScheduledExecutorService e = exec;
        if (e != null) return e;
        synchronized (LOCK) {
            if (exec == null) {
                exec = Executors.newScheduledThreadPool(2, r -> {
                    Thread t = new Thread(r, "OCL-Cloud");
                    t.setDaemon(true);
                    return t;
                });
            }
            return exec;
        }
    }

    // ------------------------------------------------------------------ HTTP

    private static Resp send(String method, String path, String jsonBody, String bearer) throws IOException, InterruptedException {
        String url = path.startsWith("http://") || path.startsWith("https://") ? path : apiBase() + path;
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20));
        if (bearer != null && !bearer.isEmpty()) b.header("Authorization", "Bearer " + bearer);
        if (jsonBody != null) {
            b.header("Content-Type", "application/json; charset=utf-8");
            b.method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        } else if ("GET".equals(method)) {
            b.GET();
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Resp(r.statusCode(), r.body());
    }

    private static Resp api(String method, String path, String jsonBody, boolean auth) throws IOException, InterruptedException {
        return send(method, path, jsonBody, auth ? token() : null);
    }

    private static JsonObject parseObj(String body) {
        try {
            JsonElement el = JsonParser.parseString(body == null ? "" : body);
            return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String errorText(Resp r) {
        JsonObject o = parseObj(r.body);
        if (o != null) {
            if (o.has("message") && !o.get("message").isJsonNull()) return o.get("message").getAsString();
            if (o.has("error") && !o.get("error").isJsonNull()) return o.get("error").getAsString();
        }
        return "Ошибка сервера (" + r.status + ")";
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ запуск / тик

    public static void init() {
        if (initialized) return;
        initialized = true;
        State s = st();
        if (s.installId == null || s.installId.isEmpty()) {
            s.installId = UUID.randomUUID().toString();
            saveState();
        }
        // Без входа в аккаунт косметика на своём скине снята (остатки локального выбора не применяем).
        if (!loggedIn()) {
            s.equippedCape = "";
            s.equippedBandana = "";
            s.equippedShield = "";
            saveState();
            Cosmetics.applyCloudEquipped("", "", "");
        } else if (!s.equippedCape.isEmpty() || !s.equippedBandana.isEmpty() || !s.equippedShield.isEmpty()) {
            lastEquippedPayload = s.equippedCape + "|" + s.equippedBandana + "|" + s.equippedShield;
        }
        Cosmetics.setChangeListener(OclCloud::onLocalEquippedChanged);
        exec().execute(OclCloud::refreshCatalogFromCacheOrNetwork);
        if (loggedIn()) {
            refreshMeAsync(true);
            refreshCatalogAsync();
        }
        exec().scheduleWithFixedDelay(OclCloud::scheduledMeRefresh, 90, 90, TimeUnit.SECONDS);
        exec().scheduleWithFixedDelay(OclCloud::scheduledCatalogRefresh, 300, 300, TimeUnit.SECONDS);
        exec().scheduleWithFixedDelay(OclCloud::scheduledRemoteRefresh, 10, 10, TimeUnit.SECONDS);
    }

    private static void scheduledMeRefresh() {
        if (loggedIn()) refreshMeAsync(false);
    }

    private static void scheduledCatalogRefresh() {
        refreshCatalogAsync();
    }

    private static void maybeHeartbeat(MinecraftClient mc) {
        long now = System.currentTimeMillis();
        if (now < nextHeartbeatAt) return;
        nextHeartbeatAt = now + 45_000L;
        final String uuid = mc.player.getUuid().toString();
        final String name = mc.player.getName().getString();
        final String installId = st().installId == null ? "" : st().installId;
        final String bearer = loggedIn() ? token() : null;
        exec().execute(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("uuid", uuid);
                body.addProperty("username", name);
                body.addProperty("installId", installId);
                send("POST", "/api/client/heartbeat", GSON.toJson(body), bearer);
            } catch (Throwable ignored) {
                // Присутствие в сети не должно мешать игре; следующая попытка через 45 секунд.
            }
        });
    }

    /** Вызывается каждый тик клиента (главный поток). */
    public static void tick(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null) return;

        maybeHeartbeat(mc);

        List<String> ids = new ArrayList<>();
        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player) continue;
            ids.add(p.getUuid().toString());
            if (ids.size() >= 80) break;
        }
        if (!ids.equals(trackedUuids)) trackedUuids = List.copyOf(ids);
        if (!ids.isEmpty()) hadTrackedPlayers = true;
        else if (hadTrackedPlayers) {
            hadTrackedPlayers = false;
            Cosmetics.clearRemotePlayers();
        }

        // Повтор отправки косметики после сетевой ошибки
        String rp = retryPayload;
        if (rp != null && System.currentTimeMillis() >= retryAfter && loggedIn()) {
            retryPayload = null;
            exec().execute(() -> pushEquippedPayload(rp, true));
        }

        if (!loggedIn()) return;

        String uuid = mc.player.getUuid().toString();
        String name = mc.player.getName().getString();
        State s = st();
        boolean linkedNow = uuid.equalsIgnoreCase(s.mcUuid);
        if (!linkedNow) {
            String key = uuid + "|" + name;
            long now = System.currentTimeMillis();
            if (!key.equals(lastLinkRequestKey) && !key.equals(rejectedLinkKey) && now >= nextLinkAttemptAt) {
                lastLinkRequestKey = key;
                nextLinkAttemptAt = now + 12000;
                exec().execute(() -> linkMinecraftAsync(uuid, name));
            }
        } else {
            String key = token() + "|" + uuid;
            if (!key.equals(linkedPushKey)) {
                linkedPushKey = key;
                pushCurrentEquippedAsync(true);
            }
        }
    }

    /** Вызывается при выходе с сервера. */
    public static void onDisconnect() {
        trackedUuids = List.of();
        hadTrackedPlayers = false;
        lastLinkRequestKey = "";
        linkedPushKey = "";
        Cosmetics.clearRemotePlayers();
    }

    public static void shutdown() {
        ScheduledExecutorService e = exec;
        if (e != null) e.shutdownNow();
    }

    // ------------------------------------------------------------------ вход через сайт OCL (connect.html, device flow)

    /** Запускает вход через сайт: получает код подключения и открывает connect.html в браузере. */
    public static void startSiteAuth() {
        if (busy) return;
        AuthFlow cur = authFlow;
        if (cur != null && cur.site) {
            openUrl(cur.verificationUrl);
            return;
        }
        busy = true;
        setStatus("Создаём код для входа через сайт…");
        exec().execute(() -> {
            try {
                JsonObject req = new JsonObject();
                req.addProperty("hwid", st().installId == null ? "" : st().installId);
                req.addProperty("client_name", "OCL-Client");
                Resp r = api("POST", "/api/client/device/start", GSON.toJson(req), false);
                if (r.status != 200) {
                    setStatus(errorText(r));
                    busy = false;
                    return;
                }
                JsonObject o = parseObj(r.body);
                if (o == null) {
                    setStatus("Некорректный ответ сервера");
                    busy = false;
                    return;
                }
                String deviceCode = getString(o, "device_code");
                String userCode = getString(o, "user_code");
                String verificationUrl = getString(o, "verification_uri_complete");
                if (verificationUrl.isEmpty()) verificationUrl = getString(o, "verification_uri");
                if (deviceCode.isEmpty() || userCode.isEmpty() || verificationUrl.isEmpty()) {
                    setStatus("Сервер не вернул код подключения");
                    busy = false;
                    return;
                }
                long expiresAt = System.currentTimeMillis() + 10 * 60 * 1000L;
                if (o.has("expires_in")) {
                    try { expiresAt = System.currentTimeMillis() + Math.max(60, o.get("expires_in").getAsInt()) * 1000L; } catch (Throwable ignored) {}
                }
                AuthFlow flow = new AuthFlow(deviceCode, userCode, verificationUrl, expiresAt);
                authFlow = flow;
                busy = false;
                setStatus("Подтвердите вход на сайте connect.html");
                openUrl(verificationUrl);
                Thread poller = new Thread(() -> pollSiteAuth(flow), "OCL-Site-Auth");
                poller.setDaemon(true);
                poller.start();
            } catch (Throwable t) {
                setStatus("Нет связи с сервером входа");
                busy = false;
            }
        });
    }

    public static void cancelSiteAuth() {
        AuthFlow f = authFlow;
        if (f != null && f.site) {
            authFlow = null;
            setStatus("Вход отменён");
        }
    }

    private static void pollSiteAuth(AuthFlow flow) {
        while (true) {
            if (authFlow != flow) return;
            if (System.currentTimeMillis() > flow.expiresAt + 4000L) {
                if (authFlow == flow) authFlow = null;
                setStatus("Код истёк — получите новый");
                return;
            }
            try {
                JsonObject body = new JsonObject();
                body.addProperty("device_code", flow.deviceCode);
                Resp r = api("POST", "/api/client/device/poll", GSON.toJson(body), false);
                if (r.status == 200) {
                    JsonObject o = parseObj(r.body);
                    String stt = o == null ? "" : getString(o, "status");
                    if ("ok".equals(stt)) {
                        String newToken = getString(o, "token");
                        String expires = getString(o, "tokenExpiresAt");
                        if (newToken.isEmpty()) {
                            setStatus("Сервер не выдал токен");
                            if (authFlow == flow) authFlow = null;
                            return;
                        }
                        synchronized (LOCK) {
                            State s = st();
                            s.token = newToken;
                            s.tokenExpiresAt = expires;
                        }
                        MeResponse me = GSON.fromJson(o, MeResponse.class);
                        if (me != null) applyMePayload(me, true, true);
                        saveState();
                        if (authFlow == flow) authFlow = null;
                        setStatus("Вход выполнен");
                        toast("Вход выполнен: " + username());
                        refreshCatalogAsync();
                        return;
                    }
                    if ("expired".equals(stt)) {
                        if (authFlow == flow) authFlow = null;
                        setStatus("Код истёк — получите новый");
                        return;
                    }
                } else if (r.status == 401 || r.status == 403 || r.status == 404 || r.status == 409 || r.status == 410) {
                    String msg = errorText(r);
                    if (authFlow == flow) authFlow = null;
                    setStatus(msg);
                    return;
                }
            } catch (InterruptedException e) {
                return;
            } catch (Throwable ignored) {
                // временная сетевая ошибка — пробуем ещё раз
            }
            try {
                Thread.sleep(2000L);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    // ------------------------------------------------------------------ Telegram-вход

    public static void startTelegramAuth() {
        if (busy || authFlow != null) return;
        busy = true;
        setStatus("Создаём ссылку для входа...");
        exec().execute(() -> {
            try {
                Resp r = api("POST", "/api/auth/telegram/start", "{}", false);
                if (r.status != 200) {
                    setStatus(errorText(r));
                    busy = false;
                    return;
                }
                JsonObject o = parseObj(r.body);
                if (o == null) {
                    setStatus("Некорректный ответ сервера");
                    busy = false;
                    return;
                }
                String requestId = getString(o, "requestId");
                String pollToken = getString(o, "pollToken");
                String botUrl = getString(o, "botUrl");
                if (requestId.isEmpty() || pollToken.isEmpty() || botUrl.isEmpty()) {
                    setStatus("Сервер не вернул ссылку для входа");
                    busy = false;
                    return;
                }
                String tgUrl = getString(o, "tgUrl");
                if (tgUrl.isEmpty()) {
                    String bot = getString(o, "botUsername");
                    if (bot.isEmpty()) {
                        int a = botUrl.indexOf("t.me/");
                        if (a >= 0) {
                            bot = botUrl.substring(a + 5);
                            int q = bot.indexOf('?');
                            if (q >= 0) bot = bot.substring(0, q);
                        }
                    }
                    if (!bot.isEmpty()) tgUrl = "tg://resolve?domain=" + bot + "&start=login_" + requestId;
                }
                String loginCommand = getString(o, "loginCommand");
                if (loginCommand.isEmpty()) loginCommand = "/start login_" + requestId;
                long expiresAt = System.currentTimeMillis() + 10 * 60 * 1000L;
                if (o.has("expiresAt")) {
                    try { expiresAt = java.time.Instant.parse(o.get("expiresAt").getAsString()).toEpochMilli(); } catch (Throwable ignored) {}
                }
                AuthFlow flow = new AuthFlow(requestId, pollToken, botUrl, tgUrl, loginCommand, expiresAt);
                authFlow = flow;
                busy = false;
                setStatus("Откройте Telegram и нажмите Start в боте");
                openTelegram(tgUrl.isEmpty() ? botUrl : tgUrl);
                Thread poller = new Thread(() -> pollTelegramAuth(flow), "OCL-Telegram-Auth");
                poller.setDaemon(true);
                poller.start();
            } catch (Throwable t) {
                setStatus("Нет связи с сервером входа");
                busy = false;
            }
        });
    }

    public static void openAuthUrl() {
        AuthFlow f = authFlow;
        if (f == null) return;
        if (f.site) openUrl(f.verificationUrl);
        else openTelegram(f.tgUrl.isEmpty() ? f.botUrl : f.tgUrl);
    }

    /** Открывает Telegram-приложение по tg:// (работает без VPN и браузера), с запасным вариантом через ОС. */
    private static void openTelegram(String url) {
        if (url == null || url.isEmpty()) return;
        runMain(() -> {
            try {
                if (url.startsWith("tg://") && openCustomUri(url)) return;
                net.minecraft.util.Util.getOperatingSystem().open(URI.create(url));
            } catch (Throwable t) {
                setStatus("Не удалось открыть Telegram — скопируйте команду и отправьте боту вручную");
            }
        });
    }

    private static boolean openCustomUri(String url) {
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            ProcessBuilder pb;
            if (os.contains("win")) pb = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url);
            else if (os.contains("mac")) pb = new ProcessBuilder("open", url);
            else pb = new ProcessBuilder("xdg-open", url);
            pb.start();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void cancelTelegramAuth() {
        if (authFlow != null && !authFlow.site) {
            authFlow = null;
            setStatus("Вход отменён");
        }
    }

    public static void openUrl(String url) {
        if (url == null || url.isEmpty()) return;
        runMain(() -> {
            try {
                net.minecraft.util.Util.getOperatingSystem().open(URI.create(url));
            } catch (Throwable t) {
                setStatus("Не удалось открыть браузер");
            }
        });
    }

    private static void pollTelegramAuth(AuthFlow flow) {
        while (true) {
            if (authFlow != flow) return;
            if (System.currentTimeMillis() > flow.expiresAt + 4000L) {
                if (authFlow == flow) authFlow = null;
                setStatus("Ссылка истекла — попробуйте снова");
                return;
            }
            try {
                Resp r = api("GET", "/api/auth/telegram/poll?requestId=" + enc(flow.requestId) + "&token=" + enc(flow.pollToken), null, false);
                if (r.status == 200) {
                    JsonObject o = parseObj(r.body);
                    String stt = o == null ? "" : getString(o, "status");
                    if ("ok".equals(stt)) {
                        String newToken = getString(o, "token");
                        String expires = getString(o, "tokenExpiresAt");
                        if (newToken.isEmpty()) {
                            setStatus("Сервер не выдал токен");
                            if (authFlow == flow) authFlow = null;
                            return;
                        }
                        synchronized (LOCK) {
                            State s = st();
                            s.token = newToken;
                            s.tokenExpiresAt = expires;
                        }
                        MeResponse me = GSON.fromJson(o, MeResponse.class);
                        if (me != null) applyMePayload(me, true, true);
                        saveState();
                        if (authFlow == flow) authFlow = null;
                        setStatus("Вход выполнен");
                        toast("Вход выполнен: " + username());
                        refreshCatalogAsync();
                        return;
                    }
                    if ("expired".equals(stt)) {
                        if (authFlow == flow) authFlow = null;
                        setStatus("Ссылка истекла — попробуйте снова");
                        return;
                    }
                } else if (r.status == 403 || r.status == 404) {
                    if (authFlow == flow) authFlow = null;
                    setStatus(errorText(r));
                    return;
                }
            } catch (InterruptedException e) {
                return;
            } catch (Throwable ignored) {
                // временная сетевая ошибка — пробуем ещё раз
            }
            try {
                Thread.sleep(1300L);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    public static void logout() {
        String old = token();
        synchronized (LOCK) {
            State s = st();
            s.token = "";
            s.tokenExpiresAt = "";
            s.userId = "";
            s.username = "";
            s.telegramUsername = "";
            s.role = "user";
            s.tier = "free";
            s.premiumUntil = "";
            s.premiumActive = false;
            s.premiumTier = 0;
            s.owned = new ArrayList<>();
            s.mcUuid = "";
            s.mcUsername = "";
            s.equippedCape = "";
            s.equippedBandana = "";
            s.equippedShield = "";
        }
        lastEquippedPayload = null;
        retryPayload = null;
        authFlow = null;
        lastLinkRequestKey = "";
        rejectedLinkKey = "";
        linkedPushKey = "";
        runMain(() -> Cosmetics.applyCloudEquipped("", "", ""));
        saveState();
        setStatus("Вы вышли из аккаунта");
        if (!old.isEmpty()) {
            exec().execute(() -> {
                try { send("POST", "/api/auth/logout", "{}", old); } catch (Throwable ignored) {}
            });
        }
    }

    private static void handleUnauthorized() {
        synchronized (LOCK) {
            State s = st();
            s.token = "";
            s.tokenExpiresAt = "";
            s.userId = "";
            s.username = "";
            s.telegramUsername = "";
            s.role = "user";
            s.tier = "free";
            s.premiumUntil = "";
            s.premiumActive = false;
            s.premiumTier = 0;
            s.owned = new ArrayList<>();
            s.equippedCape = "";
            s.equippedBandana = "";
            s.equippedShield = "";
        }
        lastEquippedPayload = null;
        retryPayload = null;
        linkedPushKey = "";
        runMain(() -> Cosmetics.applyCloudEquipped("", "", ""));
        saveState();
        setStatus("Сессия истекла — войдите снова через сайт OCL");
        toast("Сессия OCL истекла — войдите заново");
    }

    // ------------------------------------------------------------------ профиль

    private static void applyMePayload(MeResponse me, boolean applyEquipped, boolean showToast) {
        if (me == null) return;
        Cosmetics.Equipped eq = null;
        boolean eqAllEmpty = true;
        String jsonEqPayload = "";
        synchronized (LOCK) {
            State s = st();
            if (me.user != null) {
                User u = me.user;
                if (u.id != null) s.userId = u.id;
                if (u.username != null) s.username = u.username;
                if (u.telegram_username != null) s.telegramUsername = u.telegram_username;
                if (u.role != null) s.role = u.role;
                s.tier = u.tier == null ? "free" : u.tier;
                s.premiumUntil = u.premium_until == null ? "" : u.premium_until;
                s.premiumActive = u.premium_active;
                s.premiumTier = u.premium_tier < 0 ? 0 : Math.min(3, u.premium_tier);
            }
            // Сервер — источник истины по купленным предметам (удалённые админом не должны оставаться доступными).
            boolean hasOwned = (me.user != null && me.user.owned != null) || me.owned != null;
            if (hasOwned) {
                Set<String> fresh = new HashSet<>();
                if (me.user != null && me.user.owned != null) {
                    for (String id : me.user.owned) if (id != null && !id.isEmpty()) fresh.add(id);
                }
                if (me.owned != null) {
                    for (OwnedEntry e : me.owned) if (e != null && e.item_id != null && !e.item_id.isEmpty()) fresh.add(e.item_id);
                }
                s.owned = new ArrayList<>(fresh);
            }
            if (me.minecraft != null && me.minecraft.uuid != null && !me.minecraft.uuid.isEmpty()) {
                s.mcUuid = me.minecraft.uuid.toLowerCase(Locale.ROOT);
                s.mcUsername = me.minecraft.username == null ? "" : me.minecraft.username;
            } else if (me.minecraft == null) {
                s.mcUuid = "";
                s.mcUsername = "";
            }
            if (me.equipped != null) {
                String c = Cosmetics.normalizeId("cape", me.equipped.cape);
                String b = Cosmetics.normalizeId("bandana", me.equipped.bandana);
                String sh = Cosmetics.normalizeId("shield", me.equipped.shield);
                s.equippedCape = c;
                s.equippedBandana = b;
                s.equippedShield = sh;
                eqAllEmpty = c.isEmpty() && b.isEmpty() && sh.isEmpty();
                jsonEqPayload = c + "|" + b + "|" + sh;
                eq = new Cosmetics.Equipped(c, b, sh);
            }
        }
        saveState();
        final Cosmetics.Equipped feq = eq;
        final boolean fEmpty = eqAllEmpty;
        final String fPayload = jsonEqPayload;
        if (applyEquipped) {
            runMain(() -> applyServerEquipped(feq, fEmpty, fPayload));
        } else if (me.user != null && showToast) {
            toast("Профиль обновлён: " + username());
        }
    }

    private static void applyServerEquipped(Cosmetics.Equipped eq, boolean allEmpty, String payload) {
        if (eq == null) return;
        String local = localPayload();
        if (allEmpty && !"||".equals(local)) {
            // На сервере пусто, а локально что-то надето — отправляем локальный выбор в облако.
            lastEquippedPayload = "||";
            pushCurrentEquippedAsync(true);
            return;
        }
        Cosmetics.applyCloudEquipped(eq.cape, eq.bandana, eq.shield);
        lastEquippedPayload = payload;
    }

    private static String localPayload() {
        return Cosmetics.equippedCapeId() + "|" + Cosmetics.equippedBandanaId() + "|" + Cosmetics.equippedShieldId();
    }

    public static void refreshMeAsync(boolean applyEquipped) {
        refreshMeAsync(applyEquipped, null);
    }

    /** Запрашивает /api/me; onDone получает true при успехе и вызывается в главном потоке. */
    public static void refreshMeAsync(boolean applyEquipped, java.util.function.Consumer<Boolean> onDone) {
        if (!loggedIn()) {
            if (onDone != null) runMain(() -> onDone.accept(false));
            return;
        }
        if (onDone != null) {
            synchronized (REFRESH_WAITERS_LOCK) { refreshWaiters.add(onDone); }
        }
        if (!meBusy.compareAndSet(false, true)) return;
        exec().execute(() -> {
            boolean ok = false;
            try {
                Resp r = api("GET", "/api/me", null, true);
                if (r.status == 401) {
                    handleUnauthorized();
                } else if (r.status != 200) {
                    setStatus(errorText(r));
                } else {
                    MeResponse me = GSON.fromJson(r.body, MeResponse.class);
                    if (me == null) {
                        setStatus("Некорректный ответ сервера");
                    } else {
                        applyMePayload(me, applyEquipped, true);
                        ok = true;
                    }
                }
            } catch (Throwable t) {
                setStatus("Нет связи с облаком OCL");
            } finally {
                List<java.util.function.Consumer<Boolean>> waiters;
                synchronized (REFRESH_WAITERS_LOCK) {
                    waiters = new ArrayList<>(refreshWaiters);
                    refreshWaiters.clear();
                    meBusy.set(false);
                }
                if (!waiters.isEmpty()) {
                    final boolean success = ok;
                    runMain(() -> {
                        for (java.util.function.Consumer<Boolean> w : waiters) {
                            try { w.accept(success); } catch (Throwable ignored) {}
                        }
                    });
                }
            }
        });
    }

    // ------------------------------------------------------------------ привязка Minecraft и косметика

    private static void linkMinecraftAsync(String uuid, String name) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("uuid", uuid);
            body.addProperty("username", name);
            Resp r = api("POST", "/api/minecraft/link", body.toString(), true);
            if (r.status == 401) {
                handleUnauthorized();
                return;
            }
            JsonObject o = parseObj(r.body);
            if (r.status == 200 && o != null && o.has("minecraft")) {
                JsonObject mc = o.getAsJsonObject("minecraft");
                String linkedUuid = getString(mc, "uuid").toLowerCase(Locale.ROOT);
                String linkedName = getString(mc, "username");
                synchronized (LOCK) {
                    State s = st();
                    s.mcUuid = linkedUuid;
                    s.mcUsername = linkedName;
                }
                saveState();
                setStatus("Minecraft привязан: " + linkedName);
                runMain(() -> {
                    if (!loggedIn()) return;
                    String key = token() + "|" + linkedUuid;
                    if (!key.equals(linkedPushKey)) {
                        linkedPushKey = key;
                        pushCurrentEquippedAsync(true);
                    }
                });
            } else if (r.status == 409) {
                rejectedLinkKey = uuid + "|" + name;
                setStatus(errorText(r));
                toast("Этот Minecraft-профиль привязан к другому OCL-аккаунту");
            } else {
                setStatus(errorText(r));
                nextLinkAttemptAt = System.currentTimeMillis() + 10000L;
            }
        } catch (Throwable t) {
            nextLinkAttemptAt = System.currentTimeMillis() + 8000L;
        }
    }

    private static void onLocalEquippedChanged() {
        if (!loggedIn()) return;
        String payload = localPayload();
        if (payload.equals(lastEquippedPayload)) return;
        final ScheduledExecutorService e = exec();
        synchronized (LOCK) {
            try {
                e.schedule(() -> pushEquippedPayload(payload, false), 350, TimeUnit.MILLISECONDS);
            } catch (Throwable ignored) {}
        }
    }

    private static void pushCurrentEquippedAsync(boolean force) {
        if (!loggedIn()) return;
        String payload = localPayload();
        try {
            exec().execute(() -> pushEquippedPayload(payload, force));
        } catch (Throwable ignored) {}
    }

    private static void pushEquippedPayload(String payload, boolean force) {
        if (!loggedIn()) return;
        if (!force && payload.equals(lastEquippedPayload)) return;
        String[] parts = payload.split("\\|", -1);
        String cape = parts.length > 0 ? parts[0] : "";
        String bandana = parts.length > 1 ? parts[1] : "";
        String shield = parts.length > 2 ? parts[2] : "";
        try {
            JsonObject body = new JsonObject();
            body.addProperty("cape", cape);
            body.addProperty("bandana", bandana);
            body.addProperty("shield", shield);
            Resp r = api("PUT", "/api/cosmetics/equipped", body.toString(), true);
            if (r.status == 401) {
                handleUnauthorized();
                return;
            }
            if (r.status == 200) {
                synchronized (LOCK) {
                    State s = st();
                    s.equippedCape = cape;
                    s.equippedBandana = bandana;
                    s.equippedShield = shield;
                }
                saveState();
                lastEquippedPayload = payload;
                retryPayload = null;
                setStatus("Косметика синхронизирована");
                return;
            }
            if (r.status == 403 || r.status == 400 || r.status == 404) {
                String msg = errorText(r);
                lastEquippedPayload = payload;
                retryPayload = null;
                setStatus(msg);
                toast(msg);
                return;
            }
            retryPayload = payload;
            retryAfter = System.currentTimeMillis() + 8000L;
            setStatus("Не удалось синхронизировать косметику (" + r.status + ")");
        } catch (Throwable t) {
            retryPayload = payload;
            retryAfter = System.currentTimeMillis() + 8000L;
            setStatus("Нет связи с облаком косметики");
        }
    }

    /** Уровень Tier предмета (1..3): из облачного каталога или из локального каталога мода. */
    public static int itemTierLevel(String id) {
        if (id == null || id.isEmpty()) return 1;
        RemoteItem it = catalogById.get(id);
        if (it != null) return tierLevelOf(it);
        Cosmetics.Item local = Cosmetics.byId(id);
        if (local != null && local.tier() >= 1 && local.tier() <= 3) return local.tier();
        return 1;
    }

    private static int tierLevelOf(RemoteItem it) {
        if (it == null) return 1;
        int t = it.tier_level;
        if (t >= 1 && t <= 3) return t;
        String raw = it.tier_label == null ? "" : it.tier_label.trim();
        if (raw.contains("Ⅲ") || raw.contains("III") || raw.contains("3")) return 3;
        if (raw.contains("Ⅱ") || raw.contains("II") || raw.contains("2")) return 2;
        return 1;
    }

    /** Подпись Tier предмета: как в API (tier_label) или вычисленная по уровню. */
    public static String itemTierLabel(String id) {
        if (id == null || id.isEmpty()) return "";
        RemoteItem it = catalogById.get(id);
        if (it != null && it.tier_label != null && !it.tier_label.trim().isEmpty()) {
            return it.tier_label.trim();
        }
        return tierLabel(itemTierLevel(id));
    }

    /** Доступен ли предмет только по подписке (или требует покупки при её отсутствии). */
    public static boolean itemPremiumOnly(String id) {
        if (id == null || id.isEmpty()) return false;
        RemoteItem it = catalogById.get(id);
        if (it != null) return it.premium_only;
        Cosmetics.Item local = Cosmetics.byId(id);
        return local != null && local.premiumOnly();
    }

    /** Можно ли надеть предмет: куплено → да; иначе по подписке нужен активный Tier не ниже Tier предмета. */
    public static boolean isUsable(String id) {
        if (id == null || id.isEmpty()) return true;
        RemoteItem it = catalogById.get(id);
        boolean premiumOnly;
        int needTier;
        boolean bundled;
        int priceCents;
        if (it != null) {
            if (!it.active) return false;
            premiumOnly = it.premium_only;
            needTier = tierLevelOf(it);
            bundled = it.bundled;
            priceCents = it.price_cents;
        } else {
            Cosmetics.Item local = Cosmetics.byId(id);
            if (local == null) return true;
            premiumOnly = local.premiumOnly();
            needTier = local.tier() >= 1 && local.tier() <= 3 ? local.tier() : 1;
            bundled = false;
            priceCents = 0;
        }
        if (owns(id) || bundled) return true;
        if (!premiumOnly) return priceCents <= 0;
        return premiumActive() && premiumTier() >= needTier;
    }

    /** Короткая подпись для заблокированного предмета ("" — доступен). */
    public static String lockLabel(String id) {
        if (isUsable(id)) return "";
        if (itemPremiumOnly(id)) return itemTierLabel(id);
        RemoteItem it = catalogById.get(id);
        if (it != null && it.price_cents > 0) return rub(it.price_cents);
        return "Недоступно";
    }

    /** Подсказка при наведении на заблокированную карточку (как на сайте). */
    public static String lockHint(String id) {
        if (isUsable(id)) return "";
        if (itemPremiumOnly(id)) return "Эта косметика доступна с " + itemTierLabel(id);
        RemoteItem it = catalogById.get(id);
        if (it != null && it.price_cents > 0) return "Цена: " + rub(it.price_cents) + " — купить на сайте";
        return "Недоступно";
    }

    /** Ценник в рублях с пробелами между разрядами: 29900 → «299 ₽», 129900 → «1 299 ₽». */
    public static String rub(int cents) {
        long amount = Math.max(0, cents + 50) / 100;
        String digits = Long.toString(amount);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) sb.append(' ');
            sb.append(digits.charAt(i));
        }
        return sb + " ₽";
    }

    public static int catalogSize() {
        return catalogById.size();
    }

    // ------------------------------------------------------------------ каталог и текстуры

    private static Path cacheDir() throws IOException {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("cosmetics").resolve("cache");
        Files.createDirectories(dir);
        return dir;
    }

    private static String assetBase(String id, String url) {
        int h = url == null ? 0 : url.hashCode();
        return id + "_" + String.format(Locale.ROOT, "%08x", h);
    }

    private static Path assetFile(RemoteItem it, boolean icon) throws IOException {
        String url = icon ? it.icon_url : it.texture_url;
        return cacheDir().resolve(assetBase(it.id, url) + (icon ? "_icon.png" : ".png"));
    }

    private static Identifier assetId(RemoteItem it, boolean icon) {
        String url = icon ? it.icon_url : it.texture_url;
        return Identifier.of("oclclient", "cosmetics/cloud/" + assetBase(it.id, url) + (icon ? "_icon.png" : ".png"));
    }

    private static boolean isPng(byte[] b) {
        if (b == null || b.length < 24) return false;
        int[] sig = {137, 80, 78, 71, 13, 10, 26, 10};
        for (int i = 0; i < sig.length; i++) if ((b[i] & 0xFF) != sig[i]) return false;
        return true;
    }

    private static void downloadAsset(String url, Path target) throws Exception {
        String full = url.startsWith("http://") || url.startsWith("https://") ? url : apiBase() + url;
        HttpRequest req = HttpRequest.newBuilder(URI.create(full)).timeout(Duration.ofSeconds(20)).GET().build();
        HttpResponse<byte[]> r = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode());
        byte[] bytes = r.body();
        if (!isPng(bytes) || bytes.length > 4 * 1024 * 1024) throw new IOException("not png");
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        Files.write(tmp, bytes);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Throwable t) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static synchronized void ensureAssets(List<RemoteItem> items) {
        if (items == null) return;
        for (RemoteItem it : items) {
            if (it == null || it.bundled || !it.active) continue;
            if (it.id == null || it.id.isEmpty() || it.slot == null) continue;
            // Банданы вырезаны из каталога — их ресурсы не скачиваем.
            if (!"cape".equals(it.slot) && !"shield".equals(it.slot)) continue;
            if (Cosmetics.isBundled(it.id)) continue; // локальные ресурсы уже в jar
            try {
                if (it.texture_url != null && !it.texture_url.isEmpty()) {
                    Path p = assetFile(it, false);
                    if (!Files.exists(p)) downloadAsset(it.texture_url, p);
                }
                if (it.icon_url != null && !it.icon_url.isEmpty()) {
                    Path p = assetFile(it, true);
                    if (!Files.exists(p)) downloadAsset(it.icon_url, p);
                }
            } catch (Throwable ignored) {
                // не скачалось — попробуем при следующем обновлении каталога
            }
        }
    }

    private static void refreshCatalogFromCacheOrNetwork() {
        CatalogCache cache = DataStore.load(CATALOG_FILE, CatalogCache.class, new CatalogCache());
        if (cache == null || cache.items == null) cache = new CatalogCache();
        catalogCache = cache;
        ensureAssets(cache.items);
        List<RemoteItem> snapshot = new ArrayList<>(cache.items);
        runMain(() -> applyCatalogOnMain(snapshot));
        if (loggedIn()) refreshCatalogAsync();
    }

    public static void refreshCatalogAsync() {
        if (!catalogBusy.compareAndSet(false, true)) return;
        exec().execute(() -> {
            try {
                Resp r = api("GET", "/api/cosmetics/catalog", null, false);
                if (r.status != 200) return;
                CatalogResponse cr = GSON.fromJson(r.body, CatalogResponse.class);
                if (cr == null || cr.items == null) return;
                List<RemoteItem> items = new ArrayList<>();
                for (RemoteItem it : cr.items) {
                    if (it == null || it.id == null || it.id.isEmpty()) continue;
                    if ("bandana".equals(it.slot) || Cosmetics.isCutId(it.id)) continue;
                    if (!it.active) continue;
                    items.add(it);
                }
                CatalogCache cache = new CatalogCache();
                cache.items = items;
                synchronized (LOCK) {
                    catalogCache = cache;
                    DataStore.save(CATALOG_FILE, cache);
                }
                // Сначала применяем то, что уже есть в кэше, чтобы новые предметы появились без задержки.
                runMain(() -> applyCatalogOnMain(new ArrayList<>(items)));
                ensureAssets(items);
                runMain(() -> applyCatalogOnMain(new ArrayList<>(items)));
            } catch (Throwable ignored) {
            } finally {
                catalogBusy.set(false);
            }
        });
    }

    private static boolean registerPng(Identifier id, Path file) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null) return false;
            // getTexture() для неизвестного id создаёт ResourceTexture, поэтому ориентируемся на тип:
            // наша динамическая PNG-текстура — это NativeImageBackedTexture.
            if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture) return true;
            if (!Files.exists(file)) return false;
            byte[] bytes = Files.readAllBytes(file);
            if (!isPng(bytes)) return false;
            NativeImage img;
            try (InputStream in = new ByteArrayInputStream(bytes)) {
                img = NativeImage.read(in);
            }
            if (img == null) return false;
            NativeImageBackedTexture tex = Compat.nativeTex(img, false);
            mc.getTextureManager().registerTexture(id, tex);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Применяется в главном потоке: регистрирует PNG-текстуры и обновляет списки косметики. */
    private static void applyCatalogOnMain(List<RemoteItem> items) {
        Map<String, RemoteItem> map = new LinkedHashMap<>();
        List<Cosmetics.Item> capes = new ArrayList<>();
        List<Cosmetics.Item> bandanas = new ArrayList<>();
        List<Cosmetics.Item> shields = new ArrayList<>();
        for (RemoteItem it : items) {
            if (it == null || it.id == null || it.id.isEmpty()) continue;
            // Банданы вырезаны из выдачи (в т.ч. из старого кэша каталога).
            if ("bandana".equals(it.slot) || Cosmetics.isCutId(it.id)) continue;
            map.put(it.id, it);
            if (it.bundled) continue;
            if (Cosmetics.isBundled(it.id)) continue; // встроенный предмет с локальными текстурой и иконкой
            try {
                Path texFile = assetFile(it, false);
                Path iconFile = assetFile(it, true);
                if (!Files.exists(texFile) || !Files.exists(iconFile)) continue;
                Identifier texId = assetId(it, false);
                Identifier iconId = assetId(it, true);
                if (!registerPng(texId, texFile)) continue;
                if (!registerPng(iconId, iconFile)) continue;
                int iw = it.icon_w > 0 ? it.icon_w : 64;
                int ih = it.icon_h > 0 ? it.icon_h : 64;
                int tier = tierLevelOf(it);
                Cosmetics.Item item = new Cosmetics.Item(it.id, it.title == null || it.title.isEmpty() ? it.id : it.title,
                        texId, iconId, iw, ih, tier, it.premium_only);
                if ("cape".equals(it.slot)) capes.add(item);
                else if ("shield".equals(it.slot)) shields.add(item);
            } catch (Throwable ignored) {
            }
        }
        catalogById = Map.copyOf(map);
        Cosmetics.setCloudItems(capes, bandanas, shields);
    }

    // ------------------------------------------------------------------ косметика других игроков

    private static void scheduledRemoteRefresh() {
        List<String> ids = trackedUuids;
        if (ids.isEmpty()) return;
        try {
            Resp r = api("GET", "/api/cosmetics/players?uuids=" + String.join(",", ids), null, false);
            if (r.status != 200) return;
            JsonObject root = parseObj(r.body);
            if (root == null || !root.has("players") || !root.get("players").isJsonObject()) return;
            JsonObject players = root.getAsJsonObject("players");
            Map<String, Cosmetics.Equipped> map = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : players.entrySet()) {
                if (e.getValue() == null || !e.getValue().isJsonObject()) continue;
                JsonObject o = e.getValue().getAsJsonObject();
                map.put(e.getKey().toLowerCase(Locale.ROOT),
                        new Cosmetics.Equipped(getString(o, "cape"), getString(o, "bandana"), getString(o, "shield")));
            }
            runMain(() -> Cosmetics.setRemotePlayers(map));
        } catch (Throwable ignored) {
        }
    }

    private static String getString(JsonObject o, String key) {
        if (o == null || !o.has(key)) return "";
        try {
            JsonElement e = o.get(key);
            return e == null || e.isJsonNull() ? "" : e.getAsString();
        } catch (Throwable t) {
            return "";
        }
    }
}
