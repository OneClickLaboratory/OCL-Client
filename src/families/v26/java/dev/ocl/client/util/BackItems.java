package dev.ocl.client.util;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/** Метка на состоянии рендера игрока: инструменты, которые рисуются у него за спиной. */
public interface BackItems {
    ItemStackRenderState[] oclBackStates();
    int oclBackCount();
    float oclBackZ();
    void oclSetBack(ItemStackRenderState[] states, int count, float z);
}
