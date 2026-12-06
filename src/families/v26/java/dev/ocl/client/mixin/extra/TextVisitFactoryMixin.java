package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.StreamerModeModule;
import net.minecraft.util.StringDecomposer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(StringDecomposer.class)
public class TextVisitFactoryMixin {

    /** Единая точка, через которую проходит весь отображаемый текст игры. */
    @ModifyVariable(
            method = "iterateFormatted(Ljava/lang/String;ILnet/minecraft/network/chat/Style;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private static String ocl$streamer(String text) {
        return StreamerModeModule.mask(text);
    }
}
