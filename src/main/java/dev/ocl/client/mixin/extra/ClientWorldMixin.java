package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.WorldEnvModule;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Возвращает локальное время сразу после того, как клиент принял время сервера.
 *
 * <p>Пакет времени приходит раз в секунду и применяется до тика мира. Если вернуть своё время
 * только перед рендером, освещение и небо успевают посчитаться по времени сервера — получается
 * короткое «мигание» дня. Здесь время подменяется обратно ещё до расчёта освещения.</p>
 */
@Mixin(ClientWorld.class)
public class ClientWorldMixin {
    @Inject(method = "setTime(JJZ)V", at = @At("TAIL"), require = 0)
    private void ocl$keepLocalTime(long time, long timeOfDay, boolean doDaylightCycle, CallbackInfo ci) {
        WorldEnvModule.onServerTime((ClientWorld) (Object) this);
    }
}
