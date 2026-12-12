package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.FakeTrimModule;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.entity.equipment.EquipmentRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * [1.21.11] EquipmentRenderer.render теперь принимает OrderedRenderCommandQueue вместо VertexConsumerProvider, поэтому
 * подмена буфера (старый ocl$fadeProvider) невозможна. Прозрачность: слой armorCutoutNoCull заменяется на armorTranslucent,
 * а альфа ставится в цвет слоя (getDyeColor).
 */
@Mixin(EquipmentRenderer.class)
public class EquipmentRendererMixin {

    /** Запоминаем стек брони (ArmorDamage) и подменяем его копией с Fake Trim. Обе перегрузки render. */
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, require = 0)
    private ItemStack ocl$captureStack(ItemStack stack) {
        ArmorDamageModule.currentWorn = stack;
        return FakeTrimModule.apply(stack);
    }

    /** Прозрачная броня: слой с текстурой брони -> armorTranslucent. */
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/RenderLayers;armorCutoutNoCull(Lnet/minecraft/util/Identifier;)Lnet/minecraft/client/render/RenderLayer;"),
            require = 0)
    private RenderLayer ocl$armorLayer(Identifier texture) {
        return ArmorVisibilityModule.translucent ? RenderLayers.armorTranslucent(texture) : RenderLayers.armorCutoutNoCull(texture);
    }

    /** Цвет слоя: прочность (ArmorDamage) + альфа прозрачности. Нулевой цвет (слой пропускается) не трогаем. */
    @Inject(method = "getDyeColor", at = @At("RETURN"), cancellable = true, require = 0)
    private static void ocl$tint(@Coerce Object layer, int dyeColor, CallbackInfoReturnable<Integer> cir) {
        int c = cir.getReturnValueI();
        if (c == 0) return;
        cir.setReturnValue(ArmorVisibilityModule.fade(dev.ocl.client.module.render.ArmorColorModule.active
                ? dev.ocl.client.module.render.ArmorColorModule.tint(c)
                : ArmorDamageModule.tintWorn(c)));
    }
}
