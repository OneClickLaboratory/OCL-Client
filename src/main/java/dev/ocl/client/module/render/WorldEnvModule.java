package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.world.ClientWorld;

/** Локальные (только у тебя на экране) погода и время суток. На сервер ничего не отправляется. */
public class WorldEnvModule extends Module {
    private final ModeSetting weather = add(new ModeSetting("Погода", "Как на сервере",
            "Как на сервере", "Ясно", "Дождь", "Гроза"));
    private final NumberSetting power = add(new NumberSetting("Сила осадков", 1.0, 0.1, 1.0, 0.05));
    private final ModeSetting timeMode = add(new ModeSetting("Время", "Как на сервере",
            "Как на сервере", "Фиксированное", "Идёт быстрее"));
    private final NumberSetting time = add(new NumberSetting("Время суток (тики)", 6000, 0, 24000, 100));
    private final NumberSetting speed = add(new NumberSetting("Скорость времени", 5, 0.5, 60, 0.5));

    private double t = -1;
    private long last = System.nanoTime();

    public WorldEnvModule() {
        super("Погода и время", "Локально меняет погоду и время суток (0=утро, 6000=день, 13000=ночь)", Category.RENDER);
    }

    @Override public void onDisable() { t = -1; }

    @Override
    public void onFrame() {
        ClientWorld w = mc.world;
        if (w == null) return;

        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;

        if (timeMode.is("Фиксированное")) {
            w.setTimeOfDay((long) time.get());
            t = -1;
        } else if (timeMode.is("Идёт быстрее")) {
            if (t < 0) t = Math.max(0, w.getTimeOfDay());
            t += dt * 20.0 * speed.get();
            w.setTimeOfDay((long) t);
        } else {
            t = -1;
        }

        if (!weather.is("Как на сервере")) {
            float p = (float) power.get();
            float rain = weather.is("Ясно") ? 0f : p;
            float thunder = weather.is("Гроза") ? p : 0f;
            w.setRainGradient(rain);
            w.setThunderGradient(thunder);
        }
    }
}
