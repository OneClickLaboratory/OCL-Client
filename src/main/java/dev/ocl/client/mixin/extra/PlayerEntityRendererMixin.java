package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.render.BackToolsModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
public class PlayerEntityRendererMixin {
    /** Помечаем состояние рендера: это ты сам — только на тебе рисуем бандану. */
    @Inject(method = "updateRenderState(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
            at = @At("TAIL"), require = 0)
    private void ocl$markLocal(AbstractClientPlayerEntity player, PlayerEntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (((Object) state) instanceof LocalFlag lf) {
            lf.oclSetLocal(player == MinecraftClient.getInstance().player);
            lf.oclSetColorKey(player.getUuid().hashCode());
        }
        try { BackToolsModule.capture(state, player); } catch (Throwable ignored) {}
    }
}
