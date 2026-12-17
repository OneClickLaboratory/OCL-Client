package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ChatCorrectorModule;
import dev.ocl.client.module.misc.ChatToolsModule;
import dev.ocl.client.util.CoordsMenu;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.text.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Чат+: контекстное меню над координатами (ПКМ). */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    private boolean ocl$correctingCommand;

    /** Chat Corrector: .ызфцт -> /spawn (и вообще любые команды через точку / русскую раскладку). */
    @Inject(method = "sendMessage", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$correctChatCommand(String message, boolean addToHistory, CallbackInfo ci) {
        if (ocl$correctingCommand) return;
        try {
            ChatCorrectorModule m = ChatCorrectorModule.INSTANCE;
            if (m == null || !m.isEnabled()) return;
            ChatScreen self = (ChatScreen) (Object) this;
            String normalized = self.normalize(message);
            String corrected = m.correctInput(normalized);
            if (corrected == null || corrected.equals(normalized)) return;
            ocl$correctingCommand = true;
            try {
                self.sendMessage(corrected, addToHistory);
            } finally {
                ocl$correctingCommand = false;
            }
            m.showCorrection(normalized, corrected);
            ci.cancel();
        } catch (Throwable t) {
            ocl$correctingCommand = false;
            t.printStackTrace();
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$coordsClick(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        try {
            ChatScreen self = (ChatScreen) (Object) this;
            if (CoordsMenu.isOpen()) {
                if (CoordsMenu.click(self, mouseX, mouseY, button)) cir.setReturnValue(true);
                return;
            }
            if (button != 1) return;
            ChatToolsModule m = ChatToolsModule.INSTANCE;
            if (m == null || !m.isEnabled() || !m.coordActions()) return;
            Style s = MinecraftClient.getInstance().inGameHud.getChatHud().getTextStyleAt(mouseX, mouseY);
            int[] c = CoordsMenu.fromStyle(s);
            if (c != null) {
                CoordsMenu.openAt(c, (int) mouseX, (int) mouseY);
                cir.setReturnValue(true);
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void ocl$coordsRender(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        CoordsMenu.render(ctx, (ChatScreen) (Object) this, mouseX, mouseY);
    }

    @Inject(method = "removed", at = @At("HEAD"), require = 0)
    private void ocl$coordsClose(CallbackInfo ci) { CoordsMenu.close(); }
}
