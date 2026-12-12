package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Броня игроков: скрыть слой брони целиком или включить режим прозрачности на время его отрисовки. */
@Mixin(ArmorFeatureRenderer.class)
public class ArmorFeatureRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$armorHead(MatrixStack matrices, VertexConsumerProvider vcp, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        if (ArmorVisibilityModule.hides(state)) {
            ci.cancel();
            return;
        }
        ArmorVisibilityModule.translucent = ArmorVisibilityModule.fades(state);
        dev.ocl.client.module.render.ArmorColorModule.begin(state);
        PulseTrimsModule.active = PulseTrimsModule.applies(state);
        dev.ocl.client.module.render.FakeTrimModule.local = state instanceof dev.ocl.client.cosmetics.LocalFlag lf && lf.oclIsLocal();
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ocl$armorTail(MatrixStack matrices, VertexConsumerProvider vcp, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        ArmorVisibilityModule.translucent = false;
        dev.ocl.client.module.render.ArmorColorModule.active = false;
        PulseTrimsModule.active = false;
        dev.ocl.client.module.render.FakeTrimModule.local = false;
    }
}
