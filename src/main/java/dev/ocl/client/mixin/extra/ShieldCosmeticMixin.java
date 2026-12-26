package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.module.pvp.ShieldStatusHud;
import net.minecraft.client.render.entity.model.ShieldEntityModel;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.item.model.special.ShieldModelRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Косметика «Щит»: вместо ванильной текстуры щит рисуется своей (белый, флаг США). Меняет вид всех щитов у тебя на экране. */
@Mixin(ShieldModelRenderer.class)
public class ShieldCosmeticMixin {
    @Shadow private ShieldEntityModel model;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$shield(@Coerce Object data, @Coerce Object mode, MatrixStack matrices, VertexConsumerProvider vcp,
                            int light, int overlay, boolean glint, CallbackInfo ci) {
        ShieldStatusHud.shieldModelBegin();
        Cosmetics.Item it = Cosmetics.shieldForContext();
        if (it == null) return;
        try {
            matrices.push();
            matrices.scale(1f, -1f, -1f);
            VertexConsumer vc = ItemRenderer.getItemGlintConsumer(vcp, this.model.getLayer(Cosmetics.textureFor(it)), false, glint);
            this.model.getHandle().render(matrices, vc, light, overlay);
            this.model.getPlate().render(matrices, vc, light, overlay);
            matrices.pop();
        } finally {
            ShieldStatusHud.shieldModelEnd();
        }
        ci.cancel();
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ocl$shieldEnd(@Coerce Object data, @Coerce Object mode, MatrixStack matrices, VertexConsumerProvider vcp,
                               int light, int overlay, boolean glint, CallbackInfo ci) {
        ShieldStatusHud.shieldModelEnd();
    }
}
