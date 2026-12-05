package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ContainerPreviewModule;
import dev.ocl.client.module.misc.HighlighterModule;
import dev.ocl.client.module.render.ArmorDamageModule;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HandledScreen.class)
public abstract class HandledScreenMixin {
    @Shadow protected Slot focusedSlot;

    private boolean ocl$hovered() {
        HandledScreen<?> self = (HandledScreen<?>) (Object) this;
        return focusedSlot != null && focusedSlot.hasStack() && self.getScreenHandler().getCursorStack().isEmpty();
    }

    /** «Только превью»: обычную подсказку шалкера/карты не рисуем, вместо неё — превью. */
    @Inject(method = "drawMouseoverTooltip", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$onlyPreview(DrawContext context, int x, int y, CallbackInfo ci) {
        if (!ocl$hovered()) return;
        ItemStack s = focusedSlot.getStack();
        if (ContainerPreviewModule.takesOver(s)) {
            ContainerPreviewModule.draw(context, s, x, y);
            ci.cancel();
        }
    }

    @Inject(method = "drawMouseoverTooltip", at = @At("TAIL"), require = 0)
    private void ocl$preview(DrawContext context, int x, int y, CallbackInfo ci) {
        if (ocl$hovered() && !ContainerPreviewModule.takesOver(focusedSlot.getStack())) {
            ContainerPreviewModule.draw(context, focusedSlot.getStack(), x, y);
        }
    }

    /** ArmorDamage: цветная подсветка слота с бронёй под иконкой. */
    @Inject(method = "drawSlot", at = @At("HEAD"), require = 0)
    private void ocl$armorTint(DrawContext context, Slot slot, int oclMouseX, int oclMouseY, CallbackInfo ci) {
        HighlighterModule.drawSlot(context, slot);
        ArmorDamageModule.drawSlotTint(context, slot);
    }
}
