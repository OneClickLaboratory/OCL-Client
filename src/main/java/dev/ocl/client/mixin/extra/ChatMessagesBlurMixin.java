package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.StreamerModeModule;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.util.ChatMessages;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Streamer mode: помечает момент, когда игра строит строки чата, — размытие применяется только к ним. */
@Mixin(ChatMessages.class)
public abstract class ChatMessagesBlurMixin {
    @Inject(method = "breakRenderedChatMessageLines", at = @At("HEAD"), require = 0)
    private static void ocl$chatBegin(StringVisitable message, int width, TextRenderer textRenderer,
                                      CallbackInfoReturnable<List<OrderedText>> cir) {
        StreamerModeModule.buildingChat = true;
    }

    @Inject(method = "breakRenderedChatMessageLines", at = @At("RETURN"), require = 0)
    private static void ocl$chatEnd(StringVisitable message, int width, TextRenderer textRenderer,
                                    CallbackInfoReturnable<List<OrderedText>> cir) {
        StreamerModeModule.buildingChat = false;
    }
}
