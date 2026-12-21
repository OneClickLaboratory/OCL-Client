package dev.ocl.client.mixin;

import dev.ocl.client.module.hud.PotionHud;
import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.module.render.CrosshairModule;
import dev.ocl.client.module.render.NoRenderModule;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class InGameHudMixin {

    @Inject(method = "renderVignetteOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$vignette(CallbackInfo ci) {
        if (NoRenderModule.noVignette()) ci.cancel();
    }

    @Inject(method = "renderPortalOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$portal(CallbackInfo ci) {
        if (NoRenderModule.noPortal()) ci.cancel();
    }

    @Inject(method = "renderSpyglassOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$spyglass(CallbackInfo ci) {
        if (NoRenderModule.noSpyglass()) ci.cancel();
    }

    /** Тыква и порошковый снег рисуются через общий renderOverlay с разными текстурами. */
    @Inject(method = "renderOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$overlay(DrawContext context, Identifier texture, float opacity, CallbackInfo ci) {
        String path = texture.getPath();
        if (path.contains("pumpkinblur") && NoRenderModule.noPumpkin()) ci.cancel();
        else if (path.contains("powder_snow") && NoRenderModule.noSnow()) ci.cancel();
    }

    /** Свой прицел заменяет ванильный. */
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$crosshair(CallbackInfo ci) {
        if (CrosshairModule.hidesVanilla()) ci.cancel();
    }

    /** ArmorDamage: число прочности поверх иконки брони в хотбаре. */
    @Inject(method = "renderHotbarItem", at = @At("TAIL"), require = 0)
    private void ocl$armorDurability(DrawContext context, int x, int y, RenderTickCounter tickCounter,
                                     PlayerEntity player, ItemStack stack, int seed, CallbackInfo ci) {
        ArmorDamageModule.drawItemDurability(context, stack, x, y);
    }

    /** Настройка «Скрыть HUD эффектов Minecraft» в модуле «Эффекты». */
    @Inject(method = "renderStatusEffectOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$hideVanillaEffects(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        if (PotionHud.hidesVanillaHud()) ci.cancel();
    }
}
