package dev.ocl.client.module.render;

import dev.ocl.client.mixin.extra.SimpleOptionAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.DynLight;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.SimpleOption;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;

/**
 * Полная яркость трёх типов:
 * «Факел» — вокруг игрока светит, будто в руке факел (клиентский блок света у головы, см. DynLight);
 * «Ночное зрение» — клиентский эффект (сервер о нём не знает), мощность задаёт силу эффекта;
 * «Гамма» — яркость выше максимума ползунка (до 15), мощность задаёт значение гаммы.
 * Включение и выключение плавные (настройка «Плавность»), включать можно назначенной клавишей — в том числе когда модуль выключен.
 * Настоящий эффект от сервера и исходное значение гаммы модуль не портит.
 */
public class FullbrightModule extends Module {
    public static FullbrightModule INSTANCE;
    private static final double MAX_GAMMA = 15.0;

    private final ModeSetting type = add(new ModeSetting("Тип", "Ночное зрение", "Ночное зрение", "Гамма", "Факел"));
    private final NumberSetting power = add(new NumberSetting("Мощность (%)", 100, 5, 100, 5));
    private final NumberSetting fade = add(new NumberSetting("Плавность (мс)", 600, 0, 2000, 50));
    private final KeybindSetting key = add(new KeybindSetting("Клавиша включения/выключения", KeybindSetting.NONE));

    private StatusEffectInstance ours;
    private double savedGamma = Double.NaN;
    private boolean warned;

    /** Текущая «доля включённости» 0..1 (плавно приближается к 1 при включении и к 0 при выключении). */
    private float level;
    private long lastNs;
    /** true, пока модуль что-то применяет к игре (в том числе во время плавного выключения). */
    private boolean applied;

    public FullbrightModule() {
        super("Fullbright", "Полная яркость: ночное зрение, гамма или свет как от факела; плавное включение, клавиша переключения", Category.RENDER);
        INSTANCE = this;
        // Работает и при выключенном модуле: ловит клавишу и доводит плавное выключение до конца.
        ClientTickEvents.END_CLIENT_TICK.register(c -> always());
    }

    public boolean isOurs(StatusEffectInstance e) { return ours != null && e == ours; }

    private boolean gammaMode() { return type.is("Гамма"); }

    private boolean gammaAvailable() {
        return mc.options != null && ((Object) mc.options.getGamma()) instanceof SimpleOptionAccessor;
    }

    /** Сила света «Факела»: 100% = 14, как у настоящего факела. */
    private int torchLevel() { return Math.max(1, (int) Math.round(14 * power.get() / 100.0)); }

    // ---------- плавность ----------
    private float step() {
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0f : Math.min(250f, (now - lastNs) / 1_000_000f);
        lastNs = now;
        float target = isEnabled() ? 1f : 0f;
        float ms = (float) fade.get();
        if (ms <= 0f) level = target;
        else {
            float d = dt / ms;
            level = target > level ? Math.min(target, level + d) : Math.max(target, level - d);
        }
        return level;
    }

    private static float ease(float l) { return l * l * (3f - 2f * l); }

    // ---------- тик ----------
    private void always() {
        if (mc.player == null) {
            ours = null;
            lastNs = 0;
            level = isEnabled() ? 1f : 0f; // при заходе в мир — без анимации
            if (applied && !isEnabled()) finish();
            return;
        }
        long win = mc.getWindow().getHandle();
        if (key.consumePress(win, mc.currentScreen == null)) toggle();

        float lv = step();
        if (!isEnabled() && lv <= 0f) {
            if (applied) finish();
            return;
        }
        applied = true;
        float e = ease(lv);

        if (type.is("Факел")) {
            removeNightVision();
            restoreGamma();
            DynLight.update("fullbright", (int) Math.round(torchLevel() * e));
            return;
        }
        DynLight.update("fullbright", 0);
        if (gammaMode()) {
            if (gammaAvailable()) {
                removeNightVision();
                applyGamma(e);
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

    private void finish() {
        applied = false;
        DynLight.update("fullbright", 0);
        removeNightVision();
        restoreGamma();
    }

    @Override
    public void onDisable() {
        // Ничего не снимаем сразу: always() плавно уведёт эффект к нулю и сам всё вернёт.
        if (mc.player == null) finish();
    }

    /** Вызывается при закрытии игры, чтобы не сохранить в options.txt чужую гамму. */
    public void shutdown() { restoreGamma(); }

    // ---------- гамма ----------
    private void applyGamma(float e) {
        SimpleOption<Double> g = mc.options.getGamma();
        if (Double.isNaN(savedGamma)) savedGamma = Math.max(0.0, Math.min(1.0, g.getValue()));
        double target = power.get() / 100.0 * MAX_GAMMA;
        ((SimpleOptionAccessor) (Object) g).ocl$setValue(savedGamma + (target - savedGamma) * e);
    }

    private void restoreGamma() {
        if (Double.isNaN(savedGamma) || mc.options == null) return;
        SimpleOption<Double> g = mc.options.getGamma();
        if (((Object) g) instanceof SimpleOptionAccessor acc) acc.ocl$setValue(savedGamma);
        savedGamma = Double.NaN;
    }

    // ---------- ночное зрение ----------
    private void nightVision() {
        if (mc.player == null) { ours = null; return; }
        StatusEffectInstance cur = mc.player.getStatusEffect(StatusEffects.NIGHT_VISION);
        if (cur == null || (cur == ours && cur.getDuration() < 600)) {
            ours = new StatusEffectInstance(StatusEffects.NIGHT_VISION, 1200, 0, false, false, false);
            mc.player.addStatusEffect(ours);
        } else if (cur != ours) {
            ours = null; // есть настоящий эффект
        }
    }

    private void removeNightVision() {
        if (mc.player != null && ours != null && mc.player.getStatusEffect(StatusEffects.NIGHT_VISION) == ours) {
            mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
        }
        ours = null;
    }

    /** Из миксина GameRenderer.getNightVisionStrength: мощность ночного зрения (с учётом плавного включения/выключения). */
    public static float scaleNightVision(LivingEntity e, float strength) {
        FullbrightModule m = INSTANCE;
        if (m == null || m.gammaMode() || m.ours == null) return strength;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (e != mc.player || mc.player.getStatusEffect(StatusEffects.NIGHT_VISION) != m.ours) return strength;
        return strength * (float) (m.power.get() / 100.0) * ease(m.step());
    }
}
