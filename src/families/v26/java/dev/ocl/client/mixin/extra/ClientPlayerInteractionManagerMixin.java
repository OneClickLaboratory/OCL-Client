package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.player.DropGuardModule;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class ClientPlayerInteractionManagerMixin {
    /** Защита выброса: Ctrl+Q по слоту и клик вне окна инвентаря. */
    @Inject(method = "handleInventoryMouseClick", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$dropGuard(int syncId, int slotId, int button, ClickType actionType, Player player, CallbackInfo ci) {
        if (DropGuardModule.blocksClick(slotId, actionType, player)) ci.cancel();
    }
}
