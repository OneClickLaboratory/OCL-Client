package dev.ocl.client.mixin;

import dev.ocl.client.module.render.CustomFovModule;
import dev.ocl.client.module.render.NoRenderModule;
import dev.ocl.client.module.render.StretchModule;
import dev.ocl.client.module.render.ZoomModule;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {

    // В 1.21.4 getFov возвращает float (не double)
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void ocl$zoom(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        if (!changingFov) return; // руку не трогаем, только мир
        float f = cir.getReturnValueF();
        CustomFovModule c = CustomFovModule.INSTANCE;
        if (c != null && c.isEnabled()) f = c.modify(f);
        f += dev.ocl.client.anim.AnimEngine.fovDelta();
        ZoomModule z = ZoomModule.INSTANCE;
        if (z != null) f = (float) z.modifyFov(f);
        cir.setReturnValue(f);
    }

    @Inject(method = "tiltViewWhenHurt", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$hurtTilt(CallbackInfo ci) {
        if (NoRenderModule.noHurtTilt()) ci.cancel();
    }

    @Inject(method = "showFloatingItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$totem(CallbackInfo ci) {
        if (NoRenderModule.noTotem()) ci.cancel();
    }

    /** «Растяг»: масштабируем проекцию по X/Y. */
    @Inject(method = "getBasicProjectionMatrix", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$stretch(float fovDegrees, CallbackInfoReturnable<Matrix4f> cir) {
        StretchModule s = StretchModule.INSTANCE;
        if (s != null) cir.setReturnValue(s.modify(cir.getReturnValue()));
    }
}
