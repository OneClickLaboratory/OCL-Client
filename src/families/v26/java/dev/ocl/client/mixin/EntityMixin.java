package dev.ocl.client.mixin;

import dev.ocl.client.module.render.FreeLookModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public class EntityMixin {

    /** При FreeLook мышь крутит камеру, а не игрока. */
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void ocl$freeLook(double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        FreeLookModule f = FreeLookModule.INSTANCE;
        if (f != null && f.isActive() && (Object) this == Minecraft.getInstance().player) {
            f.rotate(cursorDeltaX, cursorDeltaY);
            ci.cancel();
        }
    }
}
