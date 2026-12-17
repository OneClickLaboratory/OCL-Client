package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Применяет стиль HUD-элемента (реальный шрифт, начертание, регистр, цвет, тень, прозрачность)
 * ко всем вызовам отрисовки текста внутри его renderHud.
 */
@Mixin(DrawContext.class)
public class HudTextStyleMixin {
    private static final String DRAW_STRING = "drawText(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;IIIZ)I";
    private static final String DRAW_TEXT = "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/Text;IIIZ)I";
    private static final String DRAW_ORDERED = "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/OrderedText;IIIZ)I";

    /** Строковый overload переводим на Text, чтобы можно было задать реальный шрифт и начертание. */
    @Inject(method = DRAW_STRING, at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$redirectString(TextRenderer tr, String text, int x, int y, int color, boolean shadow,
                                    CallbackInfoReturnable<Integer> cir) {
        if (text == null) return;
        Module m = HudStyleRuntime.current();
        if (m == null || !m.hudHasTextStyle()) return;
        if (text.indexOf('\u00A7') >= 0) return; // строки с §-кодами оставляем стандартному рендеру
        cir.setReturnValue(((DrawContext) (Object) this).drawText(tr, Text.literal(text), x, y, color, shadow));
    }

    @ModifyVariable(method = DRAW_TEXT, at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private Text ocl$styleText(Text text) {
        Module m = HudStyleRuntime.current();
        return (m == null || text == null) ? text : HudStyleRuntime.styleText(text, m);
    }

    // Цвет и тень применяем только на конечном OrderedText-уровне, чтобы не применять их дважды
    @ModifyVariable(method = DRAW_ORDERED, at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private int ocl$color(int color) {
        Module m = HudStyleRuntime.current();
        return m == null ? color : HudStyleRuntime.applyColor(color, m);
    }

    @ModifyVariable(method = DRAW_ORDERED, at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private boolean ocl$shadow(boolean shadow) {
        Module m = HudStyleRuntime.current();
        return m == null ? shadow : HudStyleRuntime.applyShadow(shadow, m);
    }
}
