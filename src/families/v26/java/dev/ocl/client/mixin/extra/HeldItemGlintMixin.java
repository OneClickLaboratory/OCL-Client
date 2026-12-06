package dev.ocl.client.mixin.extra;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ocl.client.module.render.EnchantGlintModule;
import dev.ocl.client.module.render.GlowItemsModule;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Предмет в руке от первого лица: цвет блеска по зачарованиям этого предмета. */
@Mixin(ItemInHandRenderer.class)
public class HeldItemGlintMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), require = 0)
    private void ocl$glintBegin(AbstractClientPlayer player, float tickDelta, float pitch, InteractionHand hand,
                                float swingProgress, ItemStack item, float equipProgress, PoseStack matrices,
                                MultiBufferSource vertexConsumers, int light, CallbackInfo ci) {
        EnchantGlintModule.beginHeld(item);
        GlowItemsModule.heldBegin(item);
    }

    @Inject(method = "renderArmWithItem", at = @At("RETURN"), require = 0)
    private void ocl$glintEnd(AbstractClientPlayer player, float tickDelta, float pitch, InteractionHand hand,
                              float swingProgress, ItemStack item, float equipProgress, PoseStack matrices,
                              MultiBufferSource vertexConsumers, int light, CallbackInfo ci) {
        EnchantGlintModule.endHeld(vertexConsumers);
        GlowItemsModule.heldEnd();
    }

    /** Источники света в руке: буферы рисуются с подсветкой (GlowItemsModule). */
    @ModifyVariable(method = "renderArmWithItem", at = @At("HEAD"), argsOnly = true, require = 0)
    private MultiBufferSource ocl$heldLight(MultiBufferSource p) {
        return GlowItemsModule.wrapHeld(p);
    }
}
