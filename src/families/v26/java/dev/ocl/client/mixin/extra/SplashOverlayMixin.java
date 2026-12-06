package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.OclSplash;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;

/** Заменяет красный экран Mojang на загрузочный экран OCL-Client. Если что-то пойдёт не так — работает ванильный. */
@Mixin(LoadingOverlay.class)
public abstract class SplashOverlayMixin {
    @Unique
    private OclSplash ocl$splash;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ocl$init(Minecraft client, ReloadInstance monitor,
                          Consumer<Optional<Throwable>> exceptionHandler, boolean reloading, CallbackInfo ci) {
        this.ocl$splash = new OclSplash(client, monitor, exceptionHandler, reloading);
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void ocl$render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        OclSplash s = this.ocl$splash;
        if (s == null || s.isBroken()) return;
        if (s.render(context, mouseX, mouseY, delta)) ci.cancel();
    }
}
