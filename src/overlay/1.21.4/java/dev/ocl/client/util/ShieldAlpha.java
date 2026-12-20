package dev.ocl.client.util;

import dev.ocl.client.module.pvp.ShieldStatusHud;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.util.Identifier;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * [1.21.4] Подменяет слой отрисовки щита в руке на полупрозрачный.
 * Провайдер оборачивается только на время renderFirstPersonItem; слои щита
 * (ванильные и косметические) узнаются по имени текстуры в RenderLayer.toString().
 */
public final class ShieldAlpha {
    private static final Pattern TEXTURE = Pattern.compile("(?:[a-z0-9_.-]+:)?textures/[a-z0-9_./-]+\\.png");

    private ShieldAlpha() {}

    public static VertexConsumerProvider wrap(VertexConsumerProvider delegate) {
        return new VertexConsumerProvider() {
            @Override
            public VertexConsumer getBuffer(RenderLayer layer) {
                return delegate.getBuffer(ShieldStatusHud.heldShield ? mapLayer(layer) : layer);
            }
        };
    }

    private static RenderLayer mapLayer(RenderLayer layer) {
        if (layer == null) return null;
        String s = layer.toString();
        if (!s.toLowerCase(Locale.ROOT).contains("shield")) return layer;
        Matcher m = TEXTURE.matcher(s);
        if (!m.find()) return layer;
        Identifier id = Identifier.tryParse(m.group());
        if (id == null) return layer;
        return RenderLayer.getEntityTranslucent(id);
    }
}
