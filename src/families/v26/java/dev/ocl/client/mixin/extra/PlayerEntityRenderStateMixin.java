package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.util.BackItems;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AvatarRenderState.class)
public class PlayerEntityRenderStateMixin implements LocalFlag, BackItems {
    private boolean oclLocal;
    private int oclColorKey;
    private ItemStackRenderState[] oclBack;
    private int oclBackN;
    private float oclBackZ;

    @Override public boolean oclIsLocal() { return oclLocal; }
    @Override public void oclSetLocal(boolean v) { oclLocal = v; }
    @Override public int oclColorKey() { return oclColorKey; }
    @Override public void oclSetColorKey(int k) { oclColorKey = k; }

    @Override public ItemStackRenderState[] oclBackStates() { return oclBack; }
    @Override public int oclBackCount() { return oclBackN; }
    @Override public float oclBackZ() { return oclBackZ; }
    @Override public void oclSetBack(ItemStackRenderState[] states, int count, float z) { oclBack = states; oclBackN = count; oclBackZ = z; }
}
