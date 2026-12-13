package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.StreamerModeModule;
import net.minecraft.text.Style;
import net.minecraft.text.TextVisitFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(TextVisitFactory.class)
public class TextVisitFactoryMixin {

    /** Единая точка, через которую проходит весь отображаемый текст игры. */
    @ModifyVariable(
            method = "visitFormatted(Ljava/lang/String;ILnet/minecraft/text/Style;Lnet/minecraft/text/Style;Lnet/minecraft/text/CharacterVisitor;)Z",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private static String ocl$streamer(String text) {
        return StreamerModeModule.mask(text);
    }

    /** Размытие чата («Шум»): стиль начала строки и стиль после сброса (§r) — оба становятся «бегущими». */
    @ModifyVariable(
            method = "visitFormatted(Ljava/lang/String;ILnet/minecraft/text/Style;Lnet/minecraft/text/Style;Lnet/minecraft/text/CharacterVisitor;)Z",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private static Style ocl$chatBlurStart(Style style) {
        return StreamerModeModule.blurStyle(style);
    }

    @ModifyVariable(
            method = "visitFormatted(Ljava/lang/String;ILnet/minecraft/text/Style;Lnet/minecraft/text/Style;Lnet/minecraft/text/CharacterVisitor;)Z",
            at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
    private static Style ocl$chatBlurReset(Style style) {
        return StreamerModeModule.blurStyle(style);
    }
}
