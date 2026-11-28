package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.module.render.CustomFovModule;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;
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

    /** Косметика: подменяет плащ на выбранный в меню (только у тебя). */
    @Inject(method = "getSkinTextures", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$cape(CallbackInfoReturnable<SkinTextures> cir) {
        Identifier cape = Cosmetics.capeTextureFor((AbstractClientPlayerEntity) (Object) this);
        if (cape == null) return;
        SkinTextures o = cir.getReturnValue();
        cir.setReturnValue(new SkinTextures(o.texture(), o.textureUrl(), cape, o.elytraTexture(), o.model(), o.secure()));
    }
}
