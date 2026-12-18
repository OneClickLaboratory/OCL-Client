package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.LangSearchIndex;
import net.minecraft.client.resource.language.LanguageManager;
import net.minecraft.resource.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Сбрасываем кэш мультиязычного поиска при перезагрузке ресурсов/языка. */
@Mixin(LanguageManager.class)
public class LanguageManagerMixin {
    @Inject(method = "reload", at = @At("HEAD"), require = 0)
    private void ocl$invalidateLangSearch(ResourceManager manager, CallbackInfo ci) {
        LangSearchIndex.invalidate();
    }
}
