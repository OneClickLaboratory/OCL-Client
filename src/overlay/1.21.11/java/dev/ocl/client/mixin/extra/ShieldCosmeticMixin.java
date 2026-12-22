package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.cosmetics.ShieldDraw;
import dev.ocl.client.module.pvp.ShieldStatusHud;
import dev.ocl.client.module.render.RpToolsModule;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.ShieldEntityModel;
import net.minecraft.client.render.item.model.special.ShieldModelRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** [1.21.11] Косметика «Щит» и прозрачность щита в руке. render(data, displayContext, matrices, queue, light, overlay, glint, outlineColor). */
@Mixin(ShieldModelRenderer.class)
public class ShieldCosmeticMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/model/ShieldEntityModel;getLayer(Lnet/minecraft/util/Identifier;)Lnet/minecraft/client/render/RenderLayer;"),
            require = 0)
    private RenderLayer ocl$shieldLayer(ShieldEntityModel model, Identifier atlas) {
        RenderLayer layer = model.getLayer(atlas);
        if (ShieldStatusHud.heldShield && RpToolsModule.shieldTranslucent()) {
            return RenderLayers.entityTranslucent(atlas);
        }
        return layer;
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$shield(@Coerce Object data, @Coerce Object mode, MatrixStack matrices, OrderedRenderCommandQueue queue,
                            int light, int overlay, boolean glint, int outlineColor, CallbackInfo ci) {
        ShieldStatusHud.shieldModelBegin();
        Cosmetics.Item it = Cosmetics.shieldForContext();
        if (it == null) return;
        try {
            ShieldDraw.draw(it, matrices, queue, light, overlay, glint);
        } finally {
            ShieldStatusHud.shieldModelEnd();
        }
        ci.cancel();
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ocl$shieldEnd(@Coerce Object data, @Coerce Object mode, MatrixStack matrices, OrderedRenderCommandQueue queue,
                               int light, int overlay, boolean glint, int outlineColor, CallbackInfo ci) {
        ShieldStatusHud.shieldModelEnd();
    }
}
