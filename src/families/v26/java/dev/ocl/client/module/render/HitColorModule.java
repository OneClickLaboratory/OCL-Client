package dev.ocl.client.module.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.OverlayAccess;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** HitColor: цвет красной вспышки, которая появляется на существе при ударе. */
public class HitColorModule extends Module {
    private static final int VANILLA = 0xB2FF0000;

    private final ColorSetting color = add(new ColorSetting("Цвет удара", 0x00C8FF));
    private final NumberSetting alpha = add(new NumberSetting("Прозрачность вспышки", 150, 20, 255, 5));

    private int applied = VANILLA;
    private boolean ok = true;

    public HitColorModule() {
        super("HitColor", "Свой цвет вспышки при ударе по существу", Category.RENDER);
    }

    @Override public void onFrame() { apply(color.argb(alpha.getInt())); }

    @Override public void onDisable() { apply(VANILLA); }

    private void apply(int argb) {
        if (!ok || argb == applied || mc.gameRenderer == null) return;
        try {
            OverlayTexture ot = mc.gameRenderer.overlayTexture();
            if (!(((Object) ot) instanceof OverlayAccess acc)) { ok = false; return; }
            DynamicTexture tex = acc.ocl$texture();
            NativeImage img = tex.getPixels();
            if (img == null) return;
            // строки 0..7 текстуры — красная заливка «урона» (V = 3 у пострадавшего существа)
            for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) img.setPixel(x, y, argb);
            tex.upload();
            applied = argb;
        } catch (Throwable t) {
            ok = false;
            t.printStackTrace();
        }
    }
}
