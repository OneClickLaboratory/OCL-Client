package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.OptimizationModule;
import net.minecraft.block.entity.SignText;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.AbstractSignBlockEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSignBlockEntityRenderer.class)
public abstract class OptimizationSignTextMixin {
    /** Optimization: текст на табличках рисуется только вблизи (радиус задаётся в настройках). */
    @Inject(method = "renderText", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$signText(BlockPos pos, SignText text, MatrixStack matrices, VertexConsumerProvider vcp,
                              int light, int lineHeight, int lineWidth, boolean front, CallbackInfo ci) {
        if (OptimizationModule.cullSignText(pos)) ci.cancel();
    }
}
