package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.KeySoundsModule;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Звук клика мыши (1.21.9+: onMouseButton(window, MouseInput, action)). */
@Mixin(MouseHandler.class)
public abstract class MouseClickSoundMixin {
    @Inject(method = "onButton", at = @At("HEAD"), require = 0)
    private void ocl$clickSound(long window, MouseButtonInfo input, int action, CallbackInfo ci) {
        KeySoundsModule.onMouse(window, action);
    }
}
