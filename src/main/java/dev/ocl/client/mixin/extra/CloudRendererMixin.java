package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.SkyShaderModule;
import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.render.CloudRenderer;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Под грозовым небом SkyShader ванильный плоский слой облаков выглядит
 * инородно, поэтому он просто не рисуется, пока модуль активен.
 */
@Mixin(CloudRenderer.class)
public class CloudRendererMixin {
    @Inject(
            method = "renderClouds(ILnet/minecraft/client/option/CloudRenderMode;FLorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lnet/minecraft/util/math/Vec3d;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ocl$hideClouds(int color, CloudRenderMode mode, float ticks,
                                Matrix4f positionMatrix, Matrix4f projectionMatrix,
                                Vec3d cameraPos, float tickDelta, CallbackInfo ci) {
        if (SkyShaderModule.hideVanillaClouds()) {
            ci.cancel();
        }
    }
}
