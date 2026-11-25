package dev.ocl.client.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.resource.ResourceReload;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.io.InputStream;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Загрузочный экран OCL-Client: фон #363636, логотип, «OCL client loading» с бегущими точками.
 * Клик по логотипу — «жмяк» (сжимается, чуть увеличивается, возвращается).
 * Повторяет логику ванильного SplashOverlay (ожидание загрузки ресурсов и плавное затухание),
 * поэтому подменяет только внешний вид.
 */
public final class OclSplash {
    private record Tex(Identifier id, int w, int h) {}

    private static final int BG = 0x363636;

    private final MinecraftClient client;
    private final ResourceReload reload;
    private final Consumer<Optional<Throwable>> handler;
    private final boolean reloading;

    private float progress;
    private long completeTime = -1L, startTime = -1L, bounceStart = -1L;
    private boolean wasDown, loaded, broken;
    private Tex logo, text, dot;

    public OclSplash(MinecraftClient client, ResourceReload reload, Consumer<Optional<Throwable>> handler, boolean reloading) {
        this.client = client;
        this.reload = reload;
        this.handler = handler;
        this.reloading = reloading;
    }

    public boolean isBroken() { return broken; }

    /** @return false, если не получилось нарисовать — тогда работает ванильный экран. */
    public boolean render(DrawContext ctx, int mx, int my, float delta) {
        if (broken) return false;
        try {
            draw(ctx, mx, my, delta);
        } catch (Throwable t) {
            t.printStackTrace();
            broken = true;
            return false;
        }
        finish(ctx);
        return true;
    }

    private void draw(DrawContext ctx, int mx, int my, float delta) {
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        long now = Util.getMeasuringTimeMs();
        if (reloading && startTime == -1L) startTime = now;

        float f = completeTime > -1L ? (now - completeTime) / 1000f : -1f;
        float g = startTime > -1L ? (now - startTime) / 500f : -1f;

        float content;
        int bgAlpha;
        if (f >= 1f) {
            if (client.currentScreen != null) client.currentScreen.render(ctx, 0, 0, delta);
            float fade = 1f - MathHelper.clamp(f - 1f, 0f, 1f);
            bgAlpha = MathHelper.ceil(fade * 255f);
            content = fade;
        } else if (reloading) {
            if (client.currentScreen != null) client.currentScreen.render(ctx, 0, 0, delta);
            bgAlpha = MathHelper.ceil(MathHelper.clamp(g, 0.15f, 1f) * 255f);
            content = MathHelper.clamp(g, 0f, 1f);
        } else {
            bgAlpha = 255;
            content = 1f;
        }

        progress = MathHelper.clamp(progress * 0.95f + reload.getProgress() * 0.050000012f, 0f, 1f);

        ctx.fill(RenderLayer.getGuiOverlay(), 0, 0, w, h, (bgAlpha << 24) | BG);

        ensureTextures();
        if (logo != null && text != null && dot != null && content > 0f) {
            drawContent(ctx, w, h, mx, my, content, now);
        }
    }

