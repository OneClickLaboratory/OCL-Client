package dev.ocl.client.mixin.extra;

import net.minecraft.client.texture.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Доступ к нативному буферу пикселей NativeImage (для быстрой записи/чтения кадров предпросмотра). */
@Mixin(NativeImage.class)
public interface NativeImageAccessor {
    @Accessor("pointer")
    long ocl$pointer();
}
