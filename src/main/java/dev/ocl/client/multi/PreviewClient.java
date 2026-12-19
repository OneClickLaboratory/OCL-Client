package dev.ocl.client.multi;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Клиент предпросмотра: получает JPEG-кадры от целевого инстанса и декодирует их в фоне. */
public final class PreviewClient {
    public record Frame(int width, int height, int[] abgr) {}

    private final String targetId;
    private final Socket socket;
    private final DataOutputStream out;
    private final AtomicReference<Frame> latest = new AtomicReference<>();
    private final AtomicBoolean decoding = new AtomicBoolean();
    private final ExecutorService decoder;
    private volatile boolean closed;
    private volatile int reqW, reqH, reqFps;

    public PreviewClient(String targetId, int port, String selfId, String selfAccount, String selfInstance,
                         int maxW, int maxH, int fps) throws IOException {
        this.targetId = targetId;
        this.socket = new Socket();
        this.socket.connect(new InetSocketAddress("127.0.0.1", port), 1200);
        this.socket.setTcpNoDelay(true);
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        MultiProtocol.write(out, MultiProtocol.MSG_HELLO, MultiProtocol.helloPayload(selfId, selfAccount, selfInstance));
        this.decoder = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ocl-preview-decode-" + targetId);
            t.setDaemon(true);
            return t;
        });
        request(maxW, maxH, fps);
        Thread reader = new Thread(this::readLoop, "ocl-preview-reader-" + targetId);
        reader.setDaemon(true);
        reader.start();
    }

    /** Изменить параметры запроса (разрешение/частоту). Потокобезопасно. */
    public synchronized void request(int maxW, int maxH, int fps) {
        if (closed) return;
        if (reqW == maxW && reqH == maxH && reqFps == fps) return;
        reqW = maxW;
        reqH = maxH;
        reqFps = fps;
        try {
            MultiProtocol.write(out, MultiProtocol.MSG_PREVIEW_REQ, MultiProtocol.previewReqPayload(maxW, maxH, fps));
        } catch (IOException e) {
            close();
        }
    }

    private void readLoop() {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
            while (!closed) {
                MultiProtocol.Frame f = MultiProtocol.read(in);
                if (f == null) break;
                if (f.type() != MultiProtocol.MSG_PREVIEW_FRAME) continue;
                MultiProtocol.Shot shot = MultiProtocol.readShot(f.payload());
                if (shot == null) continue;
                if (!decoding.compareAndSet(false, true)) continue; // не копим кадры: пока декодируем — пропускаем
                try {
                    decoder.submit(() -> {
                        try {
                            MultiImages.Decoded d = MultiImages.decodeJpeg(shot.jpeg(), shot.width(), shot.height());
                            if (d != null && !closed) latest.set(new Frame(d.width(), d.height(), d.abgr()));
                        } finally {
                            decoding.set(false);
                        }
                    });
                } catch (Throwable t) {
                    decoding.set(false);
                }
            }
        } catch (IOException ignored) {
        } finally {
            close();
        }
    }

    /** Забрать самый свежий декодированный кадр (или null). Вызывать на потоке отрисовки. */
    public Frame poll() {
        return latest.getAndSet(null);
    }

    public boolean isClosed() { return closed; }

    public synchronized void close() {
        if (closed) return;
        closed = true;
        try { socket.close(); } catch (IOException ignored) {}
        decoder.shutdownNow();
    }
}
