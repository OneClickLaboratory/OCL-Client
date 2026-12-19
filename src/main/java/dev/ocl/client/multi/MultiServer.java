package dev.ocl.client.multi;

import dev.ocl.client.util.BindManager;
import dev.ocl.client.util.Compat;
import net.minecraft.client.MinecraftClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Сервер инстанса: принимает подключения других OCL-инстансов по localhost.
 * Обслуживает запросы предпросмотра (кадры JPEG), бинды Биндера, ЛКМ/ПКМ и выход из сервера.
 */
public final class MultiServer {
    private static final Logger LOG = LogManager.getLogger("OCL-Multi");

    private final MinecraftClient mc;
    private final ServerSocket serverSocket;
    private final List<Session> sessions = new CopyOnWriteArrayList<>();
    private final ExecutorService encoder = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ocl-multi-encode");
        t.setDaemon(true);
        return t;
    });
    private final Object clickLock = new Object();
    /** Очередь разовых кликов ЛКМ/ПКМ для нашего персонажа от выбранного инстанса. */
    private final Deque<Integer> remoteClicks = new ArrayDeque<>();
    private volatile boolean previewWanted;
    private volatile int captureW = MultiImages.MAX_W;
    private volatile int captureH = MultiImages.MAX_H;
    private volatile int captureFps = 8;
    private volatile long lastCaptureMs;
    private final AtomicBoolean frameBusy = new AtomicBoolean();
    private volatile boolean running = true;

    public MultiServer(MinecraftClient mc) throws IOException {
        this.mc = mc;
        this.serverSocket = new ServerSocket(0, 32, InetAddress.getLoopbackAddress());
        Thread accept = new Thread(this::acceptLoop, "ocl-multi-accept");
        accept.setDaemon(true);
        accept.start();
    }

    public int port() { return serverSocket.getLocalPort(); }

    private void acceptLoop() {
        while (running && !serverSocket.isClosed()) {
            try {
                Socket s = serverSocket.accept();
                s.setTcpNoDelay(true);
                Session sess = new Session(s);
                sessions.add(sess);
                Thread t = new Thread(() -> readLoop(sess), "ocl-multi-conn");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (!running || serverSocket.isClosed()) break;
            }
        }
    }

    private void readLoop(Session sess) {
        try {
            sess.in = new DataInputStream(new BufferedInputStream(sess.socket.getInputStream()));
            sess.out = new DataOutputStream(new BufferedOutputStream(sess.socket.getOutputStream()));
            while (running) {
                MultiProtocol.Frame f = MultiProtocol.read(sess.in);
                if (f == null) break;
                if (!sess.helloDone) {
                    if (f.type() != MultiProtocol.MSG_HELLO) break;
                    MultiProtocol.Hello h = MultiProtocol.readHello(f.payload());
                    sess.peerId = h.id() == null ? "" : h.id();
                    sess.peerAccount = h.account() == null ? "" : h.account();
                    sess.peerInstance = h.instance() == null ? "" : h.instance();
                    sess.helloDone = true;
                    continue;
                }
                switch (f.type()) {
                    case MultiProtocol.MSG_PREVIEW_REQ -> {
                        MultiProtocol.PreviewReq req = MultiProtocol.readPreviewReq(f.payload(),
                                MultiImages.MAX_W, MultiImages.MAX_H, MultiInstanceManager.previewFps());
                        sess.reqW = clamp(req.width(), 160, 1280);
                        sess.reqH = clamp(req.height(), 90, 720);
                        sess.reqFps = clamp(req.fps(), 1, 30);
                        sess.preview = true;
                        updatePreviewWanted();
                        lastCaptureMs = 0;
                    }
                    case MultiProtocol.MSG_PREVIEW_STOP -> {
                        sess.preview = false;
                        updatePreviewWanted();
                    }
                    case MultiProtocol.MSG_ACTION_BIND -> {
                        MultiProtocol.BindAction ba = MultiProtocol.readActionBind(f.payload());
                        if (ba != null && ba.value() != null && !ba.value().isBlank()) {
                            try {
                                mc.execute(() -> {
                                    if (mc.player == null || mc.world == null) return;
                                    try {
                                        BindManager.runRemote(ba.type(), ba.value());
                                    } catch (Throwable t) {
                                        LOG.warn("remote bind failed", t);
                                    }
                                });
                            } catch (Throwable ignored) {}
                        }
                    }
                    case MultiProtocol.MSG_ACTION_CLICK -> {
                        int mask = MultiProtocol.readActionClick(f.payload())
                                & (MultiProtocol.CLICK_LEFT | MultiProtocol.CLICK_RIGHT);
                        if (mask != 0) {
                            synchronized (clickLock) {
                                if (remoteClicks.size() < 32) remoteClicks.addLast(mask);
                                else {
                                    remoteClicks.removeFirst();
                                    remoteClicks.addLast(mask);
                                }
                            }
                        }
                    }
                    case MultiProtocol.MSG_DISCONNECT -> mc.execute(() -> {
                        if (mc.world != null) {
                            try {
                                Compat.disconnect(mc, mc.isInSingleplayer());
                            } catch (Throwable t) {
                                LOG.warn("disconnect failed", t);
                            }
                        }
                    });
                    default -> {}
                }
            }
        } catch (IOException ignored) {
        } finally {
            cleanup(sess);
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void cleanup(Session sess) {
        if (!sess.closed.compareAndSet(false, true)) return;
        sessions.remove(sess);
        sess.preview = false;
        updatePreviewWanted();
        try { sess.socket.close(); } catch (IOException ignored) {}
    }

    /** Пересчитать общие параметры захвата по всем активным зрителям. */
    private synchronized void updatePreviewWanted() {
        int w = 0, h = 0, fps = 0;
        for (Session s : sessions) {
            if (s.preview && !s.closed.get()) {
                w = Math.max(w, s.reqW);
                h = Math.max(h, s.reqH);
                fps = Math.max(fps, s.reqFps);
            }
        }
        if (fps <= 0) {
            previewWanted = false;
            frameBusy.set(false);
            return;
        }
        captureW = clamp(w <= 0 ? MultiImages.MAX_W : w, 160, 1280);
        captureH = clamp(h <= 0 ? MultiImages.MAX_H : h, 90, 720);
        captureFps = clamp(fps, 1, 30);
        previewWanted = true;
    }

    // ------------------------------------------------------------ предпросмотр

    /** Вызывается в конце кадра на потоке отрисовки. */
    public void onFrameEnd() {
        if (!previewWanted || !running) return;
        int fps = captureFps;
        if (fps < 1) fps = 1;
        long interval = Math.max(33L, 1000L / fps);
        long now = System.currentTimeMillis();
        if (now - lastCaptureMs < interval) return;
        if (!frameBusy.compareAndSet(false, true)) return;
        lastCaptureMs = now;
        final int maxW = captureW;
        final int maxH = captureH;
        try {
            Compat.screenshot(mc, img -> {
                MultiImages.Snapshot snap = null;
                try {
                    snap = MultiImages.snapshotScaled(img, maxW, maxH);
                } catch (Throwable t) {
                    LOG.warn("preview snapshot failed", t);
                } finally {
                    if (img != null) {
                        try { img.close(); } catch (Throwable ignored) {}
                    }
                }
                if (snap == null || !previewWanted) {
                    frameBusy.set(false);
                    return;
                }
                final MultiImages.Snapshot shot = snap;
                try {
                    encoder.submit(() -> {
                        try {
                            if (!previewWanted) return;
                            byte[] jpeg = MultiImages.encodeJpeg(shot.argb(), shot.width(), shot.height());
                            if (jpeg == null) return;
                            byte[] payload = MultiProtocol.shotPayload(shot.width(), shot.height(), jpeg);
                            for (Session s : sessions) {
                                if (!s.preview || s.closed.get()) continue;
                                try {
                                    s.send(MultiProtocol.MSG_PREVIEW_FRAME, payload);
                                } catch (IOException e) {
                                    s.close();
                                }
                            }
                        } finally {
                            frameBusy.set(false);
                        }
                    });
                } catch (Throwable t) {
                    frameBusy.set(false);
                }
            });
        } catch (Throwable t) {
            frameBusy.set(false);
        }
    }

    // ------------------------------------------------------------ действия

    /** Забрать следующий разовый клик (CLICK_LEFT / CLICK_RIGHT) или 0. */
    public int pollRemoteClick() {
        synchronized (clickLock) { return remoteClicks.isEmpty() ? 0 : remoteClicks.pollFirst(); }
    }

    public void stop() {
        running = false;
        previewWanted = false;
        synchronized (clickLock) {
            remoteClicks.clear();
        }
        try { serverSocket.close(); } catch (IOException ignored) {}
        for (Session s : sessions) s.close();
        sessions.clear();
        encoder.shutdownNow();
    }

    // ------------------------------------------------------------ сессия

    private final class Session {
        final Socket socket;
        final AtomicBoolean closed = new AtomicBoolean();
        DataInputStream in;
        DataOutputStream out;
        String peerId = "";
        String peerAccount = "";
        String peerInstance = "";
        boolean helloDone;
        volatile boolean preview;
        volatile int reqW = MultiImages.MAX_W;
        volatile int reqH = MultiImages.MAX_H;
        volatile int reqFps = 8;

        Session(Socket socket) {
            this.socket = socket;
        }

        void send(int type, byte[] payload) throws IOException {
            DataOutputStream o = out;
            if (o == null) throw new IOException("not ready");
            MultiProtocol.write(o, type, payload);
        }

        void close() {
            cleanup(this);
        }
    }
}
