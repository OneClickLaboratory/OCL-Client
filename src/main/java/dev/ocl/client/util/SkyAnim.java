package dev.ocl.client.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.w3c.dom.NodeList;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Картинка или GIF для неба/солнца/луны: кадры загружаются как текстуры. */
public final class SkyAnim {
    private static int counter;

    private final List<Identifier> frames = new ArrayList<>();
    private final List<Integer> delays = new ArrayList<>();
    private int total;
    public final String name;

    private SkyAnim(String name) { this.name = name; }

    public boolean isEmpty() { return frames.isEmpty(); }

    public Identifier at(long nowMs, double speedPct) {
        if (frames.isEmpty()) return null;
        if (frames.size() == 1 || total <= 0) return frames.get(0);
        long t = (long) (nowMs * Math.max(0.05, speedPct / 100.0)) % total;
        for (int i = 0; i < frames.size(); i++) {
            t -= delays.get(i);
            if (t < 0) return frames.get(i);
        }
        return frames.get(frames.size() - 1);
    }

    public void destroy() {
        MinecraftClient mc = MinecraftClient.getInstance();
        for (Identifier id : frames) {
            try { mc.getTextureManager().destroyTexture(id); } catch (Throwable ignored) {}
        }
        frames.clear();
        delays.clear();
    }

    /** Загружает файл (png/jpg/gif). maxW×maxH — предел размера кадра. Вернёт null при ошибке. */
    public static SkyAnim load(File f, String kind, int maxW, int maxH) {
        try {
            String n = f.getName().toLowerCase();
            List<BufferedImage> imgs = new ArrayList<>();
            List<Integer> dl = new ArrayList<>();
            if (n.endsWith(".gif")) readGif(f, imgs, dl);
            else {
                BufferedImage b = ImageIO.read(f);
                if (b == null) return null;
                imgs.add(b);
                dl.add(100);
            }
            if (imgs.isEmpty()) return null;

            int w0 = imgs.get(0).getWidth(), h0 = imgs.get(0).getHeight();
            double sc = Math.min(1.0, Math.min(maxW / (double) w0, maxH / (double) h0));
            int w = Math.max(1, (int) Math.round(w0 * sc)), h = Math.max(1, (int) Math.round(h0 * sc));
            // бюджет памяти: не больше ~24 млн пикселей на все кадры
            int step = 1;
            while ((long) w * h * ((imgs.size() + step - 1) / step) > 24_000_000L && step < 16) step++;

            SkyAnim a = new SkyAnim(f.getName());
            MinecraftClient mc = MinecraftClient.getInstance();
            int acc = 0;
            for (int i = 0; i < imgs.size(); i++) {
                acc += dl.get(i);
                if (i % step != 0 && i != imgs.size() - 1) continue;
                BufferedImage src = imgs.get(i);
                BufferedImage out = src;
                if (src.getWidth() != w || src.getHeight() != h || src.getType() != BufferedImage.TYPE_INT_ARGB) {
                    out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = out.createGraphics();
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(src, 0, 0, w, h, null);
                    g.dispose();
                }
                NativeImage ni = new NativeImage(NativeImage.Format.RGBA, w, h, false);
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) ni.setColorArgb(x, y, out.getRGB(x, y));
                Identifier id = Identifier.of("oclclient", "skybox/" + kind + "/" + (counter++));
                mc.getTextureManager().registerTexture(id, new NativeImageBackedTexture(ni));
                a.frames.add(id);
                a.delays.add(Math.max(20, acc));
                a.total += Math.max(20, acc);
                acc = 0;
            }
            return a.isEmpty() ? null : a;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void readGif(File f, List<BufferedImage> out, List<Integer> delays) throws Exception {
        Iterator<ImageReader> it = ImageIO.getImageReadersByFormatName("gif");
        if (!it.hasNext()) return;
        ImageReader r = it.next();
        try (ImageInputStream in = ImageIO.createImageInputStream(f)) {
            r.setInput(in, false);
            int n = Math.min(r.getNumImages(true), 400);
            int cw = 0, ch = 0;
            try {
                IIOMetadataNode root = (IIOMetadataNode) r.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0");
                NodeList ls = root.getElementsByTagName("LogicalScreenDescriptor");
                if (ls.getLength() > 0) {
                    IIOMetadataNode d = (IIOMetadataNode) ls.item(0);
                    cw = Integer.parseInt(d.getAttribute("logicalScreenWidth"));
                    ch = Integer.parseInt(d.getAttribute("logicalScreenHeight"));
                }
            } catch (Throwable ignored) {}
            BufferedImage first = r.read(0);
            if (cw <= 0) cw = first.getWidth();
            if (ch <= 0) ch = first.getHeight();
            BufferedImage canvas = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < n; i++) {
                BufferedImage fr = i == 0 ? first : r.read(i);
                int left = 0, top = 0, delay = 10;
                String disposal = "none";
                try {
                    IIOMetadataNode m = (IIOMetadataNode) r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                    NodeList idn = m.getElementsByTagName("ImageDescriptor");
                    if (idn.getLength() > 0) {
                        IIOMetadataNode d = (IIOMetadataNode) idn.item(0);
                        left = Integer.parseInt(d.getAttribute("imageLeftPosition"));
                        top = Integer.parseInt(d.getAttribute("imageTopPosition"));
                    }
                    NodeList gce = m.getElementsByTagName("GraphicControlExtension");
                    if (gce.getLength() > 0) {
                        IIOMetadataNode d = (IIOMetadataNode) gce.item(0);
                        delay = Integer.parseInt(d.getAttribute("delayTime"));
                        disposal = d.getAttribute("disposalMethod");
                    }
                } catch (Throwable ignored) {}
                BufferedImage prev = null;
                if ("restoreToPrevious".equals(disposal)) prev = copy(canvas);
                Graphics2D g = canvas.createGraphics();
                g.drawImage(fr, left, top, null);
                g.dispose();
                out.add(copy(canvas));
                int ms = delay * 10;
                delays.add(ms < 20 ? 100 : ms);
                if ("restoreToBackgroundColor".equals(disposal)) {
                    Graphics2D g2 = canvas.createGraphics();
                    g2.setComposite(java.awt.AlphaComposite.Clear);
                    g2.fillRect(left, top, fr.getWidth(), fr.getHeight());
                    g2.dispose();
                } else if (prev != null) {
                    canvas = prev;
                }
            }
        } finally {
            r.dispose();
        }
    }

    private static BufferedImage copy(BufferedImage s) {
        BufferedImage c = new BufferedImage(s.getWidth(), s.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = c.createGraphics();
        g.drawImage(s, 0, 0, null);
        g.dispose();
        return c;
    }
}
