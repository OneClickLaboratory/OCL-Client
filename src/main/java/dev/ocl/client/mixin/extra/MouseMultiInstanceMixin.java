package dev.ocl.client.mixin.extra;

import dev.ocl.client.multi.MultiInstanceManager;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Пока мы управляем другим инстансом или управляют нами — собственный обзор мыши заблокирован. */
@Mixin(Mouse.class)
public class MouseMultiInstanceMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void ocl$blockMouseLook(CallbackInfo ci) {
        if (MultiInstanceManager.shouldBlockLocalInput()) ci.cancel();
    }
}
