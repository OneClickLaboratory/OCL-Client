package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ReplayModModule;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Конец кадра: здесь ReplayMod снимает «всё окно» вместе с меню и инвентарём. */
@Mixin(GameRenderer.class)
public class GameRendererFrameMixin {
    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void ocl$frameEnd(RenderTickCounter tickCounter, boolean tick, CallbackInfo ci) {
        ReplayModModule r = ReplayModModule.INSTANCE;
        if (r != null) r.captureWindow();
        dev.ocl.client.multi.MultiInstanceManager.onFrameEnd();
    }
}
