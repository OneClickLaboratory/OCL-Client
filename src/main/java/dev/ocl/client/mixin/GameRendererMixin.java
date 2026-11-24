package dev.ocl.client.mixin;

import dev.ocl.client.module.render.ZoomModule;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {

    // В 1.21.4 getFov возвращает float (не double)
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void ocl$zoom(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        if (!changingFov) return; // руку не трогаем, только мир
        ZoomModule z = ZoomModule.INSTANCE;
        if (z != null) cir.setReturnValue((float) z.modifyFov(cir.getReturnValueF()));
    }
}
