package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.KeySoundsModule;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Звуки клавиш (1.21.9+: onKey(window, action, KeyInput)). */
@Mixin(KeyboardHandler.class)
public abstract class KeySoundMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), require = 0)
    private void ocl$keySound(long window, int action, KeyEvent input, CallbackInfo ci) {
        KeySoundsModule.onKey(window, input.key(), action);
    }
}
