package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.KeySoundsModule;
import net.minecraft.client.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Звуки клавиш. */
@Mixin(Keyboard.class)
public abstract class KeySoundMixin {
    @Inject(method = "onKey", at = @At("HEAD"), require = 0)
    private void ocl$keySound(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        KeySoundsModule.onKey(window, key, action);
    }
}
