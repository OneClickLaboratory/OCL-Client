package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.StreamerModeModule;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CommandSuggestions.class)
public abstract class StreamerPasswordMixin {
    @Shadow @Final EditBox input;

    /** Streamer mode: пароль после /login, /register и т.п. в поле чата рисуется звёздочками (длина не меняется). */
    @Inject(method = "formatChat", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$maskPassword(String original, int firstCharacterIndex, CallbackInfoReturnable<FormattedCharSequence> cir) {
        String masked = StreamerModeModule.maskPassword(input.getValue(), original, firstCharacterIndex);
        if (masked != null) cir.setReturnValue(FormattedCharSequence.forward(masked, Style.EMPTY));
    }
}
