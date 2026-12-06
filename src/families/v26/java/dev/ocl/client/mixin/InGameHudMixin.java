package dev.ocl.client.mixin;

import dev.ocl.client.module.render.CrosshairModule;
import dev.ocl.client.module.render.NoRenderModule;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class InGameHudMixin {

    @Inject(method = "renderVignette", at = @At("HEAD"), cancellable = true, require = 0)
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
    @Inject(method = "renderTextureOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$overlay(GuiGraphicsExtractor context, Identifier texture, float opacity, CallbackInfo ci) {
        String path = texture.getPath();
        if (path.contains("pumpkinblur") && NoRenderModule.noPumpkin()) ci.cancel();
        else if (path.contains("powder_snow") && NoRenderModule.noSnow()) ci.cancel();
    }

    /** Свой прицел заменяет ванильный. */
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$crosshair(CallbackInfo ci) {
        if (CrosshairModule.hidesVanilla()) ci.cancel();
    }
}
