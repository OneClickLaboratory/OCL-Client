package dev.ocl.client.mixin.extra;

import dev.ocl.client.multi.MultiInstanceManager;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Собственная обработка атаки/использования/хотбара отключается, пока персонажем управляют удалённо или управляем мы. */
@Mixin(MinecraftClient.class)
public class MinecraftClientInputMixin {
    @Inject(method = "handleInputEvents", at = @At("HEAD"), cancellable = true)
    private void ocl$blockInput(CallbackInfo ci) {
        if (MultiInstanceManager.shouldBlockLocalInput()) ci.cancel();
    }
}
