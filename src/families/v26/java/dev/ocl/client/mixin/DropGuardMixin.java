package dev.ocl.client.mixin;

import dev.ocl.client.module.player.DropGuardModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Перехват выкидывания предметов: Q (dropSelectedItem) и клики по слотам (THROW, PICKUP вне окна).
 * Если DropGuardModule решает заблокировать выброс — оригинальный метод не выполняется.
 */
@Mixin(LocalPlayer.class)
public abstract class DropGuardMixin {

    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
    private void ocl$dropSelectedItem(boolean dropEntire, CallbackInfoReturnable<Boolean> ci) {
        DropGuardModule g = DropGuardModule.INSTANCE;
        if (g == null || !g.isEnabled() || DropGuardModule.bypass) return;
        LocalPlayer self = (LocalPlayer)(Object)this;
        AbstractContainerMenu h = self.containerMenu;
        if (h == null) return;
        ItemStack stack = self.getMainHandItem();
        if (stack != null && !stack.isEmpty() && !g.allowDrop(stack, "Q")) ci.cancel();
    }

    @Inject(method = "handleSlotAction", at = @At("HEAD"), cancellable = true)
    private void ocl$handleSlotAction(int slotId, int button, ClickType type, net.minecraft.world.entity.player.Player player, CallbackInfoReturnable<ItemStack> ci) {
        if (DropGuardModule.blocksClick(slotId, type, player)) ci.cancel();
    }
}