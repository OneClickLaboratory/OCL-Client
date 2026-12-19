package dev.ocl.client.multi;

import dev.ocl.client.mixin.extra.MinecraftClientAccessor;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.util.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Центральный менеджер мульти-инстанса: общий реестр запущенных OCL-инстансов,
 * локальный сервер, клиент предпросмотра и выбранный инстанс для действий радиального меню.
 */
public final class MultiInstanceManager {
    private static final Logger LOG = LogManager.getLogger("OCL-Multi");

    private static volatile MultiInstanceManager INSTANCE;
    private static volatile int previewFps = 8;
    private static final long PREVIEW_DEMAND_MS = 1200;
    private static final int THUMB_MAX_W = 480;
    private static final int THUMB_MAX_H = 270;

    private volatile MinecraftClient mc;
    private volatile boolean started;
    private volatile boolean shuttingDown;
    private String selfId = "";
    private String selfAccount = "";
    private String selfInstance = "";
    private volatile MultiServer server;
    private final ExecutorService io = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ocl-multi-io");
        t.setDaemon(true);
        return t;
    });

    private final Map<String, PreviewClient> previewClients = new ConcurrentHashMap<>();
    private final Map<String, Long> previewRetryAt = new ConcurrentHashMap<>();
    private final Set<String> previewConnecting = ConcurrentHashMap.newKeySet();
    private final Map<String, PreviewSlot> textures = new HashMap<>();
    private volatile String previewFocusId;
    private volatile List<InstanceInfo> cachedInstances = new ArrayList<>();
    private final List<PendingLaunch> pendingLaunches = new CopyOnWriteArrayList<>();
    private volatile long previewDemandUntil;
    private long lastRegistryRefresh;
    private long lastHeartbeat;
    private String lastHeartbeatState = "";
    private long startedAt;

    // выбранный инстанс, который выполняет бинды Биндера и клики из радиального меню
    private volatile String actionTargetId;
    private volatile String actionTargetLabel;
    private volatile ActionClient actionConn;
    private volatile int actionConnPort;
    private volatile boolean actionConnecting;
    private int actionConnSeq;
    private long lastActionConnectAt;
    private long actionMissingSince;
    private final Deque<MultiProtocol.BindAction> pendingBinds = new ArrayDeque<>();
    private final Deque<Integer> pendingClicks = new ArrayDeque<>();

    private MultiInstanceManager() {}

    public record PreviewTexture(Identifier id, int width, int height) {}

    /** Переиспользуемая текстурa предпросмотра: NativeImage обновляется на месте и загружается в тот же GL-идентификатор. */
    private static final class PreviewSlot {
        final PreviewTexture view;
        final NativeImageBackedTexture tex;
        final int width;
        final int height;

        PreviewSlot(Identifier id, NativeImageBackedTexture tex, int width, int height) {
            this.view = new PreviewTexture(id, width, height);
            this.tex = tex;
            this.width = width;
            this.height = height;
        }
    }

    /** Запущенный через PrismLauncher инстанс, который ещё не появился в реестре (Minecraft загружается). */
    public static final class PendingLaunch {
        public final String id = UUID.randomUUID().toString();
        public final String prismInstanceId;
        public final String label;
        public final String account;
        public final String instanceDir;
        public final String gameDir;
        public final long startedAt;
        public final long logMtimeAtLaunch;
        public final boolean hasOcl;
        public volatile boolean processSeen;
        public volatile long processSeenAt;
        public volatile long gameLoadedAt;
        public volatile boolean connectionFailed;
        public volatile long lastLogMtime;
        public volatile long lastProcessCheck;

        PendingLaunch(String prismInstanceId, String label, String account, String instanceDir, String gameDir,
                      long startedAt, long logMtimeAtLaunch, boolean hasOcl) {
            this.prismInstanceId = prismInstanceId;
            this.label = label;
            this.account = account;
            this.instanceDir = instanceDir;
            this.gameDir = gameDir;
            this.startedAt = startedAt;
            this.logMtimeAtLaunch = logMtimeAtLaunch;
            this.lastLogMtime = logMtimeAtLaunch;
            this.hasOcl = hasOcl;
        }

        public String stageText() {
            if (!hasOcl) {
                if (connectionFailed) return "Minecraft запущен · без OCL Client";
                if (processSeen) return "Minecraft загружается";
                return "PrismLauncher запускает";
            }
            if (connectionFailed) return "Minecraft запущен, но OCL Client не подключился";
            if (processSeen) return "Minecraft загружается";
            return "PrismLauncher запускает";
        }

        public int elapsedSec(long now) {
            return (int) Math.max(0L, (now - startedAt) / 1000L);
        }
    }

    public List<PendingLaunch> pendingLaunches() {
        return new ArrayList<>(pendingLaunches);
    }

    private static String normDir(String dir) {
        if (dir == null) return "";
        String s = dir.trim().replace('\\', '/');
        while (s.length() > 1 && s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.toLowerCase(Locale.ROOT);
    }

    private static boolean sameDir(String a, String b) {
        String na = normDir(a), nb = normDir(b);
        return !na.isEmpty() && na.equals(nb);
    }

    public PendingLaunch findPendingByDir(File instanceDir) {
        if (instanceDir == null) return null;
        String dir = instanceDir.getAbsolutePath();
        for (PendingLaunch p : pendingLaunches) if (sameDir(p.instanceDir, dir)) return p;
        return null;
    }

    public PendingLaunch findPending(String pendingId) {
        if (pendingId == null) return null;
        for (PendingLaunch p : pendingLaunches) if (pendingId.equals(p.id)) return p;
        return null;
    }

    public void dismissPending(String pendingId) {
        PendingLaunch p = findPending(pendingId);
        if (p != null) pendingLaunches.remove(p);
    }

    /** Запуск инстанса через PrismLauncher с немедленной записью в список «запускается». */
    public PrismLauncher.LaunchResult launchInstance(PrismLauncher.PrismInstance inst, String msaAccount, String offlineNick) {
        if (inst == null) return new PrismLauncher.LaunchResult(false, "Выбери инстанс");
        String dir = inst.dir() == null ? "" : inst.dir().getAbsolutePath();
        if (findPendingByDir(inst.dir()) != null) {
            return new PrismLauncher.LaunchResult(false, "Этот инстанс уже запускается");
        }
        refreshNow();
        for (InstanceInfo info : cachedInstances) {
            if (info != null && sameDir(info.gameDir, inst.gameDir().getAbsolutePath())) {
                return new PrismLauncher.LaunchResult(false, "Инстанс уже запущен: " + info.label());
            }
        }
        long launchRequestedAt = System.currentTimeMillis();
        File logFile = PrismLauncher.latestLog(inst.gameDir());
        long logMtime = logFile != null && logFile.isFile() ? logFile.lastModified() : 0L;
        PrismLauncher.LaunchResult res = PrismLauncher.launch(inst, msaAccount, offlineNick);
        if (res.ok()) {
            boolean offline = offlineNick != null && !offlineNick.isBlank();
            String acc = offline ? offlineNick.trim() : (msaAccount == null ? "" : msaAccount);
            pendingLaunches.add(new PendingLaunch(inst.id(), inst.label(), acc, dir,
                    inst.gameDir().getAbsolutePath(), launchRequestedAt, logMtime, inst.hasOcl()));
        }
        return res;
    }

    private void tickPending(long now) {
        if (pendingLaunches.isEmpty()) return;
        for (PendingLaunch p : new ArrayList<>(pendingLaunches)) {
            boolean matched = false;
            for (InstanceInfo info : cachedInstances) {
                if (info == null) continue;
                if (info.started < p.startedAt - 4000) continue;
                if (sameDir(info.gameDir, p.gameDir)) {
                    matched = true;
                    break;
                }
            }
            if (matched) {
                pendingLaunches.remove(p);
                Toasts.push("Инстанс подключился: " + p.label);
                continue;
            }
            if (now - p.lastProcessCheck >= 300) {
                p.lastProcessCheck = now;
                File log = PrismLauncher.latestLog(new File(p.gameDir));
                if (log != null && log.isFile()) {
                    long mtime = log.lastModified();
                    if (!p.processSeen && mtime > p.logMtimeAtLaunch && mtime >= p.startedAt - 2500) {
                        p.processSeen = true;
                        p.processSeenAt = now;
                    }
                    if (p.processSeen) {
                        if (p.gameLoadedAt == 0) {
                            String head = PrismLauncher.readLogHead(log, 32768);
                            if (head.contains("Setting user") || head.contains("Sound engine started")
                                    || head.contains("Reloading ResourceManager")) {
                                p.gameLoadedAt = now;
                            }
                        }
                        if (mtime != p.lastLogMtime) {
                            p.lastLogMtime = mtime;
                            String tail = PrismLauncher.readLogTail(log, 8192);
                            if (tail.contains("Stopping!")) {
                                pendingLaunches.remove(p);
                                Toasts.push("Инстанс закрылся до подключения: " + p.label);
                                continue;
                            }
                        }
                    }
                }
                if (p.processSeen && p.gameLoadedAt > 0 && !p.connectionFailed && now - p.gameLoadedAt >= 5000) {
                    p.connectionFailed = true;
                    if (p.hasOcl) {
                        Toasts.push("Minecraft запущен, но OCL Client не подключился: " + p.label
                                + " · обнови OCL Client в этом инстансе");
                    } else {
                        Toasts.push("Инстанс запущен без OCL Client: " + p.label
                                + " · предпросмотр и действия недоступны");
                    }
                }
            }
            if (!p.hasOcl && p.connectionFailed && p.gameLoadedAt > 0 && now - p.gameLoadedAt >= 14000) {
                pendingLaunches.remove(p);
                continue;
            }
            long limit;
            if (!p.hasOcl) limit = p.processSeen ? 120000L : 60000L;
            else limit = p.connectionFailed ? 180000L : (p.processSeen ? 600000L : 300000L);
            if (now - p.startedAt > limit) {
                pendingLaunches.remove(p);
                Toasts.push(!p.hasOcl
                        ? "Инстанс запущен без OCL Client: " + p.label
                        : "Инстанс не появился в сети: " + p.label + " · проверь OCL Client в этом инстансе");
            }
        }
    }

    public static MultiInstanceManager get() {
        MultiInstanceManager m = INSTANCE;
        if (m == null) {
            synchronized (MultiInstanceManager.class) {
                m = INSTANCE;
                if (m == null) {
                    m = new MultiInstanceManager();
                    INSTANCE = m;
                }
            }
        }
        return m;
    }

    public static void init() {
        MinecraftClient c = MinecraftClient.getInstance();
        if (c != null) get().ensureStarted(c);
    }

    public static void setPreviewFps(int fps) {
        previewFps = Math.max(1, Math.min(20, fps));
    }

    public static int previewFps() {
        return previewFps;
    }

    public static void tick(MinecraftClient client) {
        MultiInstanceManager m = get();
        if (client == null) return;
        if (!m.started) m.ensureStarted(client);
        m.onTick(client);
    }

    public static void onFrameEnd() {
        MultiInstanceManager m = INSTANCE;
        if (m == null || !m.started || m.shuttingDown) return;
        try {
            MultiServer s = m.server;
            if (s != null) s.onFrameEnd();
            m.uploadPreviews();
        } catch (Throwable ignored) {}
    }

    public static void shutdown() {
        MultiInstanceManager m = INSTANCE;
        if (m != null) m.stopAll();
    }

    private synchronized void ensureStarted(MinecraftClient client) {
        if (started) return;
        this.mc = client;
        selfId = UUID.randomUUID().toString();
        try {
            selfAccount = client.getSession() != null ? client.getSession().getUsername() : "player";
        } catch (Throwable t) {
            selfAccount = "player";
        }
        selfInstance = detectSelfInstance(client);
        startedAt = System.currentTimeMillis();
        MultiRegistry.init();
        try {
            server = new MultiServer(client);
        } catch (Throwable t) {
            LOG.warn("Не удалось запустить локальный сервер мульти-инстанса", t);
            server = null;
        }
        started = true;
        lastRegistryRefresh = 0;
        forceHeartbeatNow();
    }

    private String detectSelfInstance(MinecraftClient client) {
        try {
            File dir = client.runDirectory;
            if (dir == null) return "minecraft";
            dir = dir.getAbsoluteFile();
            String name = dir.getName();
            if (name.equalsIgnoreCase("minecraft") || name.equalsIgnoreCase(".minecraft")) {
                File parent = dir.getParentFile();
                if (parent != null) {
                    String cfgName = readInstanceName(new File(parent, "instance.cfg"));
                    if (cfgName != null && !cfgName.isBlank()) return cfgName;
                    if (parent.getName() != null && !parent.getName().isBlank()) return parent.getName();
                }
            }
            return name;
        } catch (Throwable t) {
            return "minecraft";
        }
    }

    private static String readInstanceName(File cfg) {
        if (cfg == null || !cfg.isFile()) return null;
        try {
            for (String line : Files.readAllLines(cfg.toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith("name=")) return line.substring(5).trim();
            }
        } catch (IOException ignored) {}
        return null;
    }

    public String selfId() { return selfId; }
    public String selfAccount() { return selfAccount; }
    public String selfInstance() { return selfInstance; }

    public List<InstanceInfo> cachedInstances() {
        return cachedInstances;
    }

    public InstanceInfo findInstance(String id) {
        if (id == null) return null;
        for (InstanceInfo i : cachedInstances) if (id.equals(i.id)) return i;
        return null;
    }

    // ------------------------------------------------------------ тик

    private void onTick(MinecraftClient client) {
        if (shuttingDown) return;
        this.mc = client;
        long now = System.currentTimeMillis();

        // реестр чужих инстансов
        if (now - lastRegistryRefresh >= 250 || lastRegistryRefresh == 0) {
            refreshRegistry();
            lastRegistryRefresh = now;
        }
        tickPending(now);

        // предпросмотр: подключаемся к запущенным инстансам, пока открыто меню
        tickPreviewDemand(now);

        // выбранный инстанс: бинды Биндера и клики из радиального меню
        tickActionTarget(client, now);

        // разовые ЛКМ/ПКМ от других инстансов, выбравших нас
        MultiServer s = server;
        if (s != null) {
            int click;
            while ((click = s.pollRemoteClick()) != 0) applyRemoteClick(client, click);
        }

        // heartbeat
        String state = String.valueOf(client.world != null && client.player != null);
        if (!state.equals(lastHeartbeatState) || now - lastHeartbeat >= 400) {
            lastHeartbeatState = state;
            lastHeartbeat = now;
            writeHeartbeat(client);
        }
    }

    private void refreshRegistry() {
        List<InstanceInfo> list = MultiRegistry.list();
        list.removeIf(i -> selfId.equals(i.id));
        cachedInstances = list;
    }

    public void refreshNow() {
        refreshRegistry();
        lastRegistryRefresh = System.currentTimeMillis();
    }

    private void writeHeartbeat(MinecraftClient client) {
        if (selfId.isEmpty()) return;
        MultiServer s = server;
        InstanceInfo info = new InstanceInfo();
        info.id = selfId;
        info.account = selfAccount;
        info.instance = selfInstance;
        info.gameDir = client.runDirectory != null ? client.runDirectory.getAbsolutePath() : "";
        info.pid = ProcessHandle.current().pid();
        info.port = s != null ? s.port() : 0;
        info.started = startedAt;
        info.heartbeat = System.currentTimeMillis();
        info.inWorld = client.world != null && client.player != null;
        MultiRegistry.write(info);
    }

    private void forceHeartbeatNow() {
        MinecraftClient c = mc;
        if (c == null || selfId.isEmpty()) return;
        lastHeartbeatState = "";
        lastHeartbeat = 0;
        writeHeartbeat(c);
    }

    // ------------------------------------------------------------ предпросмотр (клиент)

    /** Вызывается UI каждый кадр, пока меню/страница видны. focusId — инстанс с крупным предпросмотром. */
    public void requestPreviewView() {
        previewDemandUntil = System.currentTimeMillis() + PREVIEW_DEMAND_MS;
    }

    public void requestPreviewView(String focusId) {
        previewDemandUntil = System.currentTimeMillis() + PREVIEW_DEMAND_MS;
        previewFocusId = focusId;
    }

    private void tickPreviewDemand(long now) {
        boolean demand = now < previewDemandUntil;
        if (!demand) {
            if (!previewClients.isEmpty()) {
                for (String id : new ArrayList<>(previewClients.keySet())) closePreview(id, false);
            }
            if (!textures.isEmpty()) destroyAllTextures();
            return;
        }
        Set<String> alive = new HashSet<>();
        for (InstanceInfo info : cachedInstances) alive.add(info.id);
        for (String id : new ArrayList<>(previewClients.keySet())) {
            PreviewClient pc = previewClients.get(id);
            if (!alive.contains(id)) {
                closePreview(id, true);
            } else if (pc != null && pc.isClosed()) {
                previewClients.remove(id, pc);
                previewRetryAt.put(id, now + 1500);
            }
        }
        for (String id : new ArrayList<>(textures.keySet())) {
            if (!alive.contains(id)) destroyTexture(id);
        }
        for (InstanceInfo info : cachedInstances) ensurePreview(info, now);

        int baseFps = Math.max(5, Math.min(10, previewFps));
        int thumbFps = Math.max(5, baseFps - 2);
        String focus = previewFocusId;
        for (Map.Entry<String, PreviewClient> e : previewClients.entrySet()) {
            PreviewClient pc = e.getValue();
            if (pc == null || pc.isClosed()) continue;
            if (e.getKey().equals(focus)) {
                pc.request(MultiImages.MAX_W, MultiImages.MAX_H, baseFps);
            } else {
                pc.request(THUMB_MAX_W, THUMB_MAX_H, thumbFps);
            }
        }
    }

    private void ensurePreview(InstanceInfo info, long now) {
        if (info == null || info.id == null || info.id.isEmpty()) return;
        if (info.port <= 0) return;
        if (previewClients.containsKey(info.id)) return;
        if (previewConnecting.contains(info.id)) return;
        long retry = previewRetryAt.getOrDefault(info.id, 0L);
        if (now < retry) return;
        previewConnecting.add(info.id);
        final String id = info.id;
        final int port = info.port;
        final int thumbFps = Math.max(5, Math.min(10, previewFps) - 2);
        try {
            io.submit(() -> {
                try {
                    if (shuttingDown || System.currentTimeMillis() >= previewDemandUntil) return;
                    PreviewClient pc = new PreviewClient(id, port, selfId, selfAccount, selfInstance,
                            THUMB_MAX_W, THUMB_MAX_H, thumbFps);
                    if (shuttingDown || System.currentTimeMillis() >= previewDemandUntil) {
                        pc.close();
                        return;
                    }
                    PreviewClient old = previewClients.put(id, pc);
                    if (old != null) old.close();
                } catch (Throwable t) {
                    previewRetryAt.put(id, System.currentTimeMillis() + 1500);
                } finally {
                    previewConnecting.remove(id);
                }
            });
        } catch (Throwable t) {
            previewConnecting.remove(info.id);
        }
    }

    private void closePreview(String id, boolean destroyTexture) {
        PreviewClient pc = previewClients.remove(id);
        if (pc != null) pc.close();
        previewRetryAt.remove(id);
        if (destroyTexture) destroyTexture(id);
    }

    /** Забрать готовые кадры у клиентов и обновить текстуры (поток отрисовки). */
    public void uploadPreviews() {
        MinecraftClient client = mc;
        if (client == null) return;
        for (Map.Entry<String, PreviewClient> e : previewClients.entrySet()) {
            PreviewClient pc = e.getValue();
            if (pc == null) continue;
            PreviewClient.Frame frame = pc.poll();
            if (frame == null) continue;
            applyFrame(client, e.getKey(), frame);
        }
    }

    private static Identifier previewTexId(String id) {
        return Identifier.of("oclclient", "multi/preview_" + sanitize(id));
    }

    private void applyFrame(MinecraftClient client, String id, PreviewClient.Frame frame) {
        int w = frame.width(), h = frame.height();
        int[] px = frame.abgr();
        if (w <= 0 || h <= 0 || px == null || px.length < w * h) return;
        try {
            PreviewSlot slot = textures.get(id);
            if (slot != null && (slot.width != w || slot.height != h)) {
                destroyTexture(id);
                slot = null;
            }
            if (slot == null) {
                Identifier texId = previewTexId(id);
                NativeImage img = new NativeImage(NativeImage.Format.RGBA, w, h, false);
                NativeImageBackedTexture tex;
                try {
                    MultiImages.writePixels(img, px, w, h);
                    tex = Compat.nativeTex(img, true);
                } catch (Throwable t) {
                    try { img.close(); } catch (Throwable ignored) {}
                    throw t;
                }
                TextureManager tm = client.getTextureManager();
                try { tm.destroyTexture(texId); } catch (Throwable ignored) {}
                tm.registerTexture(texId, tex);
                textures.put(id, new PreviewSlot(texId, tex, w, h));
            } else {
                NativeImage img = slot.tex.getImage();
                if (img == null) return;
                MultiImages.writePixels(img, px, w, h);
                slot.tex.upload();
            }
        } catch (Throwable ignored) {}
    }

    private static String sanitize(String id) {
        String s = id == null ? "x" : id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        return s.length() > 48 ? s.substring(0, 48) : s;
    }

    public PreviewTexture previewTexture(String instanceId) {
        PreviewSlot slot = textures.get(instanceId);
        return slot == null ? null : slot.view;
    }

    private void destroyTexture(String id) {
        PreviewSlot slot = textures.remove(id);
        MinecraftClient client = mc;
        if (slot != null && client != null) {
            try { client.getTextureManager().destroyTexture(slot.view.id()); } catch (Throwable ignored) {}
        }
    }

    private void destroyAllTextures() {
        for (String id : new ArrayList<>(textures.keySet())) destroyTexture(id);
    }

    // ------------------------------------------------------------ удалённые действия

    public void disconnectTarget(String targetId) {
        MinecraftClient client = mc;
        if (client == null || targetId == null || shuttingDown) return;
        InstanceInfo info = findInstance(targetId);
        if (info == null) {
            refreshNow();
            info = findInstance(targetId);
        }
        if (info == null || info.port <= 0) {
            Toasts.push("Инстанс уже недоступен");
            return;
        }
        final InstanceInfo target = info;
        final String label = info.label();
        io.submit(() -> {
            boolean ok = false;
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", target.port), 1200);
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                MultiProtocol.write(out, MultiProtocol.MSG_HELLO, MultiProtocol.helloPayload(selfId, selfAccount, selfInstance));
                MultiProtocol.write(out, MultiProtocol.MSG_DISCONNECT, null);
                out.flush();
                ok = true;
            } catch (Throwable ignored) {}
            final boolean sent = ok;
            client.execute(() -> Toasts.push(sent ? "Выход из сервера: " + label : "Не удалось связаться: " + label));
        });
    }

    public void disconnectLocal() {
        MinecraftClient client = mc;
        if (client == null) return;
        if (client.world == null) {
            Toasts.push("Ты не в сервере");
            return;
        }
        client.execute(() -> Compat.disconnect(client, client.isInSingleplayer()));
    }

    // ------------------------------------------------------------ выбранный инстанс: действия радиального меню

    public String actionTargetId() { return actionTargetId; }

    public boolean isActionTarget(String id) {
        return id != null && id.equals(actionTargetId);
    }

    /** Выбрать/снять инстанс, который выполняет бинды Биндера и клики ЛКМ/ПКМ из радиального меню. */
    public void toggleActionTarget(String id, String label) {
        if (id == null) return;
        if (id.equals(actionTargetId)) {
            clearActionTarget(true);
            return;
        }
        closeActionConnection();
        actionTargetId = id;
        actionTargetLabel = label == null ? "" : label;
        actionMissingSince = 0;
        lastActionConnectAt = 0;
        Toasts.push("Действия радиального меню: " + actionTargetLabel);
    }

    private void clearActionTarget(boolean notify) {
        boolean had = actionTargetId != null;
        actionTargetId = null;
        actionTargetLabel = null;
        actionMissingSince = 0;
        closeActionConnection();
        if (notify && had) Toasts.push("Выбор инстанса снят");
    }

    private void closeActionConnection() {
        actionConnSeq++;
        actionConnecting = false;
        ActionClient ac = actionConn;
        actionConn = null;
        actionConnPort = 0;
        pendingBinds.clear();
        pendingClicks.clear();
        if (ac != null) ac.close();
    }

    /**
     * Вызывается из BindManager.run на потоке клиента при срабатывании бинда.
     * true — бинд передан выбранному инстансу и локально выполняться не должен.
     */
    public static boolean forwardLocalBind(String type, String value) {
        MultiInstanceManager m = INSTANCE;
        return m != null && m.forwardBind(type, value);
    }

    private boolean forwardBind(String type, String value) {
        if (shuttingDown || actionTargetId == null || value == null || value.isBlank()) return false;
        ActionClient ac = actionConn;
        if (ac != null && !ac.isClosed()) {
            ac.sendBind(type, value);
        } else {
            if (pendingBinds.size() >= 32) pendingBinds.removeFirst();
            pendingBinds.addLast(new MultiProtocol.BindAction(type == null ? "" : type, value));
        }
        return true;
    }

    /** Кнопка радиального меню: разовый клик ЛКМ/ПКМ в выбранном инстансе. */
    public boolean clickActionTarget(int mask, String buttonName) {
        if (shuttingDown || (mask & (MultiProtocol.CLICK_LEFT | MultiProtocol.CLICK_RIGHT)) == 0) return false;
        String id = actionTargetId;
        if (id == null) {
            Toasts.push("Сначала выбери инстанс в колесе мульти-инстанса");
            return false;
        }
        ActionClient ac = actionConn;
        if (ac != null && !ac.isClosed()) {
            ac.sendClick(mask);
        } else {
            if (pendingClicks.size() >= 32) pendingClicks.removeFirst();
            pendingClicks.addLast(mask);
        }
        String label = actionTargetLabel;
        Toasts.push((buttonName == null ? "Клик" : buttonName)
                + (label == null || label.isBlank() ? "" : " → " + label));
        return true;
    }

    private void tickActionTarget(MinecraftClient client, long now) {
        String id = actionTargetId;
        if (id == null) {
            if (actionConn != null || actionConnecting) closeActionConnection();
            actionMissingSince = 0;
            return;
        }
        InstanceInfo target = findInstance(id);
        if (target == null || target.port <= 0) {
            if (actionMissingSince == 0) actionMissingSince = now;
            if (now - actionMissingSince >= 1500) {
                String label = actionTargetLabel;
                clearActionTarget(false);
                Toasts.push("Цель биндов и кликов отключилась"
                        + (label == null || label.isBlank() ? "" : ": " + label));
            }
            return;
        }
        actionMissingSince = 0;

        ActionClient ac = actionConn;
        if (ac != null && (ac.isClosed() || actionConnPort != target.port)) {
            closeActionConnection();
            ac = null;
        }
        if (ac == null && !actionConnecting && now - lastActionConnectAt >= 1000) {
            actionConnecting = true;
            lastActionConnectAt = now;
            final int port = target.port;
            final int seq = ++actionConnSeq;
            try {
                io.submit(() -> {
                    ActionClient created = null;
                    try {
                        if (!shuttingDown) {
                            created = new ActionClient(id, port, selfId, selfAccount, selfInstance);
                        }
                    } catch (Throwable ignored) {
                    }
                    final ActionClient cc = created;
                    try {
                        client.execute(() -> {
                            if (seq != actionConnSeq) {
                                if (cc != null) cc.close();
                                return;
                            }
                            actionConnecting = false;
                            if (cc == null) return;
                            if (shuttingDown || !id.equals(actionTargetId)) {
                                cc.close();
                                return;
                            }
                            InstanceInfo cur = findInstance(id);
                            if (cur == null || cur.port != port) {
                                cc.close();
                                return;
                            }
                            ActionClient old = actionConn;
                            actionConn = cc;
                            actionConnPort = port;
                            if (old != null) old.close();
                            while (!pendingBinds.isEmpty() && !cc.isClosed()) {
                                MultiProtocol.BindAction ba = pendingBinds.pollFirst();
                                if (ba != null) cc.sendBind(ba.type(), ba.value());
                            }
                            while (!pendingClicks.isEmpty() && !cc.isClosed()) {
                                Integer mask = pendingClicks.pollFirst();
                                if (mask != null) cc.sendClick(mask);
                            }
                        });
                    } catch (Throwable t) {
                        if (cc != null) cc.close();
                        if (seq == actionConnSeq) actionConnecting = false;
                    }
                });
            } catch (Throwable t) {
                actionConnecting = false;
            }
        }
    }

    // ------------------------------------------------------------ удалённые клики (цель)

    /** Выполнить разовый клик ЛКМ/ПКМ, присланный инстансом, который выбрал нас. */
    private void applyRemoteClick(MinecraftClient client, int mask) {
        if (client == null || client.player == null || client.world == null
                || client.options == null || client.interactionManager == null
                || client.currentScreen != null) {
            return;
        }
        boolean left = (mask & MultiProtocol.CLICK_LEFT) != 0;
        boolean right = (mask & MultiProtocol.CLICK_RIGHT) != 0;
        if (!left && !right) return;
        MinecraftClientAccessor acc;
        try { acc = (MinecraftClientAccessor) (Object) client; } catch (Throwable t) { return; }
        if (left) {
            try { acc.ocl$doAttack(); } catch (Throwable ignored) {}
        }
        if (right) {
            try { acc.ocl$doItemUse(); } catch (Throwable ignored) {}
        }
    }

    // ------------------------------------------------------------ остановка

    private void stopAll() {
        if (shuttingDown) return;
        shuttingDown = true;
        actionTargetId = null;
        actionTargetLabel = null;
        actionMissingSince = 0;
        closeActionConnection();
        pendingLaunches.clear();
        for (String id : new ArrayList<>(previewClients.keySet())) closePreview(id, false);
        destroyAllTextures();
        MultiServer s = server;
        if (s != null) {
            try { s.stop(); } catch (Throwable ignored) {}
        }
        MultiRegistry.remove(selfId);
        io.shutdownNow();
    }
}
