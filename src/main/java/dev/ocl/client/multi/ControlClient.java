package dev.ocl.client.multi;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;

/** Канал удалённого управления: CONTROL_START → ACCEPT/DENY, затем поток INPUT. */
public final class ControlClient {
    public interface Listener {
        void onAccepted();
        void onDenied(String by);
        void onClosed(String reason);
    }

    private final String targetId;
    private final String targetLabel;
    private final Socket socket;
    private final DataOutputStream out;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile boolean accepted;
    private volatile boolean denied;
    private volatile boolean intentional;

    public ControlClient(String targetId, String targetLabel, int port,
                         String selfId, String selfAccount, String selfInstance) throws IOException {
        this.targetId = targetId;
        this.targetLabel = targetLabel;
        this.socket = new Socket();
        this.socket.connect(new InetSocketAddress("127.0.0.1", port), 1500);
        this.socket.setTcpNoDelay(true);
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        MultiProtocol.write(out, MultiProtocol.MSG_HELLO, MultiProtocol.helloPayload(selfId, selfAccount, selfInstance));
        MultiProtocol.write(out, MultiProtocol.MSG_CONTROL_START, null);
    }

    /** Запуск читающего потока (вызывать после того, как менеджер сохранил ссылку на клиент). */
    public void start(Listener listener) {
        Thread reader = new Thread(() -> readLoop(listener), "ocl-control-" + targetId);
        reader.setDaemon(true);
        reader.start();
    }

    public String targetId() { return targetId; }
    public String targetLabel() { return targetLabel; }
    public boolean isClosed() { return closed.get(); }

    private void readLoop(Listener listener) {
        String reason = "соединение потеряно";
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
            while (!closed.get()) {
                MultiProtocol.Frame f = MultiProtocol.read(in);
                if (f == null) break;
                if (f.type() == MultiProtocol.MSG_CONTROL_ACCEPT) {
                    accepted = true;
                    listener.onAccepted();
                } else if (f.type() == MultiProtocol.MSG_CONTROL_DENY) {
                    denied = true;
                    reason = MultiProtocol.readName(f.payload());
                    listener.onDenied(reason);
                    break;
                }
            }
        } catch (IOException ignored) {
        } finally {
            boolean wasClosed = closed.getAndSet(true);
            try { socket.close(); } catch (IOException ignored) {}
            if (!intentional && !denied && !wasClosed) {
                listener.onClosed("связь с инстансом потеряна");
            }
        }
    }

    public void sendInput(int keys, float dx, float dy, int hotbar) {
        if (closed.get() || !accepted) return;
        try {
            MultiProtocol.write(out, MultiProtocol.MSG_INPUT, MultiProtocol.inputPayload(keys, dx, dy, hotbar));
        } catch (IOException e) {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    public void close() {
        intentional = true;
        if (closed.getAndSet(true)) return;
        try {
            if (accepted) MultiProtocol.write(out, MultiProtocol.MSG_CONTROL_STOP, null);
        } catch (IOException ignored) {}
        try { socket.close(); } catch (IOException ignored) {}
    }
}
