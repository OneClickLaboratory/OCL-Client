package dev.ocl.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ocl.client.module.pvp.ShieldStatusHud;
import dev.ocl.client.module.render.InspectAnimationsModule;
import dev.ocl.client.module.render.ViewModelModule;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public class HeldItemRendererMixin {

    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
    private void ocl$begin(AbstractClientPlayer player, float tickDelta, float pitch, InteractionHand hand,
                           float swingProgress, ItemStack item, float equipProgress, PoseStack matrices,
                           SubmitNodeCollector vertexConsumers, int light, CallbackInfo ci) {
        ViewModelModule.begin(hand, player, matrices);
        try { InspectAnimationsModule.begin(hand, player, item, matrices); } catch (Throwable ignored) {}
        try { dev.ocl.client.anim.AnimHooks.handBegin(hand, player, item, matrices); } catch (Throwable ignored) {}
        ShieldStatusHud.heldBegin(item);
    }

    @Inject(method = "renderArmWithItem", at = @At("RETURN"))
    private void ocl$end(AbstractClientPlayer player, float tickDelta, float pitch, InteractionHand hand,
                         float swingProgress, ItemStack item, float equipProgress, PoseStack matrices,
                         SubmitNodeCollector vertexConsumers, int light, CallbackInfo ci) {
        try { dev.ocl.client.anim.AnimHooks.handEnd(matrices); } catch (Throwable ignored) {}
        try { InspectAnimationsModule.end(matrices); } catch (Throwable ignored) {}
        ViewModelModule.end(matrices);
        ShieldStatusHud.heldEnd();
    }

    /** Канал анимаций vanilla.swing: ослабляет, выключает или усиливает ванильный взмах руки (4-й аргумент float). */
    @ModifyVariable(method = "renderArmWithItem", at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private float ocl$animSwing(float swingProgress) {
        try { return dev.ocl.client.anim.AnimEngine.vanillaSwing(swingProgress); } catch (Throwable t) { return swingProgress; }
    }

    /** Канал анимаций vanilla.equip: то же для подъёма предмета при смене слота. */
    @ModifyVariable(method = "renderArmWithItem", at = @At("HEAD"), argsOnly = true, ordinal = 3, require = 0)
    private float ocl$animEquip(float equipProgress) {
        try { return dev.ocl.client.anim.AnimEngine.vanillaEquip(equipProgress); } catch (Throwable t) { return equipProgress; }
    }
}
