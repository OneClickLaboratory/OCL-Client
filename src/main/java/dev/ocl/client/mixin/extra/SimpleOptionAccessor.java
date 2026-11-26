package dev.ocl.client.mixin.extra;

import net.minecraft.client.option.SimpleOption;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Прямая запись значения опции в обход проверки диапазона (гамма > 1.0 для Fullbright). */
@Mixin(SimpleOption.class)
public interface SimpleOptionAccessor {
    @Accessor("value")
    void ocl$setValue(Object value);
}
