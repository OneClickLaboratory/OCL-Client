package dev.ocl.client.multi;

import dev.ocl.client.gui.MultiInstanceScreen;
import dev.ocl.client.mixin.extra.MinecraftClientAccessor;
import dev.ocl.client.mixin.extra.MouseAccessor;
import dev.ocl.client.module.misc.MultiInstanceModule;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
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
 * локальный сервер (предпросмотр/управление), клиент предпросмотра, удалённое управление.
 */
public final class MultiInstanceManager {
    private static final Logger LOG = LogManager.getLogger("OCL-Multi");

    private static volatile MultiInstanceManager INSTANCE;
    private static volatile int previewFps = 8;
    private static final long PREVIEW_DEMAND_MS = 1200;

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
    private final Map<String, PreviewTexture> textures = new HashMap<>();
    private volatile List<InstanceInfo> cachedInstances = new ArrayList<>();
    private final List<PendingLaunch> pendingLaunches = new CopyOnWriteArrayList<>();
    private volatile long previewDemandUntil;
    private long lastRegistryRefresh;
    private long lastHeartbeat;
    private String lastHeartbeatState = "";
    private long startedAt;

    private volatile ControlClient controlConn;
    private volatile String controllingId;
    private volatile String controllingLabel;
    private volatile String pendingControlId;
    private boolean wasRemoteActive;
    private boolean prevRemoteAttack;
    private boolean prevRemoteUse;

    private MultiInstanceManager() {}

    public record PreviewTexture(Identifier id, int width, int height) {}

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
        public volatile boolean processSeen;
        public volatile long processSeenAt;
        public volatile long gameLoadedAt;
        public volatile boolean connectionFailed;
        public volatile long lastLogMtime;
        public volatile long lastProcessCheck;

        PendingLaunch(String prismInstanceId, String label, String account, String instanceDir, String gameDir,
                      long startedAt, long logMtimeAtLaunch) {
            this.prismInstanceId = prismInstanceId;
            this.label = label;
            this.account = account;
            this.instanceDir = instanceDir;
            this.gameDir = gameDir;
            this.startedAt = startedAt;
            this.logMtimeAtLaunch = logMtimeAtLaunch;
            this.lastLogMtime = logMtimeAtLaunch;
        }

