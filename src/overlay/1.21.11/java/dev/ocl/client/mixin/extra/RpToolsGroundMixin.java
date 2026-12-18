package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.RpToolsModule;
import dev.ocl.client.util.RpToolsScaleState;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.11: размер выбранных предметов на полу. */
@Mixin(ItemEntityRenderer.class)
public class RpToolsGroundMixin {
    private static final String UPDATE = "updateRenderState(Lnet/minecraft/entity/ItemEntity;Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;F)V";
    private static final String RENDER = "render(Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V";

    @Inject(method = UPDATE, at = @At("RETURN"), require = 0)
    private void ocl$update(ItemEntity entity, ItemEntityRenderState state, float tickDelta, CallbackInfo ci) {
        ((RpToolsScaleState) state).ocl$rpScale(RpToolsModule.groundFactor(entity.getStack()));
    }

    @Inject(method = RENDER,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;translate(FFF)V", ordinal = 0, shift = At.Shift.AFTER),
            require = 0)
    private void ocl$renderBegin(ItemEntityRenderState state, MatrixStack matrices,
                                 OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        float scale = ((RpToolsScaleState) state).ocl$rpScale();
        if (scale != 1f) {
            matrices.push();
            matrices.scale(scale, scale, scale);
        }
    }

    @Inject(method = RENDER,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;pop()V", ordinal = 0, shift = At.Shift.BEFORE),
            require = 0)
    private void ocl$renderEnd(ItemEntityRenderState state, MatrixStack matrices,
                               OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        if (((RpToolsScaleState) state).ocl$rpScale() != 1f) matrices.pop();
    }
}
