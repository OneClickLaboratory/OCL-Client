package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.pvp.HitShiftModule;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class HitShiftAttackMixin {
    /** HitShift: в момент удара запоминаем, был ли он критическим (до самого удара). */
    @Inject(method = "attackEntity", at = @At("HEAD"), require = 0)
    private void ocl$hitShift(PlayerEntity player, Entity target, CallbackInfo ci) {
        HitShiftModule.onAttack(player, target);
    }
}
