package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;

/**
 * Полная яркость через клиентский эффект ночного зрения. Сервер о нём не знает,
 * настоящий эффект от сервера модуль не трогает.
 */
public class FullbrightModule extends Module {
    public static FullbrightModule INSTANCE;
    private StatusEffectInstance ours;

    public FullbrightModule() {
        super("Fullbright", "Полная яркость без зелья (только у тебя на экране)", Category.RENDER);
        INSTANCE = this;
    }

    public boolean isOurs(StatusEffectInstance e) { return ours != null && e == ours; }

    @Override
    public void onTick() {
        if (mc.player == null) { ours = null; return; }
        StatusEffectInstance cur = mc.player.getStatusEffect(StatusEffects.NIGHT_VISION);
        if (cur == null || (cur == ours && cur.getDuration() < 600)) {
            ours = new StatusEffectInstance(StatusEffects.NIGHT_VISION, 1200, 0, false, false, false);
            mc.player.addStatusEffect(ours);
        } else if (cur != ours) {
            ours = null; // есть настоящий эффект
        }
    }

    @Override
    public void onDisable() { remove(); }

    private void remove() {
        if (mc.player != null && ours != null && mc.player.getStatusEffect(StatusEffects.NIGHT_VISION) == ours) {
            mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
        }
        ours = null;
    }
}
