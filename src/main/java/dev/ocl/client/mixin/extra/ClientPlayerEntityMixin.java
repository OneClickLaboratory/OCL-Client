package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.player.DropGuardModule;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPlayerEntity.class)
public abstract class ClientPlayerEntityMixin {
    /** Защита выброса: клавиша Q / Ctrl+Q над хотбаром. */
    @Inject(method = "dropSelectedItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$dropGuard(boolean entireStack, CallbackInfoReturnable<Boolean> cir) {
        DropGuardModule g = DropGuardModule.INSTANCE;
        if (g == null) return;
        ClientPlayerEntity self = (ClientPlayerEntity) (Object) this;
        if (!g.allowDrop(self.getMainHandStack(), "hotbar")) cir.setReturnValue(false);
    }
}
