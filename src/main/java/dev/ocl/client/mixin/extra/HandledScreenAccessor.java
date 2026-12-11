package dev.ocl.client.mixin.extra;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Слот под курсором (ItemScroller, автосортировка) и положение окна (кнопки автосортировки). */
@Mixin(HandledScreen.class)
public interface HandledScreenAccessor {
    @Accessor("focusedSlot")
    Slot ocl$getFocusedSlot();

    @Accessor("x")
    int ocl$getX();

    @Accessor("y")
    int ocl$getY();

    @Accessor("backgroundWidth")
    int ocl$getBackgroundWidth();

    /** Обычный фон окна (его заменяет скин интерфейса, а без скина зовём как раньше). */
    @Invoker("drawBackground")
    void ocl$drawBackground(DrawContext context, float delta, int mouseX, int mouseY);
}
