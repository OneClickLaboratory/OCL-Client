package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.CustomFovModule;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayerEntity.class)
public class AbstractClientPlayerEntityMixin {
    /** CustomFOV: опционально убирает ванильные изменения FOV (спринт, скорость, лук). */
    @Inject(method = "getFovMultiplier", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$noVanillaFov(boolean firstPerson, float fovEffectScale, CallbackInfoReturnable<Float> cir) {
        if (CustomFovModule.disablesVanilla()) cir.setReturnValue(1.0f);
    }
}
