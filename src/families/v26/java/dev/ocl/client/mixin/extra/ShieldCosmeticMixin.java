package dev.ocl.client.mixin.extra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.cosmetics.Cosmetics;
import net.minecraft.client.model.object.equipment.ShieldModel;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.special.ShieldSpecialRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Косметика «Щит»: вместо ванильной текстуры щит рисуется своей (белый, флаг США). Меняет вид всех щитов у тебя на экране. */
@Mixin(ShieldSpecialRenderer.class)
public class ShieldCosmeticMixin {
    @Shadow private ShieldModel model;

    @Inject(method = "submit", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$shield(@Coerce Object data, @Coerce Object mode, PoseStack matrices, MultiBufferSource vcp,
                            int light, int overlay, boolean glint, CallbackInfo ci) {
        Cosmetics.Item it = Cosmetics.shield();
        if (it == null) return;
        matrices.pushPose();
        matrices.scale(1f, -1f, -1f);
        VertexConsumer vc = ItemRenderer.getFoilBuffer(vcp, this.model.renderType(it.texture()), false, glint);
        this.model.handle().render(matrices, vc, light, overlay);
        this.model.plate().render(matrices, vc, light, overlay);
        matrices.popPose();
        ci.cancel();
    }
}
