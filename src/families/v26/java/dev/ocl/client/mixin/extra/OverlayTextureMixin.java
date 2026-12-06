package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.OverlayAccess;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(OverlayTexture.class)
public abstract class OverlayTextureMixin implements OverlayAccess {
    @Shadow @Final private DynamicTexture texture;

    @Override
    public DynamicTexture ocl$texture() { return texture; }
}
