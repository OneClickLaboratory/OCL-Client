package dev.ocl.client.mixin;

import dev.ocl.client.module.render.FreeLookModule;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Camera.class)
public class CameraMixin {

    @ModifyVariable(method = "setRotation", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float ocl$yaw(float yaw) {
        FreeLookModule f = FreeLookModule.INSTANCE;
        return (f != null && f.isActive() ? f.yaw : yaw) + dev.ocl.client.anim.AnimEngine.camYaw();
    }

    @ModifyVariable(method = "setRotation", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float ocl$pitch(float pitch) {
        FreeLookModule f = FreeLookModule.INSTANCE;
        return Math.max(-90f, Math.min(90f, (f != null && f.isActive() ? f.pitch : pitch) + dev.ocl.client.anim.AnimEngine.camPitch()));
    }

    @ModifyVariable(method = "clipToSpace", at = @At("HEAD"), argsOnly = true)
    private float ocl$freeLookDistance(float distance) {
        FreeLookModule f = FreeLookModule.INSTANCE;
        return f != null ? f.modifyCameraDistance(distance) : distance;
    }
}
