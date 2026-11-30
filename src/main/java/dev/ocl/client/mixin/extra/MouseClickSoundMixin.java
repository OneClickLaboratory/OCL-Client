package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.KeySoundsModule;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Звук клика мыши. */
@Mixin(Mouse.class)
public abstract class MouseClickSoundMixin {
    @Inject(method = "onMouseButton", at = @At("HEAD"), require = 0)
    private void ocl$clickSound(long window, int button, int action, int mods, CallbackInfo ci) {
        KeySoundsModule.onMouse(window, action);
    }
}
