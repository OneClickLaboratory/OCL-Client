package dev.ocl.client.multi;

import dev.ocl.client.mixin.extra.NativeImageAccessor;
import net.minecraft.client.texture.NativeImage;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.IntBuffer;
import java.util.Iterator;

/** Сжатие/декодирование кадров предпросмотра (JPEG) и быстрый доступ к пикселям NativeImage. */
public final class MultiImages {
    public static final int MAX_W = 854;
    public static final int MAX_H = 480;
    private static final float JPEG_QUALITY = 0.68f;
    private static final ThreadLocal<ImageWriter> JPEG_WRITER = ThreadLocal.withInitial(() -> {
        Iterator<ImageWriter> it = ImageIO.getImageWritersByFormatName("jpg");
        return it.hasNext() ? it.next() : null;
    });

    static {
        try { ImageIO.setUseCache(false); } catch (Throwable ignored) {}
    }

    private MultiImages() {}

    /** Снимок в формате ARGB (как у BufferedImage.getRGB). */
    public record Snapshot(int width, int height, int[] argb) {}
    /** Декодированный кадр сразу в формате памяти NativeImage (ABGR int). */
    public record Decoded(int width, int height, int[] abgr) {}

    private static long pointer(NativeImage img) {
        try {
            return ((NativeImageAccessor) (Object) img).ocl$pointer();
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static int abgrToArgb(int abgr) {
        return (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >>> 16) & 0xFF);
    }

    private static int argbToAbgr(int argb) {
        return (argb & 0xFF00FF00) | ((argb & 0xFF) << 16) | ((argb >>> 16) & 0xFF);
    }

    /** Снимок NativeImage, уменьшенный до maxW×maxH (пропорции сохраняются). Вызывать синхронно внутри колбэка скриншота. */
    public static Snapshot snapshotScaled(NativeImage img, int maxW, int maxH) {
        if (img == null) return null;
        int sw = img.getWidth(), sh = img.getHeight();
        if (sw <= 0 || sh <= 0) return null;
        double ratio = Math.min(1.0, Math.min(maxW / (double) sw, maxH / (double) sh));
        int tw = Math.max(1, Math.min(sw, (int) Math.round(sw * ratio)));
        int th = Math.max(1, Math.min(sh, (int) Math.round(sh * ratio)));
        int[] out = new int[tw * th];
        int[] sx = new int[tw];
        for (int x = 0; x < tw; x++) sx[x] = Math.min(sw - 1, (int) ((x + 0.5) * sw / tw));
        long ptr = pointer(img);
        if (ptr != 0L) {
            for (int y = 0; y < th; y++) {
                int sy = Math.min(sh - 1, (int) ((y + 0.5) * sh / th));
                long rowAddr = ptr + (long) sy * sw * 4L;
                int row = y * tw;
                for (int x = 0; x < tw; x++) {
                    out[row + x] = abgrToArgb(MemoryUtil.memGetInt(rowAddr + (long) sx[x] * 4L));
                }
            }
        } else {
            for (int y = 0; y < th; y++) {
                int sy = Math.min(sh - 1, (int) ((y + 0.5) * sh / th));
                int row = y * tw;
                for (int x = 0; x < tw; x++) out[row + x] = img.getColorArgb(sx[x], sy);
            }
        }
        return new Snapshot(tw, th, out);
    }

    public static byte[] encodeJpeg(int[] argb, int w, int h) {
        if (argb == null || w <= 0 || h <= 0 || argb.length < w * h) return null;
        ImageWriter writer = null;
        try {
            BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            rgb.setRGB(0, 0, w, h, argb, 0, w);
            writer = JPEG_WRITER.get();
            if (writer == null) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream(48 * 1024);
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
                writer.reset();
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(JPEG_QUALITY);
                }
                writer.write(null, new IIOImage(rgb, null, null), param);
            }
            return bos.toByteArray();
        } catch (Throwable t) {
            if (writer != null) {
                try { writer.dispose(); } catch (Throwable ignored) {}
            }
            JPEG_WRITER.remove();
            return null;
        }
    }

    public static Decoded decodeJpeg(byte[] jpeg, int expectedW, int expectedH) {
        if (jpeg == null || jpeg.length == 0) return null;
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            if (w <= 0 || h <= 0) return null;
            int[] px = new int[w * h];
            img.getRGB(0, 0, w, h, px, 0, w);
            for (int i = 0; i < px.length; i++) px[i] = argbToAbgr(px[i]);
            return new Decoded(w, h, px);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Записать пиксели ARGB (BufferedImage.getRGB) в NativeImage. */
    public static void writeArgbPixels(NativeImage img, int[] argb, int w, int h) {
        if (img == null || argb == null || w <= 0 || h <= 0 || argb.length < w * h) return;
        long ptr = pointer(img);
        if (ptr != 0L) {
            for (int i = 0, n = w * h; i < n; i++) {
                MemoryUtil.memPutInt(ptr + (long) i * 4L, argbToAbgr(argb[i]));
            }
            return;
        }
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) img.setColorArgb(x, y, argb[row + x]);
        }
    }

    /** Записать пиксели (ABGR, формат памяти NativeImage) в NativeImage. */
    public static void writePixels(NativeImage img, int[] abgr, int w, int h) {
        if (img == null || abgr == null || w <= 0 || h <= 0 || abgr.length < w * h) return;
        long ptr = pointer(img);
        if (ptr != 0L) {
            IntBuffer buf = MemoryUtil.memByteBuffer(ptr, w * h * 4).asIntBuffer();
            buf.put(abgr, 0, w * h);
            return;
        }
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) img.setColorArgb(x, y, abgrToArgb(abgr[row + x]));
        }
    }
}
