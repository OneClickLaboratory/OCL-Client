package dev.ocl.client.module.render;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.GlowConsumer;
import dev.ocl.client.util.PulseMath;
import dev.ocl.client.util.Wrapped;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;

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
        if (!(state instanceof PlayerEntityRenderState)) return false;
        boolean self = state instanceof LocalFlag lf && lf.oclIsLocal();
        if (s.equals("Только я")) return self;
        if (s.equals("Другие игроки")) return !self;
        return true;
    }

    private static final class Trim implements VertexConsumerProvider, Wrapped {
        private final VertexConsumerProvider inner;
        Trim(VertexConsumerProvider inner) { this.inner = inner; }
        @Override public VertexConsumerProvider inner() { return inner; }

        @Override public VertexConsumer getBuffer(RenderLayer layer) {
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
    public static VertexConsumerProvider wrapProvider(VertexConsumerProvider p) {
        PulseTrimsModule m = INSTANCE;
        if (!active || m == null || !m.isEnabled() || p == null || p instanceof Trim) return p;
        return new Trim(p);
    }
}
