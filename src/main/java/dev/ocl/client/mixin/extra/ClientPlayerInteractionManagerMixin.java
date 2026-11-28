package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.player.DropGuardModule;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    /** Защита выброса: Ctrl+Q по слоту и клик вне окна инвентаря. */
    @Inject(method = "clickSlot", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$dropGuard(int syncId, int slotId, int button, SlotActionType actionType, PlayerEntity player, CallbackInfo ci) {
        if (DropGuardModule.blocksClick(slotId, actionType, player)) ci.cancel();
    }
}
