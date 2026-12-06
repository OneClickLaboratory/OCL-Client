package dev.ocl.client.module.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.GlowConsumer;
import dev.ocl.client.util.PulseMath;
import dev.ocl.client.util.Wrapped;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Отделка брони (trim) светится в темноте и пульсирует.
 * ArmorFeatureRendererMixin ставит {@link #active} на время отрисовки брони, EquipmentRendererMixin оборачивает
 * провайдер буферов (тот же приём, что у прозрачной брони): слои отделки получают {@link GlowConsumer}.
 */
public class PulseTrimsModule extends Module {
    public static PulseTrimsModule INSTANCE;

    private final ModeSetting scope = add(new ModeSetting("Для кого", "Только я", "Только я", "Другие игроки", "Все игроки", "Все существа"));
    private final BoolSetting glow = add(new BoolSetting("Светится в темноте", true));
    private final BoolSetting pulse = add(new BoolSetting("Пульсация", true));
    private final NumberSetting speed = add(new NumberSetting("Скорость пульсации", 5, 1, 20, 1));
    private final NumberSetting minBright = add(new NumberSetting("Мин. яркость при пульсации (%)", 45, 10, 100, 5));

    /** true, пока рисуется броня, для которой нужна светящаяся отделка (выставляет миксин). */
    public static boolean active;

    public PulseTrimsModule() {
        super("Пульсирующая отделка", "Отделка брони (trim) светится в темноте и пульсирует", Category.RENDER);
        INSTANCE = this;
    }

    public static boolean applies(Object state) {
        PulseTrimsModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return false;
        String s = m.scope.get();
        if (s.equals("Все существа")) return true;
        if (!(state instanceof AvatarRenderState)) return false;
        boolean self = state instanceof LocalFlag lf && lf.oclIsLocal();
        if (s.equals("Только я")) return self;
        if (s.equals("Другие игроки")) return !self;
        return true;
    }

    private static final class Trim implements MultiBufferSource, Wrapped {
        private final MultiBufferSource inner;
        Trim(MultiBufferSource inner) { this.inner = inner; }
        @Override public MultiBufferSource inner() { return inner; }

        @Override public VertexConsumer getBuffer(RenderType layer) {
            VertexConsumer vc = inner.getBuffer(layer);
            PulseTrimsModule m = INSTANCE;
            if (m == null || !active) return vc;
            String s;
            try { s = layer.toString(); } catch (Throwable t) { return vc; }
            if (!s.contains("trims")) return vc;
            float k = 1f;
            if (m.pulse.get()) {
                double min = m.minBright.get() / 100.0;
                k = (float) (min + (1 - min) * PulseMath.wave(m.speed.get()));
            }
            return new GlowConsumer(vc, k, m.glow.get(), 0);
        }
    }

    /** Вызывается из EquipmentRendererMixin для провайдера буферов брони. */
    public static MultiBufferSource wrapProvider(MultiBufferSource p) {
        PulseTrimsModule m = INSTANCE;
        if (!active || m == null || !m.isEnabled() || p == null || p instanceof Trim) return p;
        return new Trim(p);
    }
}
