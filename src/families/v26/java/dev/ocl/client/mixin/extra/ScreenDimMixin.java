package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.hud.InterfaceOpacityModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Затемнение мира за ванильными экранами (инвентарь, меню паузы, настройки...): множитель из «Прозрачность интерфейса». */
@Mixin(Screen.class)
public abstract class ScreenDimMixin {
    @Shadow public int width;
    @Shadow public int height;

    private static int scale(int argb, float f) {
        int a = Math.round(((argb >>> 24) & 255) * f);
        return (Math.max(0, Math.min(255, a)) << 24) | (argb & 0xFFFFFF);
    }

    @Inject(method = "renderTransparentBackground", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$dim(GuiGraphicsExtractor context, CallbackInfo ci) {
        float f = InterfaceOpacityModule.dim();
        if (f >= 0.999f) return;
        ci.cancel();
        if (f <= 0.001f) return;
        // те же цвета, что в самой игре: 0xC0101010 → 0xD0101010
        context.fillGradient(0, 0, width, height, scale(0xC0101010, f), scale(0xD0101010, f));
    }
}
