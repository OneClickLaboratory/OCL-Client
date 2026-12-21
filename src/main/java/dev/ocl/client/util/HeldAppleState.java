package dev.ocl.client.util;

import net.minecraft.item.ItemStack;

/** Предметы в руках, сохранённые в PlayerEntityRenderState для 1.21.4 (там renderItem не получает ItemStack). */
public interface HeldAppleState {
    ItemStack oclRightHeldItem();
    ItemStack oclLeftHeldItem();
    void oclSetHeldItems(ItemStack right, ItemStack left);
}
