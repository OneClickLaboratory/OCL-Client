package dev.ocl.client.mixin;

import net.minecraft.client.render.command.OrderedRenderCommandQueue;

import dev.ocl.client.module.pvp.ShieldStatusHud;
import dev.ocl.client.module.render.InspectAnimationsModule;
import dev.ocl.client.module.render.ViewModelModule;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public class HeldItemRendererMixin {

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"))
    private void ocl$begin(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                           float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                           OrderedRenderCommandQueue vertexConsumers, int light, CallbackInfo ci) {
        ViewModelModule.begin(hand, player, matrices);
        try { InspectAnimationsModule.begin(hand, player, item, matrices); } catch (Throwable ignored) {}
        try { dev.ocl.client.anim.AnimHooks.handBegin(hand, player, item, matrices); } catch (Throwable ignored) {}
        ShieldStatusHud.heldBegin(item);
    }

    @Inject(method = "renderFirstPersonItem", at = @At("RETURN"))
    private void ocl$end(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                         float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                         OrderedRenderCommandQueue vertexConsumers, int light, CallbackInfo ci) {
        try { dev.ocl.client.anim.AnimHooks.handEnd(matrices); } catch (Throwable ignored) {}
        try { InspectAnimationsModule.end(matrices); } catch (Throwable ignored) {}
        ViewModelModule.end(matrices);
        ShieldStatusHud.heldEnd();
    }
}
