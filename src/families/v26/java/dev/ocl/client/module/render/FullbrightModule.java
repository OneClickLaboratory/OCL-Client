package dev.ocl.client.module.render;

import dev.ocl.client.mixin.extra.SimpleOptionAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.DynLight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * Полная яркость четырёх типов:
 * «Зелье (11 сек)» — клиентский эффект ночного зрения на 11 секунд, как выпитое зелье;
 * «Факел» — вокруг игрока светит, будто в руке факел (клиентский блок света у головы, см. DynLight);
 * «Ночное зрение» — клиентский эффект (сервер о нём не знает), мощность задаёт силу эффекта;
 * «Гамма» — яркость выше максимума ползунка (до 15), мощность задаёт значение гаммы.
 * Настоящий эффект от сервера и исходное значение гаммы модуль не портит.
 */
public class FullbrightModule extends Module {
    public static FullbrightModule INSTANCE;
    private static final double MAX_GAMMA = 15.0;

    private final ModeSetting type = add(new ModeSetting("Тип", "Ночное зрение", "Ночное зрение", "Гамма", "Зелье (11 сек)", "Факел"));
    private final NumberSetting power = add(new NumberSetting("Мощность (%)", 100, 5, 100, 5));
    private final BoolSetting renew = add(new BoolSetting("Зелье: продлевать, когда закончится", false));
    private boolean potionDone;

    private MobEffectInstance ours;
    private double savedGamma = Double.NaN;
    private boolean warned;

    public FullbrightModule() {
        super("Fullbright", "Полная яркость: ночное зрение, гамма, зелье на 11 секунд или свет как от факела", Category.RENDER);
        INSTANCE = this;
        add(new ButtonSetting("Выпить зелье ещё раз (11 сек)", () -> { removeNightVision(); potionDone = false; }));
    }

    public boolean isOurs(MobEffectInstance e) { return ours != null && e == ours; }

    private boolean gammaMode() { return type.is("Гамма"); }

    private boolean gammaAvailable() {
        return mc.options != null && ((Object) mc.options.gamma()) instanceof SimpleOptionAccessor;
    }

    @Override public void onEnable() { potionDone = false; }

    /** Сила света «Факела»: 100% = 14, как у настоящего факела. */
    private int torchLevel() { return Math.max(1, (int) Math.round(14 * power.get() / 100.0)); }

    private void potion() {
        if (mc.player == null) { ours = null; return; }
        MobEffectInstance cur = mc.player.getEffect(MobEffects.NIGHT_VISION);
        if (cur != null && cur != ours) { ours = null; potionDone = true; return; } // есть настоящий эффект
        if (cur == null && (!potionDone || renew.get())) {
            ours = new MobEffectInstance(MobEffects.NIGHT_VISION, 220, 0, false, false, false); // 11 секунд
            mc.player.addEffect(ours);
            potionDone = true;
        }
    }

    @Override
    public void onTick() {
        if (type.is("Факел")) {
            removeNightVision();
            restoreGamma();
            DynLight.update("fullbright", torchLevel());
            return;
        }
        DynLight.update("fullbright", 0);
        if (type.is("Зелье (11 сек)")) {
            restoreGamma();
            potion();
            return;
        }
        if (gammaMode()) {
            if (gammaAvailable()) {
                removeNightVision();
                applyGamma();
                return;
            }
            if (!warned) {
                warned = true;
                ChatUtil.info("§e[OCL] Fullbright: режим «Гамма» недоступен, использую ночное зрение");
            }
        }
        restoreGamma();
        nightVision();
    }

    @Override
    public void onDisable() {
        DynLight.update("fullbright", 0);
        removeNightVision();
        restoreGamma();
    }

    /** Вызывается при закрытии игры, чтобы не сохранить в options.txt чужую гамму. */
    public void shutdown() { restoreGamma(); }

    // ---------- гамма ----------
    private void applyGamma() {
        OptionInstance<Double> g = mc.options.gamma();
        if (Double.isNaN(savedGamma)) savedGamma = Math.max(0.0, Math.min(1.0, g.get()));
        double v = power.get() / 100.0 * MAX_GAMMA;
        ((SimpleOptionAccessor) (Object) g).ocl$setValue(v);
    }

    private void restoreGamma() {
        if (Double.isNaN(savedGamma) || mc.options == null) return;
        OptionInstance<Double> g = mc.options.gamma();
        if (((Object) g) instanceof SimpleOptionAccessor acc) acc.ocl$setValue(savedGamma);
        savedGamma = Double.NaN;
    }

    // ---------- ночное зрение ----------
    private void nightVision() {
        if (mc.player == null) { ours = null; return; }
        MobEffectInstance cur = mc.player.getEffect(MobEffects.NIGHT_VISION);
        if (cur == null || (cur == ours && cur.getDuration() < 600)) {
            ours = new MobEffectInstance(MobEffects.NIGHT_VISION, 1200, 0, false, false, false);
            mc.player.addEffect(ours);
        } else if (cur != ours) {
            ours = null; // есть настоящий эффект
        }
    }

    private void removeNightVision() {
        if (mc.player != null && ours != null && mc.player.getEffect(MobEffects.NIGHT_VISION) == ours) {
            mc.player.removeEffect(MobEffects.NIGHT_VISION);
        }
        ours = null;
    }

    /** Из миксина GameRenderer.getNightVisionStrength: мощность ночного зрения. */
    public static float scaleNightVision(LivingEntity e, float strength) {
        FullbrightModule m = INSTANCE;
        if (m == null || !m.isEnabled() || m.gammaMode() || m.ours == null) return strength;
        Minecraft mc = Minecraft.getInstance();
        if (e != mc.player || mc.player.getEffect(MobEffects.NIGHT_VISION) != m.ours) return strength;
        return strength * (float) (m.power.get() / 100.0);
    }
}
