package dev.ocl.client.mixin.extra;

import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Доступ к накопленным смещениям мыши (нужны для удалённого управления). */
@Mixin(Mouse.class)
public interface MouseAccessor {
    @Accessor("cursorDeltaX")
    double ocl$getCursorDeltaX();

    @Accessor("cursorDeltaX")
    void ocl$setCursorDeltaX(double value);

    @Accessor("cursorDeltaY")
    double ocl$getCursorDeltaY();

    @Accessor("cursorDeltaY")
    void ocl$setCursorDeltaY(double value);
}
