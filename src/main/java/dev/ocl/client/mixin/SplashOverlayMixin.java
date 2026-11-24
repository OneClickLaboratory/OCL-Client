package dev.ocl.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.SplashOverlay;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.InputStream;
import java.util.function.Function;
import java.util.function.IntSupplier;

/** Экран загрузки: серый фон, логотип OCL и надпись с анимированными точками вместо Mojang. */
@Mixin(SplashOverlay.class)
public abstract class SplashOverlayMixin {
    private static final Identifier OCL_LOGO = Identifier.of("oclclient", "splash/logo");
    private static final String LOGO_PATH = "/assets/oclclient/textures/gui/logo.png";

    @Mutable @Shadow @Final private static IntSupplier BRAND_ARGB;

    private static boolean ocl$logoLoaded;
    private static long ocl$pressTime = -1;
    private static boolean ocl$wasDown;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void ocl$recolor(CallbackInfo ci) {
        BRAND_ARGB = () -> 0xFF363636;
    }

    /** Логотип читается из jar напрямую: во время первой загрузки ресурсы ещё недоступны. */
    private static void ocl$ensureLogo(MinecraftClient mc) {
        if (ocl$logoLoaded) return;
        ocl$logoLoaded = true;
        try (InputStream in = SplashOverlayMixin.class.getResourceAsStream(LOGO_PATH)) {
            if (in == null) return;
            NativeImageBackedTexture tex = new NativeImageBackedTexture(NativeImage.read(in));
            tex.upload();
            mc.getTextureManager().registerTexture(OCL_LOGO, tex);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Обе отрисовки логотипа Mojang заменяются одной — логотипом OCL с анимацией нажатия. */
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawTexture(Ljava/util/function/Function;Lnet/minecraft/util/Identifier;IIFFIIIIIIII)V"),
            require = 2)
    private void ocl$logo(DrawContext ctx, Function<Identifier, RenderLayer> layers, Identifier sprite,
                          int x, int y, float u, float v, int width, int height, int regionWidth, int regionHeight,
                          int textureWidth, int textureHeight, int color) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ocl$ensureLogo(mc);
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();

        // клик по логотипу: сжался -> чуть больше обычного -> вернулся
        long now = System.currentTimeMillis();
        float mx = (float) (mc.mouse.getX() * sw / Math.max(1, mc.getWindow().getFramebufferWidth()));
        float my = (float) (mc.mouse.getY() * sh / Math.max(1, mc.getWindow().getFramebufferHeight()));
        int cx = sw / 2, cy = sh / 2 - 6;
        boolean down = GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS
                && Math.abs(mx - cx) < 64 && Math.abs(my - cy) < 64;
        if (down && !ocl$wasDown) ocl$pressTime = now;
        ocl$wasDown = down;
        float scale = 1f;
        long t = ocl$pressTime < 0 ? Long.MAX_VALUE : now - ocl$pressTime;
        if (t < 120) scale = 1f - 0.25f * (t / 120f);
        else if (t < 260) scale = 0.75f + 0.42f * ((t - 120) / 140f);
        else if (t < 400) scale = 1.17f - 0.17f * ((t - 260) / 140f);

        int alpha = Math.max(0, Math.min(255, ColorHelper.getAlpha(color)));
        ctx.getMatrices().push();
        ctx.getMatrices().translate(cx, cy, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        ctx.drawTexture(layers, OCL_LOGO, -64, -64, 0, 0, 128, 128, 256, 256, ColorHelper.getWhite(alpha));
        ctx.getMatrices().pop();

        String text = "OCL client loading" + ".".repeat((int) ((now / 350) % 4));
        ctx.drawText(mc.textRenderer, text, cx - mc.textRenderer.getWidth(text) / 2, cy + 76, ColorHelper.getWhite(alpha), false);
    }
}
