package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.EnchantGlintModule;
import net.minecraft.client.render.RenderPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Цвет блеска зачарований: после настройки слоя блеска подменяем текстуру и цвет, после отрисовки возвращаем.
 * Хук стоит на RenderPhase, потому что startDrawing/endDrawing слоя унаследованы оттуда; для самого слоя (this instanceof RenderLayer)
 * это срабатывает уже после всех его фаз.
 */
@Mixin(RenderPhase.class)
public abstract class GlintDrawMixin {
    @Inject(method = "startDrawing", at = @At("RETURN"), require = 0)
    private void ocl$glintStart(CallbackInfo ci) { EnchantGlintModule.onStart(this); }

    @Inject(method = "endDrawing", at = @At("RETURN"), require = 0)
    private void ocl$glintEnd(CallbackInfo ci) { EnchantGlintModule.onEnd(this); }
}
