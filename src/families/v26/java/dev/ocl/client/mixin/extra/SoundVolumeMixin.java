package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.SoundMixerModule;
import dev.ocl.client.util.SoundStudio;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Микшер звуков и студия звуков: множитель громкости и высоты тона по id звука. */
@Mixin(AbstractSoundInstance.class)
public abstract class SoundVolumeMixin {
    @Inject(method = "getVolume", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$mixer(CallbackInfoReturnable<Float> cir) {
        net.minecraft.resources.Identifier id = ((SoundInstance) (Object) this).getIdentifier();
        float m = SoundMixerModule.multiplier(id) * SoundStudio.volume(id);
        if (m != 1f) cir.setReturnValue(cir.getReturnValueF() * m);
    }

    @Inject(method = "getPitch", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$pitch(CallbackInfoReturnable<Float> cir) {
        float m = SoundStudio.pitch(((SoundInstance) (Object) this).getIdentifier());
        if (m != 1f) cir.setReturnValue(cir.getReturnValueF() * m);
    }
}
