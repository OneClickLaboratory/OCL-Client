package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.OptimizationModule;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class OptimizationBlockEntityMixin {
    /** Optimization: сундуки, таблички, головы и флаги дальше заданного расстояния не рисуются. */
    @Inject(method = "render(Lnet/minecraft/block/entity/BlockEntity;FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$cull(BlockEntity be, float tickDelta, MatrixStack matrices, VertexConsumerProvider vcp, CallbackInfo ci) {
        if (OptimizationModule.cullBlockEntity(be)) ci.cancel();
    }
}
