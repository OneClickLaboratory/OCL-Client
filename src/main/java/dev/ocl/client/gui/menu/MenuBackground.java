package dev.ocl.client.gui.menu;

import dev.ocl.client.util.Compat;

import dev.ocl.client.util.DataStore;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Фон главного меню: картинка (png/jpg/bmp) или GIF из папки config/oclclient/backgrounds.
 * Кадры готовятся в фоновом потоке (обрезка под пропорции окна и уменьшение), текстура создаётся в потоке рендера.
 */
public final class MenuBackground {
    private static final int ASPECT_W = 540, ASPECT_H = 316;
    private static final int MAX_STATIC = 960, MAX_GIF = 480, MAX_FRAMES = 150;
    private static final int MAX_GIF_PIXELS = 140_000;
    public static final float MIN_SCALE = 0.3f, MAX_SCALE = 2.0f;
    private static final Identifier ID = Identifier.of("oclclient", "menu_background");
    private static final String FILE = "menu_background.json";

    private static final class State {
        String file = "";
        boolean customColor;
        Integer color;
        float dim = 0.45f;
        Float scale;
    }

    /** Особый пункт списка фонов: свой цвет вместо картинки. */
    public static final String CUSTOM_COLOR = "@color";
    private static final int DEFAULT_COLOR = 0x2B3A55;

    private record Loaded(String file, int w, int h, int[][] frames, int[] delays) {}

    private static State state;
    private static NativeImageBackedTexture tex;
    private static int[][] frames;
    private static int[] delays;
    private static int frame;
    private static long frameStart;
    private static String shownFile = "";
    private static String requestedFile = null;
    private static volatile Loaded pending;
    private static volatile boolean loading;
    private static volatile String error = "";

    private MenuBackground() {}

    private static State st() {
        if (state == null) state = DataStore.load(FILE, State.class, new State());
        return state;
    }

    private static void save() { DataStore.save(FILE, st()); }

    public static Path dir() {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("backgrounds");
        try { Files.createDirectories(p); } catch (Exception ignored) {}
        return p;
    }

