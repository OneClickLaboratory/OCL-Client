package dev.ocl.client.mixin.extra;

import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ к фактическому FOV (с учётом бега, зума и CustomFOV) для проекции мира в HUD. */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
    @Invoker("getFov")
    float ocl$getFov(Camera camera, float tickDelta, boolean changingFov);
}
