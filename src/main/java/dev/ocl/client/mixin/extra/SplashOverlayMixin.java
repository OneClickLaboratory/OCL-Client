package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.OclSplash;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.SplashOverlay;
import net.minecraft.resource.ResourceReload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.function.Consumer;

/** Заменяет красный экран Mojang на загрузочный экран OCL-Client. Если что-то пойдёт не так — работает ванильный. */
@Mixin(SplashOverlay.class)
public abstract class SplashOverlayMixin {
    @Unique
    private OclSplash ocl$splash;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ocl$init(MinecraftClient client, ResourceReload monitor,
                          Consumer<Optional<Throwable>> exceptionHandler, boolean reloading, CallbackInfo ci) {
        this.ocl$splash = new OclSplash(client, monitor, exceptionHandler, reloading);
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void ocl$render(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        OclSplash s = this.ocl$splash;
        if (s == null || s.isBroken()) return;
        if (s.render(context, mouseX, mouseY, delta)) ci.cancel();
    }
}