    /** Логика завершения загрузки — как в оригинале. */
    private void finish(DrawContext ctx) {
        long now = Util.getMeasuringTimeMs();
        float f = completeTime > -1L ? (now - completeTime) / 1000f : -1f;
        float g = startTime > -1L ? (now - startTime) / 500f : -1f;

        if (f >= 2f) {
            client.setOverlay(null);
            cleanup();
        }
        if (completeTime == -1L && reload.isComplete() && (!reloading || g >= 2f)) {
            try {
                reload.throwException();
                handler.accept(Optional.empty());
            } catch (Throwable t) {
                handler.accept(Optional.of(t));
            }
            completeTime = Util.getMeasuringTimeMs();
            if (client.currentScreen != null) {
                client.currentScreen.init(client, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
            }
        }
    }

    private void drawContent(DrawContext ctx, int w, int h, int mx, int my, float a, long now) {
        float s = MathHelper.clamp(Math.min(w, h) * 0.26f, 56f, 150f);
        float cx = w / 2f, cy = h * 0.40f;

        // клик по логотипу
        boolean down = GLFW.glfwGetMouseButton(client.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        if (down && !wasDown) {
            double dx = mx - cx, dy = my - cy;
            if (dx * dx + dy * dy <= (s / 2.0) * (s / 2.0) * 1.1) bounceStart = now;
        }
        wasDown = down;

        int col = ((int) (a * 255f) << 24) | 0xFFFFFF;
        float sc = bounceScale(now);
        drawTex(ctx, logo, cx - s * sc / 2f, cy - s * sc / 2f, s * sc, s * sc, col);

        // «OCL client loading» + три бегущие точки
        float tw = s * 1.75f;
        float th = tw * text.h() / text.w();
        float dotD = th * 0.26f, dotGap = dotD * 0.75f, space = th * 0.22f;
        float total = tw + space + 3 * dotD + 2 * dotGap;
        float x0 = cx - total / 2f;
        float ty = cy + s / 2f + s * 0.22f;
        drawTex(ctx, text, x0, ty, tw, th, col);

        for (int i = 0; i < 3; i++) {
            float phase = now / 1000f * 5.2f - i * 0.9f;
            float wave = 0.5f + 0.5f * (float) Math.sin(phase);
            float dx = x0 + tw + space + i * (dotD + dotGap);
            float dy = ty + th * 0.68f - dotD / 2f - wave * dotD * 0.5f;
            int dc = ((int) (a * (0.25f + 0.75f * wave) * 255f) << 24) | 0xFFFFFF;
            drawTex(ctx, dot, dx, dy, dotD, dotD, dc);
        }

        // тонкий индикатор прогресса
        float bw = tw, bx = cx - bw / 2f, by = ty + th + s * 0.16f, bh = Math.max(2f, s * 0.028f);
        ctx.fill(RenderLayer.getGuiOverlay(), (int) bx, (int) by, (int) (bx + bw), (int) (by + bh), ((int) (a * 80f) << 24) | 0xFFFFFF);
        ctx.fill(RenderLayer.getGuiOverlay(), (int) bx, (int) by, (int) (bx + bw * progress), (int) (by + bh), col);
    }

    /** 1.0 -> 0.78 -> 1.10 -> 1.0 за 450 мс. */
    private float bounceScale(long now) {
        if (bounceStart < 0) return 1f;
        float t = (now - bounceStart) / 450f;
        if (t >= 1f) { bounceStart = -1L; return 1f; }
        if (t < 0.30f) return lerp(1f, 0.78f, easeOut(t / 0.30f));
        if (t < 0.70f) return lerp(0.78f, 1.10f, smooth((t - 0.30f) / 0.40f));
        return lerp(1.10f, 1f, smooth((t - 0.70f) / 0.30f));
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float easeOut(float x) { return 1f - (1f - x) * (1f - x); }
    private static float smooth(float x) { return x * x * (3f - 2f * x); }

    private void drawTex(DrawContext ctx, Tex t, float x, float y, float w, float h, int color) {
        MatrixStack ms = ctx.getMatrices();
        ms.push();
        try {
            ms.translate(x, y, 0f);
            ms.scale(w / t.w(), h / t.h(), 1f);
            ctx.drawTexture(RenderLayer::getGuiTextured, t.id(), 0, 0, 0f, 0f, t.w(), t.h(), t.w(), t.h(), color);
        } finally {
            ms.pop();
        }
    }

    // ---------- текстуры грузим напрямую из мода, ресурспаки не нужны ----------
    private void ensureTextures() {
        if (loaded) return;
        loaded = true;
        logo = load("splash_logo.png", "splash_logo");
        text = load("splash_text.png", "splash_text");
        dot = load("splash_dot.png", "splash_dot");
    }

    private Tex load(String file, String name) {
        try (InputStream in = OclSplash.class.getResourceAsStream("/assets/oclclient/textures/gui/splash/" + file)) {
            if (in == null) return null;
            NativeImage img = NativeImage.read(in);
            NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
            Identifier id = Identifier.of("oclclient", "splash/" + name);
            client.getTextureManager().registerTexture(id, tex);
            tex.setFilter(true, false);
            return new Tex(id, img.getWidth(), img.getHeight());
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private void cleanup() {
        for (Tex t : new Tex[]{logo, text, dot}) {
            if (t != null) client.getTextureManager().destroyTexture(t.id());
        }
        logo = text = dot = null;
    }
}
