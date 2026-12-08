package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.cosmetics.ShieldDraw;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.model.special.ShieldModelRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** [1.21.11] Косметика «Щит». render(data, displayContext, matrices, queue, light, overlay, glint, outlineColor). */
@Mixin(ShieldModelRenderer.class)
public class ShieldCosmeticMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$shield(@Coerce Object data, @Coerce Object mode, MatrixStack matrices, OrderedRenderCommandQueue queue,
                            int light, int overlay, boolean glint, int outlineColor, CallbackInfo ci) {
        Cosmetics.Item it = Cosmetics.shield();
        if (it == null) return;
        ShieldDraw.draw(it, matrices, queue, light, overlay, glint);
        ci.cancel();
    }
}
