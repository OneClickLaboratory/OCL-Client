package dev.ocl.client.util;

import com.google.gson.JsonObject;

import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Минимальный клиент Discord Rich Presence по локальному IPC (без внешних библиотек).
 * Windows: именованный канал \\.\pipe\discord-ipc-N, Linux/macOS: unix-сокет discord-ipc-N.
 * Все методы блокирующие — вызывать из отдельного потока.
 */
public final class DiscordIpc implements Closeable {
    private InputStream in;
    private OutputStream out;
    private Closeable handle;

    public boolean connected() { return handle != null; }

    public boolean connect(String clientId) {
        close();
        boolean win = System.getProperty("os.name", "").toLowerCase().contains("win");
        for (int i = 0; i < 10 && handle == null; i++) {
            try {
                if (win) openWindows(i); else openUnix(i);
            } catch (Throwable ignored) {
                handle = null;
            }
        }
        if (handle == null) return false;
        try {
            JsonObject hs = new JsonObject();
            hs.addProperty("v", 1);
            hs.addProperty("client_id", clientId);
            send(0, hs.toString());
            readFrame(); // READY
            return true;
        } catch (Throwable t) {
            close();
            return false;
        }
    }

    private void openWindows(int i) throws Exception {
        RandomAccessFile f = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
        handle = f;
        in = new InputStream() {
            @Override public int read() throws java.io.IOException { return f.read(); }
            @Override public int read(byte[] b, int off, int len) throws java.io.IOException { return f.read(b, off, len); }
        };
        out = new OutputStream() {
            @Override public void write(int b) throws java.io.IOException { f.write(b); }
            @Override public void write(byte[] b, int off, int len) throws java.io.IOException { f.write(b, off, len); }
        };
    }

    private void openUnix(int i) throws Exception {
        String[] bases = {System.getenv("XDG_RUNTIME_DIR"), System.getenv("TMPDIR"), System.getenv("TMP"), System.getenv("TEMP"), "/tmp"};
        String[] subs = {"", "app/com.discordapp.Discord/", "snap.discord/", "snap.discord-canary/"};
        for (String b : bases) {
            if (b == null || b.isEmpty()) continue;
            for (String s : subs) {
                Path p = Path.of(b, s + "discord-ipc-" + i);
                if (!Files.exists(p)) continue;
                try {
                    SocketChannel ch = SocketChannel.open(UnixDomainSocketAddress.of(p));
                    handle = ch;
                    in = Channels.newInputStream(ch);
                    out = Channels.newOutputStream(ch);
                    return;
                } catch (Throwable ignored) {}
            }
        }
    }

    private void send(int op, String json) throws java.io.IOException {
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(8 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(op).putInt(data.length).put(data);
        out.write(buf.array());
        out.flush();
    }

    private String readFrame() throws java.io.IOException {
        byte[] head = in.readNBytes(8);
        if (head.length < 8) throw new java.io.IOException("closed");
        ByteBuffer hb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        int op = hb.getInt();
        int len = hb.getInt();
        if (len < 0 || len > 1 << 20) throw new java.io.IOException("bad frame");
        byte[] body = in.readNBytes(len);
        String s = new String(body, StandardCharsets.UTF_8);
        if (op == 3) { // PING -> PONG
            send(4, s);
            return readFrame();
        }
        if (op == 2) throw new java.io.IOException("closed by discord");
        return s;
    }

    /** Отправляет статус; activity == null очищает его. Бросает исключение при обрыве связи. */
    public void setActivity(JsonObject activity) throws java.io.IOException {
        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        if (activity != null) args.add("activity", activity);
        JsonObject cmd = new JsonObject();
        cmd.addProperty("cmd", "SET_ACTIVITY");
        cmd.add("args", args);
        cmd.addProperty("nonce", UUID.randomUUID().toString());
        send(1, cmd.toString());
        readFrame();
    }

    @Override
    public void close() {
        try {
            if (handle != null) {
                try { send(2, "{}"); } catch (Throwable ignored) {}
                handle.close();
            }
        } catch (Throwable ignored) {}
        handle = null;
        in = null;
        out = null;
    }
}
