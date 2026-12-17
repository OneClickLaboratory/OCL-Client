package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Считает ширину текста HUD с учётом выбранного шрифта/начертания/регистра,
 * чтобы фоны и центрирование не разъезжались.
 */
@Mixin(TextRenderer.class)
public class HudTextWidthMixin {
    @Inject(method = "getWidth(Ljava/lang/String;)I", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$widthString(String text, CallbackInfoReturnable<Integer> cir) {
        if (text == null || text.indexOf('\u00A7') >= 0) return;
        Module m = HudStyleRuntime.current();
        if (m == null || !m.hudHasFontStyle()) return;
        Text styled = HudStyleRuntime.styleText(Text.literal(text), m);
        cir.setReturnValue(((TextRenderer) (Object) this).getWidth(styled.asOrderedText()));
    }

    @Inject(method = "getWidth(Lnet/minecraft/text/StringVisitable;)I", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$widthVisitable(StringVisitable text, CallbackInfoReturnable<Integer> cir) {
        Module m = HudStyleRuntime.current();
        if (m == null || !(text instanceof Text t) || !m.hudHasFontStyle()) return;
        Text styled = HudStyleRuntime.styleText(t, m);
        cir.setReturnValue(((TextRenderer) (Object) this).getWidth(styled.asOrderedText()));
    }
}
