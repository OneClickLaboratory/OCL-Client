package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.NoRenderModule;
import dev.ocl.client.module.render.OptimizationModule;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class OptimizationEntityMixin {
    /** Optimization: сущность не рисуется, если она за стеной или слишком далеко. */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$cull(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof FishingBobberEntity fb && NoRenderModule.hideBobber(fb, x, y, z)) { cir.setReturnValue(false); return; }
        if (OptimizationModule.cullEntity(entity)) cir.setReturnValue(false);
    }
}
