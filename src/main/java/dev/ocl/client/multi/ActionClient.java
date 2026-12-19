package dev.ocl.client.multi;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Потоковый канал к выбранному инстансу: передаёт бинды Биндера и разовые клики ЛКМ/ПКМ.
 * Соединение живёт, пока инстанс выбран.
 */
public final class ActionClient {
    private final String targetId;
    private final Socket socket;
    private final DataOutputStream out;
    private final AtomicBoolean closed = new AtomicBoolean();

    public ActionClient(String targetId, int port, String selfId, String selfAccount, String selfInstance) throws IOException {
        this.targetId = targetId;
        this.socket = new Socket();
        try {
            this.socket.connect(new InetSocketAddress("127.0.0.1", port), 1500);
            this.socket.setTcpNoDelay(true);
            this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            MultiProtocol.write(out, MultiProtocol.MSG_HELLO,
                    MultiProtocol.helloPayload(selfId, selfAccount, selfInstance));
        } catch (IOException e) {
            try { socket.close(); } catch (IOException ignored) {}
            throw e;
        }
        Thread reader = new Thread(this::readLoop, "ocl-action-reader-" + targetId);
        reader.setDaemon(true);
        reader.start();
    }

    public String targetId() { return targetId; }

    public boolean isClosed() { return closed.get() || socket.isClosed(); }

    private void readLoop() {
        try (InputStream in = socket.getInputStream()) {
            byte[] buf = new byte[64];
            // Ответов нет — читаем, чтобы заметить закрытие соединения со стороны цели.
            while (!closed.get() && in.read(buf) >= 0) { }
        } catch (IOException ignored) {
        } finally {
            closeInternal();
        }
    }

    public synchronized void sendBind(String type, String value) {
        if (isClosed() || value == null || value.isBlank()) return;
        send(MultiProtocol.MSG_ACTION_BIND, MultiProtocol.actionBindPayload(type, value));
    }

    /** Отправить разовый клик: MultiProtocol.CLICK_LEFT или CLICK_RIGHT. */
    public synchronized void sendClick(int mask) {
        if (isClosed() || (mask & (MultiProtocol.CLICK_LEFT | MultiProtocol.CLICK_RIGHT)) == 0) return;
        send(MultiProtocol.MSG_ACTION_CLICK, MultiProtocol.actionClickPayload(mask));
    }

    private void send(int type, byte[] payload) {
        try {
            MultiProtocol.write(out, type, payload);
        } catch (IOException e) {
            closeInternal();
        }
    }

    private void closeInternal() {
        if (closed.getAndSet(true)) return;
        try { socket.close(); } catch (IOException ignored) {}
    }

    public void close() {
        closeInternal();
    }
}
