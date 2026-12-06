package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.world.item.ItemStack;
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
@Mixin(EquipmentLayerRenderer.class)
public class EquipmentRendererMixin {

    /** Запоминаем стек брони, которая сейчас рисуется (обе перегрузки render). */
    @ModifyVariable(method = "renderLayers", at = @At("HEAD"), argsOnly = true, require = 0)
    private ItemStack ocl$captureStack(ItemStack stack) {
        ArmorDamageModule.currentWorn = stack;
        return dev.ocl.client.module.render.FakeTrimModule.apply(stack);
    }

    /** Прозрачная броня игрока: слои брони рисуются полупрозрачным слоем (см. ArmorVisibilityModule). */
    @ModifyVariable(method = "renderLayers", at = @At("HEAD"), argsOnly = true, require = 0)
    private MultiBufferSource ocl$fadeProvider(MultiBufferSource p) {
        return PulseTrimsModule.wrapProvider(ArmorVisibilityModule.wrap(p));
    }

    /** Цвет слоя умножается на цвет прочности. Нулевой цвет (слой пропускается) не трогаем. */
    @Inject(method = "getColorForLayer", at = @At("RETURN"), cancellable = true, require = 0)
    private static void ocl$tint(@Coerce Object layer, int dyeColor, CallbackInfoReturnable<Integer> cir) {
        int c = cir.getReturnValueI();
        if (c == 0) return;
        cir.setReturnValue(ArmorDamageModule.tintWorn(c));
    }
}
