package dev.ocl.client.mixin.extra;

import dev.ocl.client.gui.title.OclTitleScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.InactivityFpsLimiter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ванильный InactivityFpsLimiter режет FPS до 60 в любом меню вне мира
 * (OUT_OF_LEVEL_MENU), включая главное меню. Снимаем этот потолок на экране
 * главного меню, но оставляем ограничения для свёрнутого окна и AFK.
 */
@Mixin(InactivityFpsLimiter.class)
public class MenuFpsLimitMixin {
    @Shadow @Final private MinecraftClient client;
    @Shadow private int maxFps;

    @Inject(method = "update", at = @At("RETURN"), cancellable = true)
    private void ocl$uncapMenuFps(CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValueI() != 60) return;
        if (client.world != null) return;
        if (client.currentScreen instanceof OclTitleScreen || client.currentScreen instanceof TitleScreen) {
            cir.setReturnValue(maxFps);
        }
    }
}
