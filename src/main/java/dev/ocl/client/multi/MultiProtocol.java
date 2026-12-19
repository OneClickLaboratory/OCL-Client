package dev.ocl.client.multi;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;

/** Протокол между инстансами: [длина int][тип byte][payload]. Всё по localhost. */
public final class MultiProtocol {
    public static final int MSG_HELLO = 1;
    public static final int MSG_PREVIEW_REQ = 2;
    public static final int MSG_PREVIEW_STOP = 3;
    public static final int MSG_PREVIEW_FRAME = 4;
    public static final int MSG_DISCONNECT = 10;
    /** Бинд Биндера для выбранного инстанса. */
    public static final int MSG_ACTION_BIND = 11;
    /** Клик ЛКМ/ПКМ (разовое нажатие) для выбранного инстанса. */
    public static final int MSG_ACTION_CLICK = 12;

    public static final int MAX_FRAME = 4 * 1024 * 1024;

    public static final int CLICK_LEFT = 1;
    public static final int CLICK_RIGHT = 2;

    public record Frame(int type, byte[] payload) {}
    public record Hello(String id, String account, String instance) {}
    public record Shot(int width, int height, byte[] jpeg) {}
    /** Параметры запроса предпросмотра: максимальный размер кадра и частота. */
    public record PreviewReq(int width, int height, int fps) {}
    /** Бинд для удалённого выполнения: тип (command/item/function) и значение. */
    public record BindAction(String type, String value) {}

    private MultiProtocol() {}

    public static void write(DataOutputStream out, int type, byte[] payload) throws IOException {
        if (payload == null) payload = new byte[0];
        synchronized (out) {
            out.writeInt(payload.length + 1);
            out.writeByte(type);
            out.write(payload);
            out.flush();
        }
    }

    /** null — соединение закрыто. */
    public static Frame read(DataInputStream in) throws IOException {
        int len;
        try {
            len = in.readInt();
        } catch (EOFException e) {
            return null;
        }
        if (len < 1 || len > MAX_FRAME) return null;
        int type = in.readUnsignedByte();
        byte[] payload = new byte[len - 1];
        in.readFully(payload);
        return new Frame(type, payload);
    }

    public static byte[] helloPayload(String id, String account, String instance) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeUTF(id == null ? "" : id);
            out.writeUTF(account == null ? "" : account);
            out.writeUTF(instance == null ? "" : instance);
            return bos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    public static Hello readHello(byte[] payload) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            return new Hello(in.readUTF(), in.readUTF(), in.readUTF());
        } catch (IOException e) {
            return new Hello("", "", "");
        }
    }

    /** Запрос предпросмотра с параметрами (12 байт: width, height, fps). */
    public static byte[] previewReqPayload(int width, int height, int fps) {
        byte[] out = new byte[12];
        putInt(out, 0, width);
        putInt(out, 4, height);
        putInt(out, 8, fps);
        return out;
    }

    public static PreviewReq readPreviewReq(byte[] payload, int defW, int defH, int defFps) {
        if (payload == null || payload.length < 12) return new PreviewReq(defW, defH, defFps);
        int w = getInt(payload, 0), h = getInt(payload, 4), fps = getInt(payload, 8);
        if (w <= 0 || h <= 0) { w = defW; h = defH; }
        if (fps <= 0) fps = defFps;
        return new PreviewReq(w, h, fps);
    }

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8);
        b[off + 3] = (byte) v;
    }

    private static int getInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16) | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    public static byte[] actionBindPayload(String type, String value) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeUTF(type == null ? "" : type);
            out.writeUTF(value == null ? "" : value);
            return bos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    public static BindAction readActionBind(byte[] payload) {
        if (payload == null || payload.length == 0) return null;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            return new BindAction(in.readUTF(), in.readUTF());
        } catch (IOException e) {
            return null;
        }
    }

    public static byte[] actionClickPayload(int mask) {
        byte[] out = new byte[4];
        putInt(out, 0, mask);
        return out;
    }

    public static int readActionClick(byte[] payload) {
        if (payload == null || payload.length < 4) return 0;
        return getInt(payload, 0);
    }

    public static byte[] shotPayload(int width, int height, byte[] jpeg) {
        byte[] out = new byte[8 + jpeg.length];
        out[0] = (byte) (width >>> 24); out[1] = (byte) (width >>> 16); out[2] = (byte) (width >>> 8); out[3] = (byte) width;
        out[4] = (byte) (height >>> 24); out[5] = (byte) (height >>> 16); out[6] = (byte) (height >>> 8); out[7] = (byte) height;
        System.arraycopy(jpeg, 0, out, 8, jpeg.length);
        return out;
    }

    public static Shot readShot(byte[] payload) {
        if (payload == null || payload.length < 9) return null;
        int w = ((payload[0] & 0xFF) << 24) | ((payload[1] & 0xFF) << 16) | ((payload[2] & 0xFF) << 8) | (payload[3] & 0xFF);
        int h = ((payload[4] & 0xFF) << 24) | ((payload[5] & 0xFF) << 16) | ((payload[6] & 0xFF) << 8) | (payload[7] & 0xFF);
        if (w <= 0 || h <= 0 || w > 4096 || h > 4096) return null;
        byte[] jpeg = new byte[payload.length - 8];
        System.arraycopy(payload, 8, jpeg, 0, jpeg.length);
        return new Shot(w, h, jpeg);
    }
}
