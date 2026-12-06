package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ChatToolsModule;
import dev.ocl.client.util.CoordsMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Чат+: контекстное меню над координатами (ПКМ). [1.21.11: без перехвата клика — сигнатура mouseClicked изменилась, ChatHud.getTextStyleAt убран] */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {

    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void ocl$coordsRender(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        CoordsMenu.render(ctx, (ChatScreen) (Object) this, mouseX, mouseY);
    }

    @Inject(method = "removed", at = @At("HEAD"), require = 0)
    private void ocl$coordsClose(CallbackInfo ci) { CoordsMenu.close(); }
}
