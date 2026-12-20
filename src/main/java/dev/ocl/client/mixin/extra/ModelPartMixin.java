package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.pvp.ShieldStatusHud;
import net.minecraft.client.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ModelPart.class)
public class ModelPartMixin {
    /** Прозрачность щита в руке: умножает альфу цвета деталей щита (только внутри ShieldModelRenderer). */
    @ModifyVariable(method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumer;III)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private int ocl$shieldAlpha(int color) {
        return ShieldStatusHud.shieldTint(color);
    }
}
