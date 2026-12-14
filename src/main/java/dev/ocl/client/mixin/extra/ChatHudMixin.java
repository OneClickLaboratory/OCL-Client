package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ChatToolsModule;
import dev.ocl.client.module.misc.MacrosModule;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ChatHud.class)
public abstract class ChatHudMixin {
    @Shadow @Final private List<ChatHudLine> messages;
    @Shadow protected abstract void refresh();

    private boolean ocl$busy;

    @Inject(method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$chat(Text text, MessageSignatureData sig, MessageIndicator indicator, CallbackInfo ci) {
        if (ocl$busy) return;
        try {
            dev.ocl.client.module.render.ChatBubblesModule.onMessage(text.getString());
            dev.ocl.client.module.misc.AutoLoginModule.onChat(text.getString());
            MacrosModule.onIncoming(text.getString());
            dev.ocl.client.script.ScriptManager.onChat(text.getString());
            ChatToolsModule m = ChatToolsModule.INSTANCE;
            if (m == null || !m.isEnabled()) return;
            Text t = m.filter(text);
            if (t == null) { ci.cancel(); return; }
            int count = m.nextCount(t.getString());
            if (count > 1) {
                if (messages.isEmpty()) {
                    count = 1;
                    m.resetStack();
                } else {
                    messages.remove(0);
                    refresh();
                }
            }
            Text out = m.decorate(t, count);
            ocl$busy = true;
            try {
                ((ChatHud) (Object) this).addMessage(out, sig, indicator);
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
