package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.player.DropGuardModule;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class ClientPlayerEntityMixin {
    /** Защита выброса: клавиша Q / Ctrl+Q над хотбаром. */
    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$dropGuard(boolean entireStack, CallbackInfoReturnable<Boolean> cir) {
        DropGuardModule g = DropGuardModule.INSTANCE;
        if (g == null) return;
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (!g.allowDrop(self.getMainHandItem(), "hotbar")) cir.setReturnValue(false);
    }
}
