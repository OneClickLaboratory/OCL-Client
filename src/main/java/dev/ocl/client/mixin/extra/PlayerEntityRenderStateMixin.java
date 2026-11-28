package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PlayerEntityRenderState.class)
public class PlayerEntityRenderStateMixin implements LocalFlag {
    private boolean oclLocal;

    @Override public boolean oclIsLocal() { return oclLocal; }
    @Override public void oclSetLocal(boolean v) { oclLocal = v; }
}
