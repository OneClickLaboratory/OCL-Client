package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.OverlayAccess;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.texture.NativeImageBackedTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(OverlayTexture.class)
public abstract class OverlayTextureMixin implements OverlayAccess {
    @Shadow @Final private NativeImageBackedTexture texture;

    @Override
    public NativeImageBackedTexture ocl$texture() { return texture; }
}
