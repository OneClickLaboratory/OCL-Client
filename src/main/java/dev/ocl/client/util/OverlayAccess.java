package dev.ocl.client.util;

import net.minecraft.client.texture.NativeImageBackedTexture;

/** Доступ к текстуре красной вспышки урона (реализуется миксином OverlayTexture). */
public interface OverlayAccess {
    NativeImageBackedTexture ocl$texture();
}
