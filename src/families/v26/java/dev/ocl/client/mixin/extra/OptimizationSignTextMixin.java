package dev.ocl.client.mixin.extra;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ocl.client.module.render.OptimizationModule;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSignRenderer.class)
public abstract class OptimizationSignTextMixin {
    /** Optimization: текст на табличках рисуется только вблизи (радиус задаётся в настройках). */
    @Inject(method = "submitSignText", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$signText(BlockPos pos, SignText text, PoseStack matrices, MultiBufferSource vcp,
                              int light, int lineHeight, int lineWidth, boolean front, CallbackInfo ci) {
        if (OptimizationModule.cullSignText(pos)) ci.cancel();
    }
}
