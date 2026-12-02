package dev.ocl.client.util;

import net.minecraft.client.render.item.ItemRenderState;

/** Метка на состоянии рендера игрока: инструменты, которые рисуются у него за спиной. */
public interface BackItems {
    ItemRenderState[] oclBackStates();
    int oclBackCount();
    float oclBackZ();
    void oclSetBack(ItemRenderState[] states, int count, float z);
}
