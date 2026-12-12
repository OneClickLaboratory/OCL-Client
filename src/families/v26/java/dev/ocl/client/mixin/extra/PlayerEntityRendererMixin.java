package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.render.BackToolsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public class PlayerEntityRendererMixin {
    /** Помечаем состояние рендера: это ты сам — только на тебе рисуем бандану. */
    @Inject(method = "updateRenderState(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"), require = 0)
    private void ocl$markLocal(AbstractClientPlayer player, AvatarRenderState state, float tickDelta, CallbackInfo ci) {
        if (((Object) state) instanceof LocalFlag lf) {
            lf.oclSetLocal(player == Minecraft.getInstance().player);
            lf.oclSetColorKey(player.getUUID().hashCode());
        }
        try { BackToolsModule.capture(state, player); } catch (Throwable ignored) {}
    }
}
