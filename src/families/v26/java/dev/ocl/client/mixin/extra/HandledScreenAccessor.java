package dev.ocl.client.mixin.extra;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Слот под курсором (ItemScroller, автосортировка) и положение окна (кнопки автосортировки). */
@Mixin(AbstractContainerScreen.class)
public interface HandledScreenAccessor {
    @Accessor("hoveredSlot")
    Slot ocl$getFocusedSlot();

    @Accessor("leftPos")
    int ocl$getX();

    @Accessor("topPos")
    int ocl$getY();

    @Accessor("imageWidth")
    int ocl$getBackgroundWidth();
}
