package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.pvp.PvpSafeModule;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPacketListener.class)
public abstract class PvpSafeCommandMixin {
    /** PvpSafe: обычная отправка команды из чата. */
    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$holdChatCommand(String command, CallbackInfo ci) {
        if (PvpSafeModule.holdBack(command)) ci.cancel();
    }

    /** PvpSafe: запасной путь отправки (команды с подписью). */
    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$holdCommand(String command, CallbackInfoReturnable<Boolean> cir) {
        if (PvpSafeModule.holdBack(command)) cir.setReturnValue(false);
    }
}
