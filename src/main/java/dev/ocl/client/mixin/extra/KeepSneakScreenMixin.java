package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.movement.KeepSneakModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Сохранение приседа при открытии/закрытии инвентаря и сундуков. */
@Mixin(MinecraftClient.class)
public abstract class KeepSneakScreenMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), require = 0)
    private void ocl$keepSneakBeforeSetScreen(Screen screen, CallbackInfo ci) {
        MinecraftClient self = (MinecraftClient) (Object) this;
        KeepSneakModule.beforeScreen(self, self.currentScreen, screen);
    }

    @Inject(method = "setScreen", at = @At("RETURN"), require = 0)
    private void ocl$keepSneakAfterSetScreen(Screen screen, CallbackInfo ci) {
        MinecraftClient self = (MinecraftClient) (Object) this;
        KeepSneakModule.afterScreen(self, screen);
    }
}
