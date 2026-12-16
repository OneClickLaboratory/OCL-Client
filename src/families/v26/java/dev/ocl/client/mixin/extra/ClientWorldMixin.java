package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.WorldEnvModule;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Возвращает локальное время сразу после того, как клиент принял время сервера. */
@Mixin(ClientLevel.class)
public class ClientWorldMixin {
    @Inject(method = "setTimeFromServer(J)V", at = @At("TAIL"), require = 0)
    private void ocl$keepLocalTime(long time, CallbackInfo ci) {
        WorldEnvModule.onServerTime((ClientLevel) (Object) this);
    }
}