    public static boolean isImage(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".gif") || n.endsWith(".bmp");
    }

    public static List<String> files() {
        List<String> r = new ArrayList<>();
        File[] list = dir().toFile().listFiles();
        if (list != null) for (File f : list) if (f.isFile() && isImage(f.getName())) r.add(f.getName());
        r.sort(String.CASE_INSENSITIVE_ORDER);
        return r;
    }

    public static String selected() { return st().customColor ? CUSTOM_COLOR : st().file; }
    public static boolean customColor() { return st().customColor; }
    public static int customColorRgb() {
        Integer c = st().color;
        return c == null ? DEFAULT_COLOR : c & 0xFFFFFF;
    }
    public static void setCustomColorRgb(int rgb) { st().color = rgb & 0xFFFFFF; }
    public static boolean isLoading() { return loading; }
    public static String error() { return error; }
    public static float dim() { return st().dim; }

    public static void setDim(float v) {
        st().dim = Math.max(0f, Math.min(0.9f, v));
    }

    /** Масштаб фона: 1 — заполняет меню, меньше — отдаляет и показывает больше картинки. */
    public static float scale() {
        Float s = st().scale;
        if (s == null || s.isNaN()) return 1f;
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, s));
    }

    public static void setScale(float v) {
        if (Float.isNaN(v)) return;
        st().scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, v));
    }

    public static void saveSettings() { save(); }

    public static void select(String name) {
        if (CUSTOM_COLOR.equals(name)) {
            st().customColor = true;
            st().file = "";
            save();
            error = "";
            clear();
            return;
        }
        st().customColor = false;
        st().file = name == null ? "" : name;
        save();
        error = "";
        if (st().file.isEmpty()) clear();
        else start(st().file);
    }

    /** Есть ли готовый фон (картинка или свой цвет); панели тогда делаются полупрозрачными. */
    public static boolean active() { return st().customColor || (tex != null && frames != null); }

    /** Делает цвет полупрозрачным, если включён фон. */
    public static int panel(int argb) {
        if (!active()) return argb;
        return (0xB8 << 24) | (argb & 0xFFFFFF);
    }

    private static void clear() {
        pending = null;
        requestedFile = "";
        frames = null;
        delays = null;
        shownFile = "";
        if (tex != null) {
            try { MinecraftClient.getInstance().getTextureManager().destroyTexture(ID); } catch (Throwable ignored) {}
            tex = null;
        }
    }

    private static void start(String name) {
        requestedFile = name;
        loading = true;
        Path p = dir().resolve(name);
        Thread t = new Thread(() -> {
            try {
                Loaded l = load(name, p.toFile());
                if (name.equals(requestedFile)) pending = l;
            } catch (Throwable e) {
                error = "Не удалось загрузить: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                loading = false;
            }
        }, "OCL-menu-bg");
        t.setDaemon(true);
        t.start();
    }

    // ================================================================ загрузка

    private static Loaded load(String name, File f) throws Exception {
        boolean gif = name.toLowerCase(Locale.ROOT).endsWith(".gif");
        if (!gif) {
            BufferedImage img = ImageIO.read(f);
            if (img == null) throw new IllegalStateException("неизвестный формат");
            int w = img.getWidth(), h = img.getHeight();
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            int[] fit = fit(w, h, MAX_STATIC, 0);
            return new Loaded(name, fit[0], fit[1], new int[][]{resize(px, w, h, fit[0], fit[1])}, new int[]{1000});
        }
        return loadGif(name, f);
    }

    /** Размер результата в исходных пропорциях картинки, не больше лимита. */
    private static int[] fit(int w, int h, int maxDim, int maxPixels) {
        double s = Math.min(1.0, (double) maxDim / Math.max(w, h));
        if (maxPixels > 0 && (double) w * h * s * s > maxPixels) {
            s *= Math.sqrt(maxPixels / ((double) w * h * s * s));
        }
        int ow = Math.max(1, (int) Math.round(w * s));
        int oh = Math.max(1, (int) Math.round(h * s));
        return new int[]{ow, oh};
    }

    /** Уменьшение всей картинки усреднением без обрезки краёв. */
    private static int[] resize(int[] src, int w, int h, int ow, int oh) {
        int[] out = new int[ow * oh];
        for (int y = 0; y < oh; y++) {
            int sy0 = y * h / oh, sy1 = Math.max(sy0 + 1, (y + 1) * h / oh);
            for (int x = 0; x < ow; x++) {
                int sx0 = x * w / ow, sx1 = Math.max(sx0 + 1, (x + 1) * w / ow);
                long r = 0, g = 0, b = 0;
                int n = 0;
                for (int yy = sy0; yy < sy1 && yy < h; yy++) {
                    for (int xx = sx0; xx < sx1 && xx < w; xx++) {
                        int p = src[yy * w + xx];
                        int a = p >>> 24;
                        r += ((p >> 16) & 255) * a / 255;
                        g += ((p >> 8) & 255) * a / 255;
                        b += (p & 255) * a / 255;
                        n++;
                    }
                }
                if (n == 0) n = 1;
                out[y * ow + x] = 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
            }
        }
        return out;
    }

    private static Loaded loadGif(String name, File f) throws Exception {
        ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (ImageInputStream in = ImageIO.createImageInputStream(f)) {
            reader.setInput(in, false);
            int n = Math.min(reader.getNumImages(true), MAX_FRAMES);
            int cw = 0, ch = 0;
            try {
                IIOMetadata sm = reader.getStreamMetadata();
                IIOMetadataNode root = (IIOMetadataNode) sm.getAsTree("javax_imageio_gif_stream_1.0");
                IIOMetadataNode lsd = child(root, "LogicalScreenDescriptor");
                if (lsd != null) {
                    cw = Integer.parseInt(lsd.getAttribute("logicalScreenWidth"));
                    ch = Integer.parseInt(lsd.getAttribute("logicalScreenHeight"));
                }
            } catch (Throwable ignored) {}
            if (cw <= 0 || ch <= 0) {
                BufferedImage first = reader.read(0);
                cw = first.getWidth();
                ch = first.getHeight();
            }
            int[] canvas = new int[cw * ch];
            int[] saved = null;
            int[] fit = fit(cw, ch, MAX_GIF, MAX_GIF_PIXELS);
            int[][] out = new int[n][];
            int[] dl = new int[n];
            int pl = 0, pt = 0, pw = 0, ph = 0;
            String pDisp = "none";
            for (int i = 0; i < n; i++) {
                // действие предыдущего кадра
                if (i > 0) {
                    if ("restoreToBackgroundColor".equals(pDisp)) {
                        for (int y = pt; y < Math.min(ch, pt + ph); y++)
                            for (int x = pl; x < Math.min(cw, pl + pw); x++) canvas[y * cw + x] = 0;
                    } else if ("restoreToPrevious".equals(pDisp) && saved != null) {
                        canvas = saved.clone();
                    }
                }
                int left = 0, top = 0, delay = 10;
                String disp = "none";
                try {
                    IIOMetadataNode root = (IIOMetadataNode) reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                    IIOMetadataNode d = child(root, "ImageDescriptor");
                    if (d != null) {
                        left = Integer.parseInt(d.getAttribute("imageLeftPosition"));
                        top = Integer.parseInt(d.getAttribute("imageTopPosition"));
                    }
                    IIOMetadataNode g = child(root, "GraphicControlExtension");
                    if (g != null) {
                        delay = Integer.parseInt(g.getAttribute("delayTime"));
                        disp = g.getAttribute("disposalMethod");
                    }
                } catch (Throwable ignored) {}
                BufferedImage fr = reader.read(i);
                int fw = fr.getWidth(), fh = fr.getHeight();
                if ("restoreToPrevious".equals(disp)) saved = canvas.clone();
                int[] px = fr.getRGB(0, 0, fw, fh, null, 0, fw);
                for (int y = 0; y < fh; y++) {
                    int cy = top + y;
                    if (cy < 0 || cy >= ch) continue;
                    for (int x = 0; x < fw; x++) {
                        int cx = left + x;
                        if (cx < 0 || cx >= cw) continue;
                        int p = px[y * fw + x];
                        if ((p >>> 24) >= 128) canvas[cy * cw + cx] = p | 0xFF000000;
                    }
                }
                out[i] = resize(canvas, cw, ch, fit[0], fit[1]);
                dl[i] = Math.max(2, delay) * 10;
                pl = left; pt = top; pw = fw; ph = fh; pDisp = disp;
            }
            return new Loaded(name, fit[0], fit[1], out, dl);
        } finally {
            reader.dispose();
        }
    }

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        for (Node n = root.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (name.equals(n.getNodeName())) return (IIOMetadataNode) n;
        }
        return null;
    }

    // ================================================================ отрисовка

    private static void consumePending() {
        Loaded l = pending;
        if (l == null) return;
        pending = null;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (tex != null) mc.getTextureManager().destroyTexture(ID);
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, l.w, l.h, false);
            tex = Compat.nativeTex(img, true);
            mc.getTextureManager().registerTexture(ID, tex);
            frames = l.frames;
            delays = l.delays;
            frame = -1;
            frameStart = System.currentTimeMillis();
            shownFile = l.file;
            upload(0);
        } catch (Throwable e) {
            error = "Ошибка текстуры: " + e.getClass().getSimpleName();
            tex = null;
            frames = null;
        }
    }

    private static void upload(int idx) {
        if (tex == null || frames == null || tex.getImage() == null) return;
        NativeImage img = tex.getImage();
        int[] px = frames[idx];
        int w = img.getWidth(), h = img.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = px[y * w + x];
                // setColorArgb сам переводит ARGB в ABGR.
                img.setColorArgb(x, y, p | 0xFF000000);
            }
        }
        tex.upload();
        frame = idx;
    }

    /** Подготовить фон к отрисовке: дозагрузка, смена кадра. false — фона нет. */
    public static boolean prepare() {
        if (st().customColor) return true;
        String want = st().file == null ? "" : st().file;
        if (!want.isEmpty() && !want.equals(shownFile) && !loading && !want.equals(requestedFile) && error.isEmpty()) start(want);
        consumePending();
        if (tex == null || frames == null) return false;
        if (frames.length > 1) {
            long now = System.currentTimeMillis();
            int cur = Math.max(0, frame);
            if (now - frameStart >= delays[cur]) {
                frameStart = now;
                cur = (cur + 1) % frames.length;
            }
            if (cur != frame) upload(cur);
        }
        return true;
    }

    /**
     * Рисует уже подготовленный фон в прямоугольник окна (x,y,w,h), но только внутри маски
     * (mx,my,mw,mh). Так фон можно наложить на колонки/панели, не закрашивая весь экран.
     */
    public static void drawMasked(DrawContext ctx, int x, int y, int w, int h, int mx, int my, int mw, int mh) {
        if (mw <= 0 || mh <= 0) return;
        if (st().customColor) {
            ctx.fill(mx, my, mx + mw, my + mh, 0xFF000000 | customColorRgb());
            int a = Math.round(st().dim * 255f);
            if (a > 0) ctx.fill(mx, my, mx + mw, my + mh, a << 24);
            return;
        }
        if (tex == null || frames == null) return;
        int tw = tex.getImage() != null ? tex.getImage().getWidth() : w;
        int th = tex.getImage() != null ? tex.getImage().getHeight() : h;
        if (tw <= 0 || th <= 0) { tw = w; th = h; }
        // как cover: при масштабе 1 картинка целиком заполняет окно, края обрезаются по центру
        float base = Math.max((float) w / tw, (float) h / th);
        float s = base * scale();
        int dw = Math.max(1, Math.round(tw * s));
        int dh = Math.max(1, Math.round(th * s));
        int dx = x + (w - dw) / 2;
        int dy = y + (h - dh) / 2;
        ctx.enableScissor(mx, my, mx + mw, my + mh);
        Compat.texScaled(ctx, ID, dx, dy, dw, dh, tw, th);
        ctx.disableScissor();
        int a = Math.round(st().dim * 255f);
        if (a > 0) ctx.fill(mx, my, mx + mw, my + mh, a << 24);
    }

    /** Рисует фон в прямоугольник окна и затемняет его. false — фона нет. */
    public static boolean draw(DrawContext ctx, int x, int y, int w, int h) {
        if (!prepare()) return false;
        drawMasked(ctx, x, y, w, h, x, y, w, h);
        return true;
    }
}
