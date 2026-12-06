package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.pvp.ShieldStatusHud;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.object.equipment.ShieldModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Model.class)
public class ModelMixin {
    /** Окраска щита в руке (модуль «Щит»): цвет модели щита умножается на зелёный/красный. */
    @ModifyVariable(method = "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private int ocl$shieldColor(int color) {
        if (ShieldStatusHud.heldShield && (Object) this instanceof ShieldModel) {
            int t = ShieldStatusHud.heldTint();
            if (t != -1) return t;
        }
        return ArmorVisibilityModule.fade(color);
    }
}
