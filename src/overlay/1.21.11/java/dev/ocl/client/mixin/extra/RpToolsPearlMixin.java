package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.RpToolsModule;
import dev.ocl.client.util.RpToolsScaleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.FlyingItemEntityRenderer;
import net.minecraft.client.render.entity.state.FlyingItemEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.11: большая жемчужина Края в полёте. */
@Mixin(FlyingItemEntityRenderer.class)
public class RpToolsPearlMixin {
    private static final String UPDATE = "updateRenderState(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/entity/state/FlyingItemEntityRenderState;F)V";
    private static final String RENDER = "render(Lnet/minecraft/client/render/entity/state/FlyingItemEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V";

    @Inject(method = UPDATE, at = @At("RETURN"), require = 0)
    private void ocl$update(Entity entity, FlyingItemEntityRenderState state, float tickDelta, CallbackInfo ci) {
        float scale = 1f;
        if (entity instanceof EnderPearlEntity pearl && RpToolsModule.pearlActive()) {
            if (!RpToolsModule.pearlOnlyEnemies()) {
                scale = RpToolsModule.pearlFactor();
            } else {
                Entity owner = pearl.getOwner();
                if (owner instanceof PlayerEntity && owner != MinecraftClient.getInstance().player) {
                    scale = RpToolsModule.pearlFactor();
                }
            }
        }
        ((RpToolsScaleState) state).ocl$rpScale(scale);
    }

    @Inject(method = RENDER, at = @At("HEAD"), require = 0)
    private void ocl$renderBegin(FlyingItemEntityRenderState state, MatrixStack matrices,
                                 OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        float scale = ((RpToolsScaleState) state).ocl$rpScale();
        if (scale != 1f) {
            matrices.push();
            matrices.scale(scale, scale, scale);
        }
    }

    @Inject(method = RENDER, at = @At("RETURN"), require = 0)
    private void ocl$renderEnd(FlyingItemEntityRenderState state, MatrixStack matrices,
                               OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        if (((RpToolsScaleState) state).ocl$rpScale() != 1f) matrices.pop();
    }
}
