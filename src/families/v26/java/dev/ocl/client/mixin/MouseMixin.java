package dev.ocl.client.mixin;

import dev.ocl.client.module.render.ZoomModule;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseMixin {

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void ocl$scroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        ZoomModule z = ZoomModule.INSTANCE;
        if (z != null && z.onScroll(vertical)) ci.cancel();
    }
}
