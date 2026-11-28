package dev.ocl.client.mixin;

import dev.ocl.client.module.player.DropGuardModule;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Перехват выкидывания предметов: Q (dropSelectedItem) и клики по слотам (THROW, PICKUP вне окна).
 * Если DropGuardModule решает заблокировать выброс — оригинальный метод не выполняется.
 */
@Mixin(ClientPlayerEntity.class)
public abstract class DropGuardMixin {

    @Inject(method = "dropSelectedItem", at = @At("HEAD"), cancellable = true)
    private void ocl$dropSelectedItem(boolean dropEntire, CallbackInfoReturnable<Boolean> ci) {
        DropGuardModule g = DropGuardModule.INSTANCE;
        if (g == null || !g.isEnabled() || DropGuardModule.bypass) return;
        ClientPlayerEntity self = (ClientPlayerEntity)(Object)this;
        ScreenHandler h = self.currentScreenHandler;
        if (h == null) return;
        ItemStack stack = self.getMainHandStack();
        if (stack != null && !stack.isEmpty() && !g.allowDrop(stack, "Q")) ci.cancel();
    }

    @Inject(method = "handleSlotAction", at = @At("HEAD"), cancellable = true)
    private void ocl$handleSlotAction(int slotId, int button, SlotActionType type, net.minecraft.entity.player.PlayerEntity player, CallbackInfoReturnable<ItemStack> ci) {
        if (DropGuardModule.blocksClick(slotId, type, player)) ci.cancel();
    }
}