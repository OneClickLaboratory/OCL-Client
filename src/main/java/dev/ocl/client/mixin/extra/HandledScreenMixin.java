package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ContainerPreviewModule;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HandledScreen.class)
public abstract class HandledScreenMixin {
    @Shadow protected Slot focusedSlot;

    @Inject(method = "drawMouseoverTooltip", at = @At("TAIL"), require = 0)
    private void ocl$preview(DrawContext context, int x, int y, CallbackInfo ci) {
        HandledScreen<?> self = (HandledScreen<?>) (Object) this;
        if (focusedSlot != null && focusedSlot.hasStack() && self.getScreenHandler().getCursorStack().isEmpty()) {
            ContainerPreviewModule.draw(context, focusedSlot.getStack(), x, y);
        }
    }
}
