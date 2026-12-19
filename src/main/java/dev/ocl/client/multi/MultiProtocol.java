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
    public static final int MSG_CONTROL_START = 5;
    public static final int MSG_CONTROL_ACCEPT = 6;
    public static final int MSG_CONTROL_DENY = 7;
    public static final int MSG_CONTROL_STOP = 8;
    public static final int MSG_INPUT = 9;
    public static final int MSG_DISCONNECT = 10;

    public static final int MAX_FRAME = 4 * 1024 * 1024;

    public static final int K_FORWARD = 1;
    public static final int K_BACK = 2;
    public static final int K_LEFT = 4;
    public static final int K_RIGHT = 8;
    public static final int K_JUMP = 16;
    public static final int K_SNEAK = 32;
    public static final int K_SPRINT = 64;
    public static final int K_ATTACK = 128;
    public static final int K_USE = 256;

    public record Frame(int type, byte[] payload) {}
    public record Hello(String id, String account, String instance) {}
    public record Input(int keys, float dx, float dy, int hotbar) {}
    public record Shot(int width, int height, byte[] jpeg) {}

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

    public static byte[] namePayload(String value) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeUTF(value == null ? "" : value);
            return bos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    public static String readName(byte[] payload) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            return in.readUTF();
        } catch (IOException e) {
            return "";
        }
    }

    public static byte[] inputPayload(int keys, float dx, float dy, int hotbar) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(16);
            DataOutputStream out = new DataOutputStream(bos);
            out.writeInt(keys);
            out.writeFloat(dx);
            out.writeFloat(dy);
            out.writeInt(hotbar);
            return bos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    public static Input readInput(byte[] payload) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            return new Input(in.readInt(), in.readFloat(), in.readFloat(), in.readInt());
        } catch (IOException e) {
            return new Input(0, 0f, 0f, -1);
        }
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
