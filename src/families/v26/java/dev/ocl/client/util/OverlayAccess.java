package dev.ocl.client.util;

import net.minecraft.client.renderer.texture.DynamicTexture;

/** Доступ к текстуре красной вспышки урона (реализуется миксином OverlayTexture). */
public interface OverlayAccess {
    DynamicTexture ocl$texture();
}
