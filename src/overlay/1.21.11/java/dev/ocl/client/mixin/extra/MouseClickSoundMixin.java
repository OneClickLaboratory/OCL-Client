package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.KeySoundsModule;
import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Звук клика мыши (1.21.9+: onMouseButton(window, MouseInput, action)). */
@Mixin(Mouse.class)
public abstract class MouseClickSoundMixin {
    @Inject(method = "onMouseButton", at = @At("HEAD"), require = 0)
    private void ocl$clickSound(long window, MouseInput input, int action, CallbackInfo ci) {
        KeySoundsModule.onMouse(window, action);
    }
}
