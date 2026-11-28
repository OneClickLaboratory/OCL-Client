package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.OptimizationModule;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
public abstract class OptimizationParticleMixin {
    private long ocl$countAt;
    private int ocl$count;

    /** Optimization: новые частицы не добавляются, когда достигнут лимит. */
    @Inject(method = "addParticle(Lnet/minecraft/client/particle/Particle;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$limit(Particle particle, CallbackInfo ci) {
        if (OptimizationModule.INSTANCE == null || !OptimizationModule.INSTANCE.isEnabled()) return;
        long now = System.currentTimeMillis();
        if (now - ocl$countAt > 50) {
            ocl$countAt = now;
            try {
                ocl$count = Integer.parseInt(((ParticleManager) (Object) this).getDebugString().trim());
            } catch (Exception e) {
                ocl$count = 0;
            }
        }
        if (OptimizationModule.blockParticle(ocl$count)) ci.cancel();
        else ocl$count++;
    }
}
