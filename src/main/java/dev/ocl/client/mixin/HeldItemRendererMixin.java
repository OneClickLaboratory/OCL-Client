package dev.ocl.client.mixin;

import dev.ocl.client.module.pvp.ShieldStatusHud;
import dev.ocl.client.module.render.RpToolsModule;
import dev.ocl.client.module.render.ViewModelModule;
import dev.ocl.client.util.ShieldAlpha;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public class HeldItemRendererMixin {

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"))
    private void ocl$begin(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                           float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                           VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        ViewModelModule.begin(hand, player, matrices);
        try { dev.ocl.client.anim.AnimHooks.handBegin(hand, player, item, matrices); } catch (Throwable ignored) {}
        ShieldStatusHud.heldBegin(item);
    }

    @Inject(method = "renderFirstPersonItem", at = @At("RETURN"))
    private void ocl$end(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                         float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                         VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        try { dev.ocl.client.anim.AnimHooks.handEnd(matrices); } catch (Throwable ignored) {}
        ViewModelModule.end(matrices);
        ShieldStatusHud.heldEnd();
    }

    /** Прозрачность щита в руке (RP tools): слой щита подменяется на полупрозрачный. */
    @ModifyVariable(method = "renderFirstPersonItem", at = @At("HEAD"), argsOnly = true, require = 0)
    private VertexConsumerProvider ocl$shieldAlphaProvider(VertexConsumerProvider provider) {
        if (provider == null || !RpToolsModule.shieldTranslucent()) return provider;
        return ShieldAlpha.wrap(provider);
    }

    /** Канал анимаций vanilla.swing: ослабляет, выключает или усиливает ванильный взмах руки (4-й аргумент float). */
    @ModifyVariable(method = "renderFirstPersonItem", at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private float ocl$animSwing(float swingProgress) {
        try { return dev.ocl.client.anim.AnimEngine.vanillaSwing(swingProgress); } catch (Throwable t) { return swingProgress; }
    }

    /** Канал анимаций vanilla.equip: то же для подъёма предмета при смене слота. */
    @ModifyVariable(method = "renderFirstPersonItem", at = @At("HEAD"), argsOnly = true, ordinal = 3, require = 0)
    private float ocl$animEquip(float equipProgress) {
        try { return dev.ocl.client.anim.AnimEngine.vanillaEquip(equipProgress); } catch (Throwable t) { return equipProgress; }
    }
}
