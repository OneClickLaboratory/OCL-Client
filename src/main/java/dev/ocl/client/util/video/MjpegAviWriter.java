package dev.ocl.client.util.video;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Минимальный писатель AVI с видео Motion-JPEG (без внешних программ). Размеры в заголовках дописываются при close().
 * Ограничение формата AVI 1.0 — около 2 ГБ на файл, поэтому {@link #size()} нужно проверять и открывать следующую часть.
 */
public final class MjpegAviWriter implements Closeable {
    private final RandomAccessFile f;
    private final int fps;
    private final long moviListPos;      // позиция заголовка LIST 'movi'
    private final long moviFourccPos;    // позиция слова 'movi' (от неё считаются смещения в idx1)
    private final long avihFramesPos, strhLengthPos, riffSizePos;
    private final List<int[]> index = new ArrayList<>(); // {смещение, размер}
    private int frames;
    private boolean closed;

    public MjpegAviWriter(File file, int width, int height, int fps) throws IOException {
        this.fps = fps;
        this.f = new RandomAccessFile(file, "rw");
        f.setLength(0);

        ByteBuffer b = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        b.put(tag("RIFF"));
        riffSizePos = b.position();
        b.putInt(0);
        b.put(tag("AVI "));

        // LIST hdrl
        b.put(tag("LIST"));
        int hdrlSizePos = b.position();
        b.putInt(0);
        int hdrlStart = b.position();
        b.put(tag("hdrl"));

        // avih (56 байт)
        b.put(tag("avih"));
        b.putInt(56);
        b.putInt(1_000_000 / fps);   // микросекунд на кадр
        b.putInt(0);                  // max bytes/sec
        b.putInt(0);                  // padding
        b.putInt(0x10);               // AVIF_HASINDEX
        avihFramesPos = b.position();
        b.putInt(0);                  // всего кадров (дописывается)
        b.putInt(0);                  // initial frames
        b.putInt(1);                  // потоков
        b.putInt(width * height * 3); // suggested buffer
        b.putInt(width);
        b.putInt(height);
        b.putInt(0); b.putInt(0); b.putInt(0); b.putInt(0);

        // LIST strl
        b.put(tag("LIST"));
        int strlSizePos = b.position();
        b.putInt(0);
        int strlStart = b.position();
        b.put(tag("strl"));

        // strh (56 байт)
        b.put(tag("strh"));
        b.putInt(56);
        b.put(tag("vids"));
        b.put(tag("MJPG"));
        b.putInt(0);                  // flags
        b.putShort((short) 0);        // priority
        b.putShort((short) 0);        // language
        b.putInt(0);                  // initial frames
        b.putInt(1);                  // scale
        b.putInt(fps);                // rate
        b.putInt(0);                  // start
        strhLengthPos = b.position();
        b.putInt(0);                  // длина в кадрах (дописывается)
        b.putInt(width * height * 3); // suggested buffer
        b.putInt(-1);                 // quality
        b.putInt(0);                  // sample size
        b.putShort((short) 0); b.putShort((short) 0);
        b.putShort((short) width); b.putShort((short) height);

        // strf: BITMAPINFOHEADER (40 байт)
        b.put(tag("strf"));
        b.putInt(40);
        b.putInt(40);
        b.putInt(width);
        b.putInt(height);
        b.putShort((short) 1);
        b.putShort((short) 24);
        b.put(tag("MJPG"));
        b.putInt(width * height * 3);
        b.putInt(0); b.putInt(0); b.putInt(0); b.putInt(0);

        int strlEnd = b.position();
        b.putInt(strlSizePos, strlEnd - strlStart);
        int hdrlEnd = b.position();
        b.putInt(hdrlSizePos, hdrlEnd - hdrlStart);

        // LIST movi
        b.put(tag("LIST"));
        int moviSizePos = b.position();
        b.putInt(0);
        int moviFourcc = b.position();
        b.put(tag("movi"));

        moviListPos = moviSizePos;
        moviFourccPos = moviFourcc;
        f.write(b.array(), 0, b.position());
    }

    private static byte[] tag(String s) { return s.getBytes(java.nio.charset.StandardCharsets.US_ASCII); }

    /** Текущий размер файла. */
    public long size() throws IOException { return f.getFilePointer(); }

    public int frames() { return frames; }

    /** Добавляет JPEG-кадр {@code repeat} раз подряд. */
    public void writeFrame(byte[] jpeg, int repeat) throws IOException {
        int padded = jpeg.length + (jpeg.length & 1);
        ByteBuffer h = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        h.put(tag("00dc"));
        h.putInt(jpeg.length);
        for (int i = 0; i < repeat; i++) {
            long pos = f.getFilePointer();
            f.write(h.array());
            f.write(jpeg);
            if (padded != jpeg.length) f.write(0);
            index.add(new int[]{(int) (pos - moviFourccPos), jpeg.length});
            frames++;
        }
    }

    @Override
    public void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            long moviEnd = f.getFilePointer();
            // idx1
            ByteBuffer idx = ByteBuffer.allocate(8 + index.size() * 16).order(ByteOrder.LITTLE_ENDIAN);
            idx.put(tag("idx1"));
            idx.putInt(index.size() * 16);
            for (int[] e : index) {
                idx.put(tag("00dc"));
                idx.putInt(0x10); // AVIIF_KEYFRAME
                idx.putInt(e[0]);
                idx.putInt(e[1]);
            }
            f.write(idx.array());
            long end = f.getFilePointer();

            patch(riffSizePos, (int) (end - 8));
            patch(moviListPos, (int) (moviEnd - moviListPos - 4));
            patch(avihFramesPos, frames);
            patch(strhLengthPos, frames);
        } finally {
            f.close();
        }
    }

    private void patch(long pos, int value) throws IOException {
        f.seek(pos);
        ByteBuffer b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(value);
        f.write(b.array());
    }

    public int fps() { return fps; }
}
