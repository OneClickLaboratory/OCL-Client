package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorDamageModule;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public class ItemStackMixin {
    /** Плавный цвет полоски прочности (ArmorDamage). */
    @Inject(method = "getBarColor", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$barColor(CallbackInfoReturnable<Integer> cir) {
        int c = ArmorDamageModule.barColor((ItemStack) (Object) this);
        if (c >= 0) cir.setReturnValue(c);
    }
}
