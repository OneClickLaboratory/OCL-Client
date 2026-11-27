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

/** Встроенная запись без ffmpeg: Motion-JPEG в AVI. Файл сам делится на части около 1,8 ГБ. */
public final class MjpegSink implements VideoSink {
    private static final long PART_LIMIT = 1_800_000_000L;

    private final File base;
    private final int fps, srcW, srcH, outW, outH;
    private final float quality;
    private final byte[] bgr;
    private final int[] xMap;
    private final ImageWriter writer;
    private final ImageWriteParam param;
    private final BufferedImage image;
    private final ByteArrayOutputStream jpegBuf = new ByteArrayOutputStream(1 << 20);

    private MjpegAviWriter avi;
    private int part = 1;
    private long closedBytes;

    /** @param base файл первой части (…avi); следующие части получают суффикс _part2, _part3… */
    public MjpegSink(File base, int srcW, int srcH, double scale, int fps, float quality) throws IOException {
        this.base = base;
        this.srcW = srcW;
        this.srcH = srcH;
        this.fps = fps;
        this.quality = quality;
        this.outW = even((int) Math.round(srcW * scale));
        this.outH = even((int) Math.round(srcH * scale));
        this.bgr = new byte[outW * outH * 3];
        this.xMap = new int[outW];
        for (int x = 0; x < outW; x++) xMap[x] = Math.min(srcW - 1, (int) ((long) x * srcW / outW));

        this.image = new BufferedImage(outW, outH, BufferedImage.TYPE_3BYTE_BGR);
        this.writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        this.param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
        this.avi = new MjpegAviWriter(base, outW, outH, fps);
    }

    private static int even(int v) { return Math.max(2, v & ~1); }

    /** RGBA (снизу вверх) → BGR (сверху вниз) с выбором ближайшего пикселя при уменьшении. */
    static void convert(byte[] rgba, int srcW, int srcH, byte[] bgr, int outW, int outH, int[] xMap) {
        int o = 0;
        for (int y = 0; y < outH; y++) {
            int sy = Math.min(srcH - 1, (int) ((long) y * srcH / outH));
            int rowStart = (srcH - 1 - sy) * srcW * 4; // переворот по вертикали
            for (int x = 0; x < outW; x++) {
                int s = rowStart + xMap[x] * 4;
                bgr[o++] = rgba[s + 2];
                bgr[o++] = rgba[s + 1];
                bgr[o++] = rgba[s];
            }
        }
    }

    /** Публичный помощник для тестов и повторного использования. */
    static int[] identityMap(int w) {
        int[] m = new int[w];
        for (int i = 0; i < w; i++) m[i] = i;
        return m;
    }

    @Override
    public void accept(byte[] rgba, int repeat) throws IOException {
        convert(rgba, srcW, srcH, bgr, outW, outH, xMap);
        System.arraycopy(bgr, 0, ((DataBufferByte) image.getRaster().getDataBuffer()).getData(), 0, bgr.length);
        jpegBuf.reset();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(jpegBuf)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        }
        byte[] jpeg = jpegBuf.toByteArray();
        if (avi.size() + (long) jpeg.length * repeat > PART_LIMIT) nextPart();
        avi.writeFrame(jpeg, repeat);
    }

    private void nextPart() throws IOException {
        closedBytes += avi.size();
        avi.close();
        part++;
        String n = base.getName();
        int dot = n.lastIndexOf('.');
        String stem = dot < 0 ? n : n.substring(0, dot);
        String ext = dot < 0 ? "" : n.substring(dot);
        avi = new MjpegAviWriter(new File(base.getParentFile(), stem + "_part" + part + ext), outW, outH, fps);
    }

    @Override
    public void close() throws IOException {
        try {
            avi.close();
        } finally {
            writer.dispose();
        }
    }

    @Override
    public long bytesWritten() {
        try { return closedBytes + avi.size(); } catch (IOException e) { return closedBytes; }
    }

    @Override public String fileName() { return base.getName(); }

    public float quality() { return quality; }
}
