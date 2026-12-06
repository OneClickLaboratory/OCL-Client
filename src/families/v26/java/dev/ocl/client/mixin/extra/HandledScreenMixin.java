package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.misc.ContainerPreviewModule;
import dev.ocl.client.module.misc.HighlighterModule;
import dev.ocl.client.module.render.ArmorDamageModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenMixin {
    @Shadow protected Slot hoveredSlot;

    private boolean ocl$hovered() {
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        return hoveredSlot != null && hoveredSlot.hasItem() && self.getMenu().getCarried().isEmpty();
    }

    /** «Только превью»: обычную подсказку шалкера/карты не рисуем, вместо неё — превью. */
    @Inject(method = "renderTooltip", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$onlyPreview(GuiGraphicsExtractor context, int x, int y, CallbackInfo ci) {
        if (!ocl$hovered()) return;
        ItemStack s = hoveredSlot.getItem();
        if (ContainerPreviewModule.takesOver(s)) {
            ContainerPreviewModule.draw(context, s, x, y);
            ci.cancel();
        }
    }

    @Inject(method = "renderTooltip", at = @At("TAIL"), require = 0)
    private void ocl$preview(GuiGraphicsExtractor context, int x, int y, CallbackInfo ci) {
        if (ocl$hovered() && !ContainerPreviewModule.takesOver(hoveredSlot.getItem())) {
            ContainerPreviewModule.draw(context, hoveredSlot.getItem(), x, y);
        }
    }

    /** ArmorDamage: цветная подсветка слота с бронёй под иконкой. */
    @Inject(method = "renderSlot", at = @At("HEAD"), require = 0)
    private void ocl$armorTint(GuiGraphicsExtractor context, Slot slot, int oclMouseX, int oclMouseY, CallbackInfo ci) {
        HighlighterModule.drawSlot(context, slot);
        ArmorDamageModule.drawSlotTint(context, slot);
    }
}
