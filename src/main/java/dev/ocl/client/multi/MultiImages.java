package dev.ocl.client.multi;

import net.minecraft.client.texture.NativeImage;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;

/** Сжатие/декодирование кадров предпросмотра (JPEG) вне потока отрисовки. */
public final class MultiImages {
    public static final int MAX_W = 854;
    public static final int MAX_H = 480;
    private static final float JPEG_QUALITY = 0.72f;

    private MultiImages() {}

    public record Snapshot(int width, int height, int[] argb) {}
    public record Decoded(int width, int height, int[] argb) {}

    /** Снимок NativeImage, уменьшенный до maxW×maxH (пропорции сохраняются). Вызывать синхронно внутри колбэка скриншота. */
    public static Snapshot snapshotScaled(NativeImage img, int maxW, int maxH) {
        if (img == null) return null;
        int sw = img.getWidth(), sh = img.getHeight();
        if (sw <= 0 || sh <= 0) return null;
        double ratio = Math.min(1.0, Math.min(maxW / (double) sw, maxH / (double) sh));
        int tw = Math.max(1, (int) Math.round(sw * ratio));
        int th = Math.max(1, (int) Math.round(sh * ratio));
        int[] out = new int[tw * th];
        for (int y = 0; y < th; y++) {
            int sy = Math.min(sh - 1, (int) ((y + 0.5) * sh / th));
            int row = y * tw;
            for (int x = 0; x < tw; x++) {
                int sx = Math.min(sw - 1, (int) ((x + 0.5) * sw / tw));
                out[row + x] = img.getColorArgb(sx, sy);
            }
        }
        return new Snapshot(tw, th, out);
    }

    public static byte[] encodeJpeg(int[] argb, int w, int h) {
        try {
            BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            rgb.setRGB(0, 0, w, h, argb, 0, w);
            ByteArrayOutputStream bos = new ByteArrayOutputStream(48 * 1024);
            Iterator<ImageWriter> it = ImageIO.getImageWritersByFormatName("jpg");
            if (!it.hasNext()) return null;
            ImageWriter writer = it.next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(JPEG_QUALITY);
                }
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    public static Decoded decodeJpeg(byte[] jpeg, int expectedW, int expectedH) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            if (w <= 0 || h <= 0) return null;
            int[] argb = new int[w * h];
            img.getRGB(0, 0, w, h, argb, 0, w);
            return new Decoded(w, h, argb);
        } catch (Throwable t) {
            return null;
        }
    }
}
