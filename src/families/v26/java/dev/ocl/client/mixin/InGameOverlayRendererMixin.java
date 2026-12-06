package dev.ocl.client.mixin;

import dev.ocl.client.module.render.NoRenderModule;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public class InGameOverlayRendererMixin {

    @Inject(method = "renderFire", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ocl$fire(CallbackInfo ci) {
        if (NoRenderModule.noFire()) ci.cancel();
    }

    @Inject(method = "renderWater", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ocl$water(CallbackInfo ci) {
        if (NoRenderModule.noWater()) ci.cancel();
    }

    @Inject(method = "renderTex", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ocl$inWall(CallbackInfo ci) {
        if (NoRenderModule.noInWall()) ci.cancel();
    }
}
