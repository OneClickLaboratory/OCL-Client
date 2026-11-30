package dev.ocl.client.mixin.extra;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.ocl.client.module.hud.InterfaceOpacityModule;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Прозрачность окна инвентаря и контейнеров: фон окна рисуется в drawBackground(), вокруг него делаем сброс буфера
 * и ставим цвет с альфой. Предметы и подсказки рисуются позже и остаются непрозрачными.
 */
@Mixin(HandledScreen.class)
public abstract class HandledScreenFadeMixin {
    private static final String BG = "Lnet/minecraft/client/gui/screen/ingame/HandledScreen;drawBackground(Lnet/minecraft/client/gui/DrawContext;FII)V";

    @Inject(method = "render", at = @At(value = "INVOKE", target = BG, shift = At.Shift.BEFORE), require = 0)
    private void ocl$bgBefore(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        float f = InterfaceOpacityModule.window();
        if (f >= 0.999f) return;
        context.draw();
        RenderSystem.setShaderColor(1f, 1f, 1f, f);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = BG, shift = At.Shift.AFTER), require = 0)
    private void ocl$bgAfter(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        float f = InterfaceOpacityModule.window();
        if (f >= 0.999f) return;
        context.draw();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }
}
