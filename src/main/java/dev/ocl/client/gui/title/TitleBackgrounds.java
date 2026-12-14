package dev.ocl.client.gui.title;

import dev.ocl.client.util.Compat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Фоны главного меню OCL. Картинки лежат в assets/oclclient/textures/gui/title/*.jpg —
 * Minecraft умеет сам грузить только PNG как GUI-текстуры, поэтому JPEG мы декодируем
 * через ImageIO в фоновом потоке и загружаем в виде обычной NativeImageBackedTexture.
 *
 * Для каждого фона заранее готовится маленькая превьюшка (320×180), а большой фон
 * загружается только для выбранного варианта, чтобы не держать в видеопамяти все сразу.
 */
public final class TitleBackgrounds {
    public record Preset(String file, String name) {}

    public static final Preset[] PRESETS = {
            new Preset("bg1.jpg", "Снежные вершины"),
            new Preset("bg2.jpg", "Ледяные шпили"),
            new Preset("bg3.jpg", "Лунная ночь"),
            new Preset("bg4.jpg", "Горный хребет")
    };

    private static final int THUMB_W = 320, THUMB_H = 180;
    private static final Identifier BG_ID = Identifier.of("oclclient", "title_background");

    // ---- превью ----
    private static final Object THUMB_LOCK = new Object();
    private static final NativeImage[] THUMB_PIXELS = new NativeImage[PRESETS.length];
    private static final Identifier[] THUMB_IDS = new Identifier[PRESETS.length];
    private static final NativeImageBackedTexture[] THUMB_TEX = new NativeImageBackedTexture[PRESETS.length];
    private static volatile boolean preloadStarted;

    // ---- выбранный большой фон ----
    private record Pending(int index, NativeImage image) {}
    private static final AtomicReference<Pending> PENDING = new AtomicReference<>();
    private static volatile int requested = -1;
    private static volatile boolean loading;
    private static NativeImageBackedTexture bgTex;
    private static int bgIndex = -1, bgW = 0, bgH = 0;

    // ---- параллакс ----
    private static float camX, camY;
    private static long lastFrameNanos;

    private TitleBackgrounds() {}

    /** Запускает фоновую подготовку превью. Вызывается один раз при инициализации клиента. */
    public static void preload() {
        if (preloadStarted) return;
        preloadStarted = true;
        Thread t = new Thread(() -> {
            for (int i = 0; i < PRESETS.length; i++) {
                try {
                    BufferedImage src = read(i);
                    if (src == null) continue;
                    BufferedImage small = scale(src, THUMB_W, THUMB_H);
                    NativeImage img = toNative(small);
                    synchronized (THUMB_LOCK) {
                        NativeImage old = THUMB_PIXELS[i];
                        THUMB_PIXELS[i] = img;
                        if (old != null) old.close();
                    }
                } catch (Throwable e) {
                    e.printStackTrace();
                }
            }
        }, "OCL-title-previews");
        t.setDaemon(true);
        t.start();
    }

    /** Начинает загрузку большого фона, если он ещё не загружен. */
    public static void begin(int index) {
        if (index < 0 || index >= PRESETS.length) index = 0;
        if (index == requested && (loading || (bgTex != null && bgIndex == index))) return;
        requested = index;
        if (bgTex != null && bgIndex == index) return;
        startFull(index);
    }

    private static void startFull(int index) {
        loading = true;
        int want = index;
        Thread t = new Thread(() -> {
            try {
                BufferedImage src = read(want);
                if (src == null) throw new IllegalStateException("нет файла " + PRESETS[want].file());
                NativeImage img = toNative(src);
                if (requested == want) {
                    Pending old = PENDING.getAndSet(new Pending(want, img));
                    if (old != null) old.image().close();
                } else {
                    img.close();
                }
            } catch (Throwable e) {
                e.printStackTrace();
            } finally {
                if (requested == want) loading = false;
            }
        }, "OCL-title-background-" + want);
        t.setDaemon(true);
        t.start();
    }

    private static BufferedImage read(int index) throws Exception {
        String path = "/assets/oclclient/textures/gui/title/" + PRESETS[index].file();
        try (InputStream in = TitleBackgrounds.class.getResourceAsStream(path)) {
            return in == null ? null : ImageIO.read(in);
        }
    }

