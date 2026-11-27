package dev.ocl.client.util.video;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Встроенная запись без ffmpeg: Motion-JPEG в AVI. Кадры сжимаются параллельно на нескольких ядрах
 * (порядок кадров сохраняется), файл сам делится на части около 1,8 ГБ.
 * Кадр уже приходит нужного размера (уменьшением занимается {@link Recorder}).
 */
public final class MjpegSink implements VideoSink {
    private static final long PART_LIMIT = 1_800_000_000L;

    private static final class Enc {
        final BufferedImage image;
        final ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        final ImageWriteParam param;
        final ByteArrayOutputStream buf = new ByteArrayOutputStream(1 << 18);

        Enc(int w, int h, float quality) {
            image = new BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR);
            param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
        }

        byte[] encode(byte[] bgr) throws IOException {
            System.arraycopy(bgr, 0, ((DataBufferByte) image.getRaster().getDataBuffer()).getData(), 0, bgr.length);
            buf.reset();
            try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(buf)) {
                writer.setOutput(out);
                writer.write(null, new IIOImage(image, null, null), param);
            }
            return buf.toByteArray();
        }
    }

    private record Pending(Future<byte[]> jpeg, int repeat) {}

    private final File base;
    private final int fps, w, h;
    private final float quality;
    private final ExecutorService pool;
    private final int threads;
    private final ThreadLocal<Enc> enc;
    private final List<Enc> encoders = new ArrayList<>();
    private final BlockingQueue<byte[]> bgrFree;
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();

    private MjpegAviWriter avi;
    private int part = 1;
    private long closedBytes;

    /** @param base файл первой части (…avi); следующие части получают суффикс _part2, _part3… */
    public MjpegSink(File base, int w, int h, int fps, float quality) throws IOException {
        this.base = base;
        this.w = w & ~1;
        this.h = h & ~1;
        this.fps = fps;
        this.quality = quality;
        this.threads = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));
        this.bgrFree = new ArrayBlockingQueue<>(threads * 2 + 2);
        AtomicNames names = new AtomicNames();
        this.pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "OCL-Replay-Jpeg-" + names.next());
            t.setDaemon(true);
            return t;
        });
        this.enc = ThreadLocal.withInitial(() -> {
            Enc e = new Enc(this.w, this.h, this.quality);
            synchronized (encoders) { encoders.add(e); }
            return e;
        });
        this.avi = new MjpegAviWriter(base, this.w, this.h, fps);
    }

    private static final class AtomicNames {
        private int n;
        synchronized int next() { return ++n; }
    }

    /** RGBA (снизу вверх) → BGR (сверху вниз). */
    static void convert(byte[] rgba, int w, int h, byte[] bgr) {
        int o = 0;
        for (int y = 0; y < h; y++) {
            int s = (h - 1 - y) * w * 4;
            for (int x = 0; x < w; x++, s += 4) {
                bgr[o++] = rgba[s + 2];
                bgr[o++] = rgba[s + 1];
                bgr[o++] = rgba[s];
            }
        }
    }

    @Override
    public void accept(byte[] rgba, int repeat) throws IOException {
        byte[] bgr = bgrFree.poll();
        if (bgr == null) bgr = new byte[w * h * 3];
        convert(rgba, w, h, bgr);
        final byte[] fb = bgr;
        pending.add(new Pending(pool.submit(() -> {
            try {
                return enc.get().encode(fb);
            } finally {
                bgrFree.offer(fb);
            }
        }), repeat));
        while (pending.size() > threads * 2) writeHead();
    }

    private void writeHead() throws IOException {
        Pending p = pending.poll();
        if (p == null) return;
        byte[] jpeg;
        try {
            jpeg = p.jpeg.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("прервано");
        } catch (ExecutionException e) {
            throw new IOException("не удалось сжать кадр: " + e.getCause());
        }
        if (avi.size() + (long) jpeg.length * p.repeat > PART_LIMIT) nextPart();
        avi.writeFrame(jpeg, p.repeat);
    }

    private void nextPart() throws IOException {
        closedBytes += avi.size();
        avi.close();
        part++;
        String n = base.getName();
        int dot = n.lastIndexOf('.');
        String stem = dot < 0 ? n : n.substring(0, dot);
        String ext = dot < 0 ? "" : n.substring(dot);
        avi = new MjpegAviWriter(new File(base.getParentFile(), stem + "_part" + part + ext), w, h, fps);
    }

    @Override
    public void close() throws IOException {
        try {
            while (!pending.isEmpty()) writeHead();
        } finally {
            pool.shutdown();
            try {
                avi.close();
            } finally {
                synchronized (encoders) { for (Enc e : encoders) e.writer.dispose(); }
            }
        }
    }

    @Override
    public long bytesWritten() {
        try { return closedBytes + avi.size(); } catch (IOException e) { return closedBytes; }
    }

    @Override public String fileName() { return base.getName(); }

    public float quality() { return quality; }
}
