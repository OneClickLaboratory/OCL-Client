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
        return f != null && f.isActive() ? f.yaw : yaw;
    }

    @ModifyVariable(method = "setRotation", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float ocl$pitch(float pitch) {
        FreeLookModule f = FreeLookModule.INSTANCE;
        return f != null && f.isActive() ? f.pitch : pitch;
    }
}
