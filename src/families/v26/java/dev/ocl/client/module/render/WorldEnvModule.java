package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Локальные (только у тебя на экране) погода и время суток. На сервер ничего не отправляется.
 *
 * Сервер раз в секунду присылает своё время. Если применять локальное время только перед отрисовкой,
 * клиент успевает посчитать освещение и небо по времени сервера — отсюда «мигание» дня. Поэтому время
 * возвращается сразу после setTimeFromServer (ClientWorldMixin), ещё до тика мира.
 */
public class WorldEnvModule extends Module {
    public static WorldEnvModule INSTANCE;

    private final ModeSetting weather = add(new ModeSetting("Погода", "Как на сервере",
            "Как на сервере", "Ясно", "Дождь", "Гроза"));
    private final NumberSetting power = add(new NumberSetting("Сила осадков", 1.0, 0.1, 1.0, 0.05));
    private final ModeSetting timeMode = add(new ModeSetting("Время", "Как на сервере",
            "Как на сервере", "Фиксированное", "Идёт быстрее"));
    private final NumberSetting time = add(new NumberSetting("Время суток (тики)", 6000, 0, 24000, 100));
    private final NumberSetting speed = add(new NumberSetting("Скорость времени", 5, 0.5, 60, 0.5));

    // Текущее время суток, которое мы установили.
    private long timeOfDay = -1;
    private long lastNano;

    public WorldEnvModule() {
        super("Погода и время", "Локально меняет погоду и время суток (0=утро, 6000=день, 13000=ночь)", Category.RENDER);
        INSTANCE = this;
    }

    @Override public void onDisable() { timeOfDay = -1; lastNano = 0; }

    /** Вызывается сразу после того, как клиент применил время сервера. */
    public static void onServerTime(ClientLevel w) {
        WorldEnvModule m = INSTANCE;
        if (m == null || !m.isEnabled() || w != m.mc.level) return;
        m.apply(w, false);
    }

    @Override
    public void onTick() {
        apply(mc.level, true);
    }

    @Override
    public void onFrame() {
        // «Идёт быстрее» двигаем и между тиками, чтобы солнце ехало плавно.
        if (timeMode.is("Идёт быстрее")) apply(mc.level, true);
        else apply(mc.level, false);
    }

    private void apply(ClientLevel w, boolean advance) {
        if (w == null) return;

        if (timeMode.is("Фиксированное")) {
            timeOfDay = (long) time.get();
            w.getLevelData().setDayTime(timeOfDay);
        } else if (timeMode.is("Идёт быстрее")) {
            if (timeOfDay < 0) {
                timeOfDay = (long) time.get();
                lastNano = 0;
            }
            if (advance) {
                long now = System.nanoTime();
                if (lastNano != 0) {
                    double dt = Math.min(0.1, (now - lastNano) / 1e9);
                    timeOfDay += (long) (dt * 20.0 * speed.get());
                }
                lastNano = now;
            }
            w.getLevelData().setDayTime(timeOfDay % 24000L);
        } else {
            timeOfDay = -1;
            lastNano = 0;
        }

        if (!weather.is("Как на сервере")) {
            float p = (float) power.get();
            w.setRainLevel(weather.is("Ясно") ? 0f : p);
            w.setThunderLevel(weather.is("Гроза") ? p : 0f);
        }
    }
}
