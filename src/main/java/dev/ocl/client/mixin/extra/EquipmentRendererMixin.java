package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.equipment.EquipmentRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * Окраска надетой брони по прочности (ArmorDamage), Yarn 1.21.4.
 * render(LayerType, RegistryKey, Model, ItemStack, MatrixStack, VertexConsumerProvider, int[, Identifier]) — рисует слои брони,
 * цвет каждого слоя даёт private static getDyeColor(EquipmentModel.Layer, int).
 */
@Mixin(EquipmentRenderer.class)
public class EquipmentRendererMixin {

    /** Запоминаем стек брони, которая сейчас рисуется (обе перегрузки render). */
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, require = 0)
    private ItemStack ocl$captureStack(ItemStack stack) {
        ArmorDamageModule.currentWorn = stack;
        return dev.ocl.client.module.render.FakeTrimModule.apply(stack);
    }

    /** Прозрачная броня игрока: слои брони рисуются полупрозрачным слоем (см. ArmorVisibilityModule). */
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, require = 0)
    private VertexConsumerProvider ocl$fadeProvider(VertexConsumerProvider p) {
        return PulseTrimsModule.wrapProvider(ArmorVisibilityModule.wrap(p));
    }

    /** Цвет слоя умножается на цвет прочности. Нулевой цвет (слой пропускается) не трогаем. */
    @Inject(method = "getDyeColor", at = @At("RETURN"), cancellable = true, require = 0)
    private static void ocl$tint(@Coerce Object layer, int dyeColor, CallbackInfoReturnable<Integer> cir) {
        int c = cir.getReturnValueI();
        if (c == 0) return;
        // «Цвет брони» важнее окраски по прочности
        cir.setReturnValue(dev.ocl.client.module.render.ArmorColorModule.active
                ? dev.ocl.client.module.render.ArmorColorModule.tint(c)
                : ArmorDamageModule.tintWorn(c));
    }
}
