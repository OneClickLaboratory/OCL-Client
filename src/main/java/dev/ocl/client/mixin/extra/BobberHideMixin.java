package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.NoRenderModule;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * NoRender: скрыть поплавок удочки, который закрывает экран (вместе с леской — она рисуется самим рендером поплавка).
 * Идёт через Entity.shouldRender, поэтому работает на всех версиях, в том числе на 1.21.11,
 * где миксин на диспетчер рендера (OptimizationEntityMixin) пока отключён.
 */
@Mixin(Entity.class)
public abstract class BobberHideMixin {
    @Inject(method = "shouldRender(DDD)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$hideBobber(double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof FishingBobberEntity b && NoRenderModule.hideBobber(b, x, y, z)) cir.setReturnValue(false);
    }
}
