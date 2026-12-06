package dev.ocl.client.module.render;

import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

/**
 * Броня на игроках: полностью скрыть или сделать полупрозрачной (только модель на теле, HUD брони не трогается).
 * Миксин ArmorFeatureRendererMixin решает для каждого игрока, а ModelMixin / EquipmentRendererMixin применяют результат.
 */
public class ArmorVisibilityModule extends Module {
    public static ArmorVisibilityModule INSTANCE;

    private final ModeSetting mode = add(new ModeSetting("Режим", "Прозрачность", "Скрыть", "Прозрачность"));
    private final NumberSetting opacity = add(new NumberSetting("Непрозрачность брони (%)", 40, 5, 95, 5));
    private final ModeSetting scope = add(new ModeSetting("Для кого", "Только я", "Только я", "Другие игроки", "Все игроки"));

    /** true, пока рисуется броня игрока, которую нужно сделать прозрачной (выставляет миксин). */
    public static boolean translucent;

    public ArmorVisibilityModule() {
        super("Броня игроков", "Скрыть надетую броню или сделать её прозрачной (только модель на игроке)", Category.RENDER);
        INSTANCE = this;
    }

    private static boolean affects(Object state) {
        ArmorVisibilityModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !(state instanceof AvatarRenderState)) return false;
        boolean self = state instanceof LocalFlag lf && lf.oclIsLocal();
        String s = m.scope.get();
        if (s.equals("Только я")) return self;
        if (s.equals("Другие игроки")) return !self;
        return true;
    }

    public static boolean hides(Object state) {
        return affects(state) && INSTANCE.mode.is("Скрыть");
    }

    public static boolean fades(Object state) {
        return affects(state) && INSTANCE.mode.is("Прозрачность");
    }

    /** Подставляет прозрачность в ARGB-цвет модели, пока рисуется броня. */
    public static int fade(int argb) {
        ArmorVisibilityModule m = INSTANCE;
        if (!translucent || m == null) return argb;
        int a = (int) Math.round(255 * m.opacity.get() / 100.0);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    // ---- слой брони → полупрозрачный слой с той же текстурой ----
    private static final Pattern TEX = Pattern.compile("[a-z0-9_.\\-]+:[a-z0-9_./\\-]+\\.png");
    private static final Map<RenderType, RenderType> LAYERS = new HashMap<>();

    private static RenderType translucentOf(RenderType layer) {
        RenderType r = LAYERS.get(layer);
        if (r != null) return r;
        r = layer;
        try {
            String s = layer.toString();
            if (s.contains("armor") && !s.contains("glint")) {
                Matcher mt = TEX.matcher(s);
                if (mt.find()) {
                    Identifier id = Identifier.tryParse(mt.group());
                    if (id != null) r = WorldCompat.entityTranslucent(id, layer);
                }
            }
        } catch (Throwable ignored) {}
        LAYERS.put(layer, r);
        return r;
    }

    private static final class Fade implements MultiBufferSource {
        private final MultiBufferSource inner;
        Fade(MultiBufferSource inner) { this.inner = inner; }
        @Override public VertexConsumer getBuffer(RenderType layer) { return inner.getBuffer(translucentOf(layer)); }
    }

    /** Оборачивает провайдер буферов, пока рисуется прозрачная броня. */
    public static MultiBufferSource wrap(MultiBufferSource p) {
        if (!translucent || p == null || p instanceof Fade) return p;
        return new Fade(p);
    }
}