        public String stageText() {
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
                    inst.gameDir().getAbsolutePath(), launchRequestedAt, logMtime));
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
                    Toasts.push("Minecraft запущен, но OCL Client не подключился: " + p.label
                            + " · обнови OCL Client в этом инстансе");
                }
            }
            long limit = p.connectionFailed ? 180000L : (p.processSeen ? 600000L : 300000L);
            if (now - p.startedAt > limit) {
                pendingLaunches.remove(p);
                Toasts.push("Инстанс не появился в сети: " + p.label + " · проверь OCL Client в этом инстансе");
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

    /** true — локальный ввод персонажа нужно заблокировать (мы управляем другим или управляют нами). */
    public static boolean shouldBlockLocalInput() {
        MultiInstanceManager m = INSTANCE;
        return m != null && m.blocksLocalInput();
    }

    private boolean blocksLocalInput() {
        if (controllingId != null) return true;
        MultiServer s = server;
        return s != null && s.hasController();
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

    public String controllingId() { return controllingId; }
    public String controllingLabel() { return controllingLabel; }
    public String pendingControlId() { return pendingControlId; }

    public boolean isRemoteControlled() {
        MultiServer s = server;
        return s != null && s.hasController();
    }

    public String remoteControllerName() {
        MultiServer s = server;
        return s != null ? s.controllerName() : "";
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

        // управление другим инстансом
        tickControlling(client, now);

        // удалённое управление нашим персонажем
        MultiServer s = server;
        boolean remote = s != null && s.hasController();
        if (remote) {
            applyRemoteInput(client, s);
            wasRemoteActive = true;
        } else if (wasRemoteActive) {
            releaseRemoteInput(client);
            wasRemoteActive = false;
        }

        // heartbeat
        String state = (controllingId == null ? "" : controllingId) + "|" + (s == null ? "" : s.controllerId())
                + "|" + (client.world != null && client.player != null);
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
        info.controlling = controllingId == null ? "" : controllingId;
        info.controlledBy = s != null ? s.controllerId() : "";
        info.controlledByName = s != null ? s.controllerName() : "";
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

    /** Вызывается UI каждый кадр, пока меню/страница видны. */
    public void requestPreviewView() {
        previewDemandUntil = System.currentTimeMillis() + PREVIEW_DEMAND_MS;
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
        try {
            io.submit(() -> {
                try {
                    if (shuttingDown || System.currentTimeMillis() >= previewDemandUntil) return;
                    PreviewClient pc = new PreviewClient(id, port, selfId, selfAccount, selfInstance);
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

    private void applyFrame(MinecraftClient client, String id, PreviewClient.Frame frame) {
        NativeImage img = null;
        try {
            int w = frame.width(), h = frame.height();
            int[] argb = frame.argb();
            if (w <= 0 || h <= 0 || argb == null || argb.length < w * h) return;
            img = new NativeImage(NativeImage.Format.RGBA, w, h, false);
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) img.setColorArgb(x, y, argb[row + x]);
            }
            Identifier texId = Identifier.of("oclclient", "multi/preview_" + sanitize(id));
            TextureManager tm = client.getTextureManager();
            try { tm.destroyTexture(texId); } catch (Throwable ignored) {}
            NativeImageBackedTexture tex = Compat.nativeTex(img, true);
            tm.registerTexture(texId, tex);
            textures.put(id, new PreviewTexture(texId, w, h));
            img = null; // теперь владеет текстура
        } catch (Throwable t) {
            if (img != null) {
                try { img.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static String sanitize(String id) {
        String s = id == null ? "x" : id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        return s.length() > 48 ? s.substring(0, 48) : s;
    }

    public PreviewTexture previewTexture(String instanceId) {
        return textures.get(instanceId);
    }

    private void destroyTexture(String id) {
        PreviewTexture t = textures.remove(id);
        MinecraftClient client = mc;
        if (t != null && client != null) {
            try { client.getTextureManager().destroyTexture(t.id()); } catch (Throwable ignored) {}
        }
    }

    private void destroyAllTextures() {
        for (String id : new ArrayList<>(textures.keySet())) destroyTexture(id);
    }

    // ------------------------------------------------------------ управление другим инстансом (контроллер)

    public void requestControl(String targetId) {
        MinecraftClient client = mc;
        if (client == null || targetId == null || shuttingDown) return;
        if (targetId.equals(controllingId)) {
            stopControl("Управление остановлено");
            return;
        }
        if (controllingId != null) stopControl(null);
        if (controlConn != null) {
            ControlClient old = controlConn;
            controlConn = null;
            old.close();
        }
        if (pendingControlId != null) return;
        InstanceInfo info = findInstance(targetId);
        if (info == null) {
            refreshNow();
            info = findInstance(targetId);
        }
        if (info == null || info.port <= 0) {
            Toasts.push("Инстанс уже недоступен");
            return;
        }
        pendingControlId = targetId;
        final InstanceInfo target = info;
        final String label = info.label();
        try {
            io.submit(() -> {
                if (shuttingDown) return;
                ControlClient cc;
                try {
                    cc = new ControlClient(target.id, label, target.port, selfId, selfAccount, selfInstance);
                } catch (Throwable t) {
                    client.execute(() -> {
                        if (target.id.equals(pendingControlId)) pendingControlId = null;
                        Toasts.push("Не удалось подключиться: " + label);
                    });
                    return;
                }
                client.execute(() -> {
                    if (shuttingDown || controllingId != null || !target.id.equals(pendingControlId)) {
                        cc.close();
                        return;
                    }
                    controlConn = cc;
                    cc.start(new ControlClient.Listener() {
                        @Override public void onAccepted() {
                            client.execute(() -> onControlAccepted(cc, target.id, label));
                        }
                        @Override public void onDenied(String by) {
                            client.execute(() -> onControlDenied(cc, by));
                        }
                        @Override public void onClosed(String reason) {
                            client.execute(() -> onControlClosed(cc, reason));
                        }
                    });
                });
            });
        } catch (Throwable t) {
            pendingControlId = null;
            Toasts.push("Не удалось подключиться: " + label);
        }
    }

    private void onControlAccepted(ControlClient cc, String targetId, String label) {
        if (shuttingDown || controlConn != cc || !targetId.equals(pendingControlId)) {
            cc.close();
            return;
        }
        pendingControlId = null;
        controllingId = targetId;
        controllingLabel = label;
        forceHeartbeatNow();
        MinecraftClient client = mc;
        if (client != null && client.currentScreen != null) client.setScreen(null);
        Toasts.push("Управление: " + label + " · Esc — выйти");
    }

    private void onControlDenied(ControlClient cc, String by) {
        if (controlConn == cc) controlConn = null;
        if (pendingControlId != null) pendingControlId = null;
        cc.close();
        String who = by == null || by.isBlank() ? "" : ": " + by;
        Toasts.push("Управление уже занято" + who);
    }

    private void onControlClosed(ControlClient cc, String reason) {
        if (controlConn != cc) return;
        controlConn = null;
        boolean was = controllingId != null;
        controllingId = null;
        controllingLabel = null;
        boolean wasPending = !was && pendingControlId != null;
        pendingControlId = null;
        resetMouseDeltas(mc);
        restoreBoundStates(mc);
        forceHeartbeatNow();
        if (was) Toasts.push("Управление остановлено: " + reason);
        else if (wasPending) Toasts.push("Не удалось подключиться: " + reason);
    }

    /** Остановить управление (reason == null — без уведомления). */
    public void stopControl(String reason) {
        MinecraftClient client = mc;
        ControlClient cc = controlConn;
        controlConn = null;
        boolean was = controllingId != null;
        controllingId = null;
        controllingLabel = null;
        pendingControlId = null;
        if (cc != null) cc.close();
        if (was) {
            resetMouseDeltas(client);
            restoreBoundStates(client);
            forceHeartbeatNow();
        }
        if (reason != null && was) Toasts.push(reason);
    }

    private static void resetMouseDeltas(MinecraftClient client) {
        if (client == null) return;
        try {
            MouseAccessor ma = (MouseAccessor) client.mouse;
            ma.ocl$setCursorDeltaX(0);
            ma.ocl$setCursorDeltaY(0);
        } catch (Throwable ignored) {}
    }

    private void tickControlling(MinecraftClient client, long now) {
        String cid = controllingId;
        if (cid == null) return;
        ControlClient cc = controlConn;
        if (cc == null || cc.isClosed()) {
            controlConn = null;
            controllingId = null;
            controllingLabel = null;
            restoreBoundStates(client);
            forceHeartbeatNow();
            return;
        }
        if (Compat.keyDown(GLFW.GLFW_KEY_ESCAPE)) {
            stopControl("Управление остановлено");
            if (client.currentScreen != null && !(client.currentScreen instanceof MultiInstanceScreen)) {
                client.setScreen(null);
            }
            return;
        }
        // собственный персонаж стоит на месте
        clearOwnKeys(client);

        GameOptions o = client.options;
        if (o == null) return;
        long win = client.getWindow().getHandle();
        int keys = 0;
        if (isBoundDown(o.forwardKey, win)) keys |= MultiProtocol.K_FORWARD;
        if (isBoundDown(o.backKey, win)) keys |= MultiProtocol.K_BACK;
        if (isBoundDown(o.leftKey, win)) keys |= MultiProtocol.K_LEFT;
        if (isBoundDown(o.rightKey, win)) keys |= MultiProtocol.K_RIGHT;
        if (isBoundDown(o.jumpKey, win)) keys |= MultiProtocol.K_JUMP;
        if (isBoundDown(o.sneakKey, win)) keys |= MultiProtocol.K_SNEAK;
        if (isBoundDown(o.sprintKey, win)) keys |= MultiProtocol.K_SPRINT;
        if (isBoundDown(o.attackKey, win)) keys |= MultiProtocol.K_ATTACK;
        if (isBoundDown(o.useKey, win)) keys |= MultiProtocol.K_USE;
        int hotbar = -1;
        for (int i = 0; i < o.hotbarKeys.length && i < 9; i++) {
            if (isBoundDown(o.hotbarKeys[i], win)) {
                hotbar = i;
                break;
            }
        }
        float dx = 0f, dy = 0f;
        try {
            MouseAccessor ma = (MouseAccessor) client.mouse;
            double rawX = ma.ocl$getCursorDeltaX();
            double rawY = ma.ocl$getCursorDeltaY();
            if (rawX != 0 || rawY != 0) {
                ma.ocl$setCursorDeltaX(0);
                ma.ocl$setCursorDeltaY(0);
                double sens = o.getMouseSensitivity().getValue();
                double f = sens * 0.6 + 0.2;
                f = f * f * f * 8.0;
                dx = (float) (rawX * f);
                dy = (float) (rawY * f);
                if (Compat.invertY(client)) dy = -dy;
            }
        } catch (Throwable ignored) {}
        cc.sendInput(keys, dx, dy, hotbar);
    }

    private static boolean isBoundDown(KeyBinding kb, long win) {
        if (kb == null) return false;
        try {
            InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(kb);
            if (bound == null) return false;
            int code = bound.getCode();
            if (code < 0) return false;
            if (bound.getCategory() == InputUtil.Type.MOUSE) {
                return GLFW.glfwGetMouseButton(win, code) == GLFW.GLFW_PRESS;
            }
            if (bound.getCategory() == InputUtil.Type.KEYSYM) {
                return GLFW.glfwGetKey(win, code) == GLFW.GLFW_PRESS;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private void clearOwnKeys(MinecraftClient client) {
        if (client == null || client.options == null) return;
        GameOptions o = client.options;
        KeyBinding[] keys = {o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, o.sneakKey, o.sprintKey,
                o.attackKey, o.useKey};
        for (KeyBinding kb : keys) if (kb != null) kb.setPressed(false);
    }

    private void restoreBoundStates(MinecraftClient client) {
        if (client == null || client.options == null) return;
        long win = client.getWindow().getHandle();
        GameOptions o = client.options;
        KeyBinding[] keys = {o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, o.sneakKey, o.sprintKey,
                o.attackKey, o.useKey};
        for (KeyBinding kb : keys) if (kb != null) kb.setPressed(isBoundDown(kb, win));
    }

    // ------------------------------------------------------------ удалённое управление (цель)

    private void applyRemoteInput(MinecraftClient client, MultiServer s) {
        if (client.player == null || client.options == null) return;
        int hotbar = s.takeHotbar();
        if (hotbar >= 0 && hotbar < 9) {
            client.player.getInventory().selectedSlot = hotbar;
        }
        double dx = s.takeLookX();
        double dy = s.takeLookY();
        if (dx != 0 || dy != 0) {
            client.player.changeLookDirection(dx, dy);
        }
        int keys = s.remoteKeys();
        GameOptions o = client.options;
        o.forwardKey.setPressed((keys & MultiProtocol.K_FORWARD) != 0);
        o.backKey.setPressed((keys & MultiProtocol.K_BACK) != 0);
        o.leftKey.setPressed((keys & MultiProtocol.K_LEFT) != 0);
        o.rightKey.setPressed((keys & MultiProtocol.K_RIGHT) != 0);
        o.jumpKey.setPressed((keys & MultiProtocol.K_JUMP) != 0);
        o.sneakKey.setPressed((keys & MultiProtocol.K_SNEAK) != 0);
        o.sprintKey.setPressed((keys & MultiProtocol.K_SPRINT) != 0);

        boolean attack = (keys & MultiProtocol.K_ATTACK) != 0;
        boolean use = (keys & MultiProtocol.K_USE) != 0;
        MinecraftClientAccessor acc = (MinecraftClientAccessor) client;
        try {
            if (attack && client.attackCooldown <= 0) {
                if (!prevRemoteAttack || client.crosshairTarget instanceof EntityHitResult) {
                    acc.ocl$doAttack();
                }
            }
            acc.ocl$handleBlockBreaking(attack);
        } catch (Throwable ignored) {}
        prevRemoteAttack = attack;

        if (use) {
            if (!prevRemoteUse || (acc.ocl$getItemUseCooldown() == 0 && !client.player.isUsingItem())) {
                acc.ocl$doItemUse();
            }
        } else if (prevRemoteUse) {
            try {
                if (client.player.isUsingItem() && client.interactionManager != null) {
                    client.interactionManager.stopUsingItem(client.player);
                }
            } catch (Throwable ignored) {}
        }
        prevRemoteUse = use;
    }

    private void releaseRemoteInput(MinecraftClient client) {
        prevRemoteAttack = false;
        prevRemoteUse = false;
        if (client == null) return;
        if (client.options != null) {
            GameOptions o = client.options;
            KeyBinding[] keys = {o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, o.sneakKey, o.sprintKey,
                    o.attackKey, o.useKey};
            for (KeyBinding kb : keys) if (kb != null) kb.setPressed(false);
        }
        resetMouseDeltas(client);
        try {
            ((MinecraftClientAccessor) client).ocl$handleBlockBreaking(false);
        } catch (Throwable ignored) {}
        restoreBoundStates(client);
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
        if (targetId.equals(controllingId)) stopControl(null);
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

    // ------------------------------------------------------------ HUD

    public void renderHud(DrawContext ctx) {
        MinecraftClient client = mc;
        if (client == null || client.options == null) return;
        if (MultiInstanceModule.INSTANCE != null && !MultiInstanceModule.INSTANCE.hudEnabled()) return;
        String text = null;
        int color = 0xFF4C8DFF;
        if (controllingId != null) {
            text = "Управление: " + (controllingLabel == null ? "инстанс" : controllingLabel) + " · Esc — выйти";
        } else {
            MultiServer s = server;
            if (s != null && s.hasController()) {
                text = "Тобой управляет: " + s.controllerName();
                color = 0xFFFFB04C;
            }
        }
        if (text == null) return;
        try {
            TextRenderer tr = client.textRenderer;
            int w = tr.getWidth(text) + 16;
            int x = (Hud.sw() - w) / 2;
            int y = 6;
            Render2D.round(ctx, x, y, w, 16, 0xD0101018);
            ctx.fill(x, y, x + 2, y + 16, color);
            ctx.drawText(tr, text, x + 8, y + 4, 0xFFF0F0F5, false);
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------ остановка

    private void stopAll() {
        if (shuttingDown) return;
        shuttingDown = true;
        ControlClient cc = controlConn;
        controlConn = null;
        controllingId = null;
        controllingLabel = null;
        pendingControlId = null;
        if (cc != null) {
            try { cc.close(); } catch (Throwable ignored) {}
        }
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
