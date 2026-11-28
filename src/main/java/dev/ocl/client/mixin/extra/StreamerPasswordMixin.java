package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.StreamerModeModule;
import net.minecraft.client.gui.screen.ChatInputSuggestor;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatInputSuggestor.class)
public abstract class StreamerPasswordMixin {
    @Shadow @Final TextFieldWidget textField;

    /** Streamer mode: пароль после /login, /register и т.п. в поле чата рисуется звёздочками (длина не меняется). */
    @Inject(method = "provideRenderText", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$maskPassword(String original, int firstCharacterIndex, CallbackInfoReturnable<OrderedText> cir) {
        String masked = StreamerModeModule.maskPassword(textField.getText(), original, firstCharacterIndex);
        if (masked != null) cir.setReturnValue(OrderedText.styledForwardsVisitedString(masked, Style.EMPTY));
    }
}
