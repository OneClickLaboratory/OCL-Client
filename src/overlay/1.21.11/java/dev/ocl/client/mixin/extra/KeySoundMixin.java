package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.KeySoundsModule;
import net.minecraft.client.Keyboard;
import net.minecraft.client.input.KeyInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Звуки клавиш (1.21.9+: onKey(window, action, KeyInput)). */
@Mixin(Keyboard.class)
public abstract class KeySoundMixin {
    @Inject(method = "onKey", at = @At("HEAD"), require = 0)
    private void ocl$keySound(long window, int action, KeyInput input, CallbackInfo ci) {
        KeySoundsModule.onKey(window, input.key(), action);
    }
}
