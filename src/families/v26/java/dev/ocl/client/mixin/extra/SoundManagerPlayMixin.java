package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.SoundStudio;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Замена звуков в студии звуков: оригинал отменяется, вместо него играет выбранный звук. */
@Mixin(SoundManager.class)
public class SoundManagerPlayMixin {
    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$replace(SoundInstance sound, CallbackInfo ci) {
        if (SoundStudio.onPlay(sound)) ci.cancel();
    }
}
