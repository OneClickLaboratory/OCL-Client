package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.EnchantGlintModule;
import dev.ocl.client.module.render.GlowItemsModule;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Предмет в руке от первого лица: цвет блеска по зачарованиям этого предмета. */
@Mixin(HeldItemRenderer.class)
public class HeldItemGlintMixin {
    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), require = 0)
    private void ocl$glintBegin(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                                float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                                VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        EnchantGlintModule.beginHeld(item);
        GlowItemsModule.heldBegin(item);
    }

    @Inject(method = "renderFirstPersonItem", at = @At("RETURN"), require = 0)
    private void ocl$glintEnd(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                              float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                              VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        EnchantGlintModule.endHeld(vertexConsumers);
        GlowItemsModule.heldEnd();
    }

    /** Источники света в руке: буферы рисуются с подсветкой (GlowItemsModule). */
    @ModifyVariable(method = "renderFirstPersonItem", at = @At("HEAD"), argsOnly = true, require = 0)
    private VertexConsumerProvider ocl$heldLight(VertexConsumerProvider p) {
        return GlowItemsModule.wrapHeld(p);
    }
}
