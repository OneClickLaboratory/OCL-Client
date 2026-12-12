package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.FakeTrimModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * [1.21.11] render(MatrixStack, OrderedRenderCommandQueue, int, S, float, float): броня не рисуется сразу, а отправляется в очередь.
 * Отправка идёт синхронно внутри этого метода, поэтому флаги ниже действуют ровно на время отправки слоёв брони.
 */
@Mixin(ArmorFeatureRenderer.class)
public class ArmorFeatureRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$armorHead(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        if (ArmorVisibilityModule.hides(state)) {
            ci.cancel();
            return;
        }
        ArmorVisibilityModule.translucent = ArmorVisibilityModule.fades(state);
        dev.ocl.client.module.render.ArmorColorModule.begin(state);
        PulseTrimsModule.active = PulseTrimsModule.applies(state);
        FakeTrimModule.local = state instanceof dev.ocl.client.cosmetics.LocalFlag lf && lf.oclIsLocal();
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ocl$armorTail(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        ArmorVisibilityModule.translucent = false;
        dev.ocl.client.module.render.ArmorColorModule.active = false;
        PulseTrimsModule.active = false;
        FakeTrimModule.local = false;
    }
}
