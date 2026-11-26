package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.FullbrightModule;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererNightVisionMixin {
    /** Мощность Fullbright в режиме «Ночное зрение»: масштабирует силу эффекта. */
    @Inject(method = "getNightVisionStrength", at = @At("RETURN"), cancellable = true, require = 0)
    private static void ocl$nvPower(LivingEntity entity, float tickDelta, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(FullbrightModule.scaleNightVision(entity, cir.getReturnValueF()));
    }
}
