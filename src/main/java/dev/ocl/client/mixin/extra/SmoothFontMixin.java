package dev.ocl.client.mixin.extra;

import net.minecraft.client.font.BakedGlyph;
import net.minecraft.client.font.FontStorage;
import net.minecraft.client.font.GlyphAtlasTexture;
import net.minecraft.client.font.RenderableGlyph;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Inter и Roboto — гладкие TTF-шрифты без пиксельной сетки. Minecraft по умолчанию
 * включает для атласа глифов GL_NEAREST, из-за чего они выглядят «пиксельными».
 * Для этих двух шрифтов включаем билинейную фильтрацию; пиксельные шрифты
 * (Стандартный, Unicode, Галактический, Иллигеральт) остаются чёткими.
 */
@Mixin(FontStorage.class)
public class SmoothFontMixin {
    @Shadow @Final private Identifier id;
    @Shadow @Final private List<GlyphAtlasTexture> glyphAtlases;
    @Unique private int ocl$filteredAtlases;

    @Inject(method = "bake(Lnet/minecraft/client/font/RenderableGlyph;)Lnet/minecraft/client/font/BakedGlyph;",
            at = @At("RETURN"))
    private void ocl$useSmoothFilter(RenderableGlyph glyph, CallbackInfoReturnable<BakedGlyph> cir) {
        if (!"oclclient".equals(id.getNamespace())) return;
        String path = id.getPath();
        if (!"inter".equals(path) && !"roboto".equals(path)) return;
        if (ocl$filteredAtlases > glyphAtlases.size()) ocl$filteredAtlases = 0;
        while (ocl$filteredAtlases < glyphAtlases.size()) {
            glyphAtlases.get(ocl$filteredAtlases++).setFilter(true, false);
        }
    }
}
