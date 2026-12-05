package dev.ocl.client.maker;

import dev.ocl.client.util.Compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.ByteArrayInputStream;

/** Загрузка PixelImage в текстуру игры. Вызывать из основного потока. */
public final class MakerTex {
    private MakerTex() {}

    public static boolean upload(Identifier id, PixelImage img) {
        try {
            NativeImage ni = NativeImage.read(new ByteArrayInputStream(img.toPng()));
            NativeImageBackedTexture tex = Compat.nativeTex(ni, false);
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.getTextureManager().destroyTexture(id);
            mc.getTextureManager().registerTexture(id, tex);
            return true;
        } catch (Throwable t) {
            t.printStackTrace();
            return false;
        }
    }

    public static void release(Identifier id) {
        try {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        } catch (Throwable ignored) {}
    }
}
