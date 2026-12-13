package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.ChatBlur;
import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Streamer mode: настоящее гауссово размытие чата — см. ChatBlur. */
@Mixin(ChatHud.class)
public abstract class ChatHudBlurMixin {
    @Shadow
    public abstract void render(ChatHud.Backend drawer, int windowHeight, int currentTick, boolean expanded);

    @Inject(method = "render(Lnet/minecraft/client/gui/hud/ChatHud$Backend;IIZ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$gauss(ChatHud.Backend drawer, int windowHeight, int currentTick, boolean expanded, CallbackInfo ci) {
        if (ChatBlur.render(drawer, b -> this.render(b, windowHeight, currentTick, expanded))) ci.cancel();
    }
}
