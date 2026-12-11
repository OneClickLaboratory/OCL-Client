package dev.ocl.client.mixin.extra;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Положение слота в окне: нужно, чтобы скин интерфейса мог расставить настоящие слоты по-своему. */
@Mixin(Slot.class)
public interface SlotAccessor {
    @Mutable
    @Accessor("x")
    void ocl$setX(int x);

    @Mutable
    @Accessor("y")
    void ocl$setY(int y);
}