    private static BufferedImage scale(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static NativeImage toNative(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        int[] px = src.getRGB(0, 0, w, h, null, 0, w);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                // setColorArgb сам переводит ARGB в родной для NativeImage ABGR.
                img.setColorArgb(x, y, px[row + x] | 0xFF000000);
            }
        }
        return img;
    }

    /** Забирает готовые текстуры из фоновых потоков. Вызывать в потоке рендера. */
    private static void uploadPending() {
        MinecraftClient mc = MinecraftClient.getInstance();

        // превью
        for (int i = 0; i < PRESETS.length; i++) {
            if (THUMB_IDS[i] != null) continue;
            NativeImage img;
            synchronized (THUMB_LOCK) {
                img = THUMB_PIXELS[i];
                if (img == null) continue;
                THUMB_PIXELS[i] = null;
            }
            try {
                NativeImageBackedTexture tex = Compat.nativeTex(img, true);
                Identifier id = Identifier.of("oclclient", "title_preview_" + i);
                mc.getTextureManager().registerTexture(id, tex);
                THUMB_TEX[i] = tex;
                THUMB_IDS[i] = id;
            } catch (Throwable e) {
                img.close();
                e.printStackTrace();
            }
        }

        // большой фон
        Pending p = PENDING.getAndSet(null);
        if (p == null) return;
        if (p.index() != requested) {
            p.image().close();
            return;
        }
        try {
            if (bgTex != null) {
                try { mc.getTextureManager().destroyTexture(BG_ID); } catch (Throwable ignored) {}
            }
            NativeImageBackedTexture tex = Compat.nativeTex(p.image(), true);
            mc.getTextureManager().registerTexture(BG_ID, tex);
            bgTex = tex;
            bgIndex = p.index();
            bgW = p.image().getWidth();
            bgH = p.image().getHeight();
        } catch (Throwable e) {
            p.image().close();
            e.printStackTrace();
        }
    }

    public static Identifier preview(int index) {
        if (index < 0 || index >= PRESETS.length) return null;
        uploadPending();
        return THUMB_IDS[index];
    }

    /**
     * Рисует выбранный фон по центру с обрезкой под пропорции экрана и лёгким
     * параллаксом: картинка плавно смещается вслед за курсором.
     * false — текстура ещё не готова (экран нарисует запасной градиент).
     */
    public static boolean draw(DrawContext ctx, int screenW, int screenH, int mouseX, int mouseY) {
        uploadPending();
        if (bgTex == null || bgW <= 0 || bgH <= 0) return false;

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min(0.1f, (now - lastFrameNanos) / 1_000_000_000f);
        lastFrameNanos = now;

        float tx = clamp((mouseX / (float) screenW - 0.5f) * 2f);
        float ty = clamp((mouseY / (float) screenH - 0.5f) * 2f);
        float ease = 1f - (float) Math.exp(-9f * dt);
        camX += (tx - camX) * ease;
        camY += (ty - camY) * ease;
        if (Math.abs(tx - camX) < 0.001f) camX = tx;
        if (Math.abs(ty - camY) < 0.001f) camY = ty;

        // Небольшой запас по краям, чтобы при сдвиге не было пустых полос.
        float scale = Math.max(screenW / (float) bgW, screenH / (float) bgH) * 1.08f;
        float dw = bgW * scale, dh = bgH * scale;

        // Сдвиг ограничен 2% экрана — параллакс заметный, но не «уезжающий».
        float shiftX = camX * Math.min((dw - screenW) * 0.45f, screenW * 0.02f);
        float shiftY = camY * Math.min((dh - screenH) * 0.45f, screenH * 0.02f);

        Compat.push(ctx);
        Compat.translate(ctx, (screenW - dw) / 2f + shiftX, (screenH - dh) / 2f + shiftY, 0);
        Compat.scale(ctx, scale, scale, 1);
        Compat.tex(ctx, BG_ID, 0, 0, 0f, 0f, bgW, bgH, bgW, bgH);
        Compat.pop(ctx);
        return true;
    }

    private static float clamp(float v) {
        return v < -1f ? -1f : Math.min(v, 1f);
    }

    /** Освобождает текстуры при выходе из игры. */
    public static void shutdown() {
        MinecraftClient mc = MinecraftClient.getInstance();
        camX = 0f;
        camY = 0f;
        lastFrameNanos = 0L;
        Pending p = PENDING.getAndSet(null);
        if (p != null) p.image().close();
        if (bgTex != null) {
            try { mc.getTextureManager().destroyTexture(BG_ID); } catch (Throwable ignored) {}
            bgTex = null;
        }
        for (int i = 0; i < PRESETS.length; i++) {
            if (THUMB_IDS[i] != null) {
                try { mc.getTextureManager().destroyTexture(THUMB_IDS[i]); } catch (Throwable ignored) {}
                THUMB_IDS[i] = null;
                THUMB_TEX[i] = null;
            }
            synchronized (THUMB_LOCK) {
                if (THUMB_PIXELS[i] != null) {
                    THUMB_PIXELS[i].close();
                    THUMB_PIXELS[i] = null;
                }
            }
        }
    }
}
