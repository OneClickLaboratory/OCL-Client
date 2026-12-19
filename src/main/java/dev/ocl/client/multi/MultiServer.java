package dev.ocl.client.multi;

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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Сервер инстанса: принимает подключения других OCL-инстансов по localhost.
 * Обслуживает запросы предпросмотра (кадры JPEG), удалённое управление и выход из сервера.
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
    private final Object controlLock = new Object();
    private final Object inputLock = new Object();
    private volatile Session controller;
    private int inputKeys;
    private double lookX, lookY;
    private int pendingHotbar = -1;
    private volatile boolean previewWanted;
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
                        sess.preview = true;
                        previewWanted = true;
                        lastCaptureMs = 0;
                    }
                    case MultiProtocol.MSG_PREVIEW_STOP -> {
                        sess.preview = false;
                        updatePreviewWanted();
                    }
                    case MultiProtocol.MSG_CONTROL_START -> {
                        boolean accepted;
                        String deniedBy = "";
                        synchronized (controlLock) {
                            if (controller == null || controller == sess || controller.closed.get()) {
                                controller = sess;
                                accepted = true;
                            } else {
                                accepted = false;
                                deniedBy = controller.displayName();
                            }
                        }
                        if (accepted) {
                            synchronized (inputLock) {
                                inputKeys = 0; lookX = 0; lookY = 0; pendingHotbar = -1;
                            }
                            try {
                                sess.send(MultiProtocol.MSG_CONTROL_ACCEPT, MultiProtocol.namePayload(""));
                            } catch (IOException e) {
                                sess.close();
                            }
                        } else {
                            try {
                                sess.send(MultiProtocol.MSG_CONTROL_DENY, MultiProtocol.namePayload(deniedBy));
                            } catch (IOException e) {
                                sess.close();
                            }
                        }
                    }
                    case MultiProtocol.MSG_CONTROL_STOP -> releaseController(sess);
                    case MultiProtocol.MSG_INPUT -> {
                        if (controller == sess) {
                            MultiProtocol.Input in = MultiProtocol.readInput(f.payload());
                            synchronized (inputLock) {
                                inputKeys = in.keys();
                                lookX += in.dx();
                                lookY += in.dy();
                                if (in.hotbar() >= 0) pendingHotbar = in.hotbar();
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

    private void releaseController(Session sess) {
        synchronized (controlLock) {
            if (controller == sess) {
                controller = null;
                synchronized (inputLock) {
                    inputKeys = 0; lookX = 0; lookY = 0; pendingHotbar = -1;
                }
            }
        }
    }

    private void cleanup(Session sess) {
        if (!sess.closed.compareAndSet(false, true)) return;
        sessions.remove(sess);
        sess.preview = false;
        releaseController(sess);
        updatePreviewWanted();
        try { sess.socket.close(); } catch (IOException ignored) {}
    }

    private void updatePreviewWanted() {
        for (Session s : sessions) {
            if (s.preview && !s.closed.get()) {
                previewWanted = true;
                return;
            }
        }
        previewWanted = false;
        frameBusy.set(false);
    }

    // ------------------------------------------------------------ предпросмотр

    /** Вызывается в конце кадра на потоке отрисовки. */
    public void onFrameEnd() {
        if (!previewWanted || !running) return;
        int fps = MultiInstanceManager.previewFps();
        if (fps < 1) fps = 1;
        long interval = Math.max(40L, 1000L / fps);
        long now = System.currentTimeMillis();
        if (now - lastCaptureMs < interval) return;
        if (!frameBusy.compareAndSet(false, true)) return;
        lastCaptureMs = now;
        try {
            Compat.screenshot(mc, img -> {
                MultiImages.Snapshot snap = null;
                try {
                    snap = MultiImages.snapshotScaled(img, MultiImages.MAX_W, MultiImages.MAX_H);
                } catch (Throwable t) {
                    LOG.warn("preview snapshot failed", t);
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

    // ------------------------------------------------------------ управление

    public boolean hasController() {
        Session c = controller;
        return c != null && !c.closed.get();
    }

    public String controllerName() {
        Session c = controller;
        return c == null ? "" : c.displayName();
    }

    public String controllerId() {
        Session c = controller;
        return c == null ? "" : c.peerId;
    }

    public int remoteKeys() {
        synchronized (inputLock) { return inputKeys; }
    }

    public double takeLookX() {
        synchronized (inputLock) { double v = lookX; lookX = 0; return v; }
    }

    public double takeLookY() {
        synchronized (inputLock) { double v = lookY; lookY = 0; return v; }
    }

    public int takeHotbar() {
        synchronized (inputLock) { int v = pendingHotbar; pendingHotbar = -1; return v; }
    }

    public void clearInput() {
        synchronized (inputLock) {
            inputKeys = 0; lookX = 0; lookY = 0; pendingHotbar = -1;
        }
    }

    public void stop() {
        running = false;
        previewWanted = false;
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

        String displayName() {
            String name = peerAccount.isEmpty() ? peerInstance : peerAccount;
            if (!peerAccount.isEmpty() && !peerInstance.isEmpty()) name = peerAccount + " (" + peerInstance + ")";
            if (name.isEmpty()) name = "инстанс";
            return name;
        }
    }
}
