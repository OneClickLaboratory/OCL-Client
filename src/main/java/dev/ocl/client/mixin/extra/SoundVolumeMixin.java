package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.SoundMixerModule;
import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Микшер звуков: множитель громкости по id звука. */
@Mixin(AbstractSoundInstance.class)
public abstract class SoundVolumeMixin {
    @Inject(method = "getVolume", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$mixer(CallbackInfoReturnable<Float> cir) {
        float m = SoundMixerModule.multiplier(((SoundInstance) (Object) this).getId());
        if (m != 1f) cir.setReturnValue(cir.getReturnValueF() * m);
    }
}
