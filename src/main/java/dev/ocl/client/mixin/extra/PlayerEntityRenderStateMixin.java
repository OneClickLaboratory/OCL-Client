package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.util.BackItems;
import dev.ocl.client.util.HeldAppleState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PlayerEntityRenderState.class)
public class PlayerEntityRenderStateMixin implements LocalFlag, BackItems, HeldAppleState {
    private boolean oclLocal;
    private String oclUuid = "";
    private int oclColorKey;
    private int oclFriendArmor;
    private ItemRenderState[] oclBack;
    private int oclBackN;
    private float oclBackZ;
    private ItemStack oclRightHeld = ItemStack.EMPTY;
    private ItemStack oclLeftHeld = ItemStack.EMPTY;

    @Override public boolean oclIsLocal() { return oclLocal; }
    @Override public void oclSetLocal(boolean v) { oclLocal = v; }
    @Override public String oclUuid() { return oclUuid == null ? "" : oclUuid; }
    @Override public void oclSetUuid(String uuid) { oclUuid = uuid == null ? "" : uuid; }
    @Override public int oclColorKey() { return oclColorKey; }
    @Override public void oclSetColorKey(int k) { oclColorKey = k; }
    @Override public int oclFriendArmor() { return oclFriendArmor; }
    @Override public void oclSetFriendArmor(int argb) { oclFriendArmor = argb; }

    @Override public ItemRenderState[] oclBackStates() { return oclBack; }
    @Override public int oclBackCount() { return oclBackN; }
    @Override public float oclBackZ() { return oclBackZ; }
    @Override public void oclSetBack(ItemRenderState[] states, int count, float z) { oclBack = states; oclBackN = count; oclBackZ = z; }

    @Override public ItemStack oclRightHeldItem() { return oclRightHeld; }
    @Override public ItemStack oclLeftHeldItem() { return oclLeftHeld; }
    @Override public void oclSetHeldItems(ItemStack right, ItemStack left) { oclRightHeld = right; oclLeftHeld = left; }
}
