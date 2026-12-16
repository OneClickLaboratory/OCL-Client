package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.FrameSyncModule;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * FrameSync: проверка перед отрисовкой кадра.
 *
 * <p>Если модуль включён и с прошлого нарисованного кадра не прошло достаточно
 * времени, отменяем {@code GameRenderer.render} — кадр не рисуется, а главный
 * цикл просто меняет буферы. Так же это сделано в SystemDLC.</p>
 */
@Mixin(GameRenderer.class)
public class FrameSyncMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$frameSync(RenderTickCounter tickCounter, boolean tick, CallbackInfo ci) {
        FrameSyncModule module = FrameSyncModule.INSTANCE;
        if (module != null && module.shouldSkipFrame()) ci.cancel();
    }
}
