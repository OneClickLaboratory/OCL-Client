package dev.ocl.client.mixin;

import dev.ocl.client.module.player.DropGuardModule;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Перехват выкидывания предметов. В 1.21.4 весь клавиатурный дроп (Q — один предмет,
 * Ctrl+Q — весь стак) идёт через ClientPlayerEntity.dropSelectedItem.
 * Если DropGuardModule решает заблокировать выброс — метод не выполняется.
 */
@Mixin(ClientPlayerEntity.class)
public abstract class DropGuardMixin {

    @Inject(method = "dropSelectedItem", at = @At("HEAD"), cancellable = true)
    private void ocl$dropSelectedItem(boolean dropEntire, CallbackInfoReturnable<Boolean> ci) {
        if (DropGuardModule.INSTANCE != null && DropGuardModule.INSTANCE.interceptDrop(dropEntire)) ci.cancel();
    }
}
