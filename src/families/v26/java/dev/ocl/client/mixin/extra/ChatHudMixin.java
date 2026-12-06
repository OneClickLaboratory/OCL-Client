package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ChatToolsModule;
import dev.ocl.client.module.misc.MacrosModule;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;

@Mixin(ChatComponent.class)
public abstract class ChatHudMixin {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow protected abstract void refreshTrimmedMessages();

    private boolean ocl$busy;

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$chat(Component text, MessageSignature sig, GuiMessageTag indicator, CallbackInfo ci) {
        if (ocl$busy) return;
        try {
            dev.ocl.client.module.render.ChatBubblesModule.onMessage(text.getString());
            MacrosModule.onIncoming(text.getString());
            dev.ocl.client.script.ScriptManager.onChat(text.getString());
            ChatToolsModule m = ChatToolsModule.INSTANCE;
            if (m == null || !m.isEnabled()) return;
            Component t = m.filter(text);
            if (t == null) { ci.cancel(); return; }
            int count = m.nextCount(t.getString());
            if (count > 1) {
                if (allMessages.isEmpty()) {
                    count = 1;
                    m.resetStack();
                } else {
                    allMessages.remove(0);
                    refreshTrimmedMessages();
                }
            }
            Component out = m.decorate(t, count);
            ocl$busy = true;
            try {
                ((ChatComponent) (Object) this).addMessage(out, sig, indicator);
            } finally {
                ocl$busy = false;
            }
            ci.cancel();
        } catch (Throwable e) {
            ocl$busy = false;
            e.printStackTrace();
        }
    }
}
