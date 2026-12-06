package dev.ocl.client.mixin.extra;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Броня игроков: скрыть слой брони целиком или включить режим прозрачности на время его отрисовки. */
@Mixin(HumanoidArmorLayer.class)
public class ArmorFeatureRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$armorHead(PoseStack matrices, MultiBufferSource vcp, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        if (ArmorVisibilityModule.hides(state)) {
            ci.cancel();
            return;
        }
        ArmorVisibilityModule.translucent = ArmorVisibilityModule.fades(state);
        PulseTrimsModule.active = PulseTrimsModule.applies(state);
        dev.ocl.client.module.render.FakeTrimModule.local = state instanceof dev.ocl.client.cosmetics.LocalFlag lf && lf.oclIsLocal();
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ocl$armorTail(PoseStack matrices, MultiBufferSource vcp, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        ArmorVisibilityModule.translucent = false;
        PulseTrimsModule.active = false;
        dev.ocl.client.module.render.FakeTrimModule.local = false;
    }
}
