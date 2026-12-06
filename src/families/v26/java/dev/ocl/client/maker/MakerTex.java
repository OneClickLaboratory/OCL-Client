package dev.ocl.client.maker;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ocl.client.util.Compat;
import java.io.ByteArrayInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Загрузка PixelImage в текстуру игры. Вызывать из основного потока. */
public final class MakerTex {
    private MakerTex() {}

    public static boolean upload(Identifier id, PixelImage img) {
        try {
            NativeImage ni = NativeImage.read(new ByteArrayInputStream(img.toPng()));
            DynamicTexture tex = Compat.nativeTex(ni, false);
            Minecraft mc = Minecraft.getInstance();
            mc.getTextureManager().release(id);
            mc.getTextureManager().register(id, tex);
            return true;
        } catch (Throwable t) {
            t.printStackTrace();
            return false;
        }
    }

    public static void release(Identifier id) {
        try {
            Minecraft.getInstance().getTextureManager().release(id);
        } catch (Throwable ignored) {}
    }
}
