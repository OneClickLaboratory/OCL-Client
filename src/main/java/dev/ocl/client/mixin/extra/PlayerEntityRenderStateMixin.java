package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.util.BackItems;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PlayerEntityRenderState.class)
public class PlayerEntityRenderStateMixin implements LocalFlag, BackItems {
    private boolean oclLocal;
    private int oclColorKey;
    private int oclFriendArmor;
    private ItemRenderState[] oclBack;
    private int oclBackN;
    private float oclBackZ;

    @Override public boolean oclIsLocal() { return oclLocal; }
    @Override public void oclSetLocal(boolean v) { oclLocal = v; }
    @Override public int oclColorKey() { return oclColorKey; }
    @Override public void oclSetColorKey(int k) { oclColorKey = k; }
    @Override public int oclFriendArmor() { return oclFriendArmor; }
    @Override public void oclSetFriendArmor(int argb) { oclFriendArmor = argb; }

    @Override public ItemRenderState[] oclBackStates() { return oclBack; }
    @Override public int oclBackCount() { return oclBackN; }
    @Override public float oclBackZ() { return oclBackZ; }
    @Override public void oclSetBack(ItemRenderState[] states, int count, float z) { oclBack = states; oclBackN = count; oclBackZ = z; }
}
