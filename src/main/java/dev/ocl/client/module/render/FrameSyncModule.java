package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.Monitor;
import net.minecraft.client.util.VideoMode;

/**
 * FrameSync. Не даёт рисовать кадры чаще, чем обновляется монитор.
 *
 * <p>Игра с выключенным vsync может выдавать сотни кадров в секунду, хотя
 * экран всё равно покажет только 60/144/240 из них. Лишние кадры греют
 * видеокарту и дают рваный ритм. Модуль считает, сколько времени прошло с
 * прошлого нарисованного кадра, и пропускает отрисовку, пока не накопится
 * полный интервал монитора. Тики, ввод и звук при этом продолжают идти как
 * обычно — пропускается только сама отрисовка.</p>
 *
 * <p>Порт поведения FrameSync из SystemDLC: проверка стоит в начале
 * {@code GameRenderer.render}, а целевая частота берётся у текущего монитора.
 * Если монитор не сообщает частоту, используется 60 Гц.</p>
 */
public class FrameSyncModule extends Module {
    public static FrameSyncModule INSTANCE;

    private final NumberSetting targetFps = add(new NumberSetting("Целевой FPS (0 — по монитору)", 0, 0, 480, 1));

    private long frameTimeNs = 1_000_000_000L / 60L;
    private long lastCheckNs;
    private long debtNs;
    private long lastRateUpdateNs;
    private int rate = 60;

    public FrameSyncModule() {
        super("FrameSync", "Синхронизация кадров с монитором: лишние кадры не рисуются — меньше нагрузки на видеокарту и ровнее кадры", Category.RENDER);
        INSTANCE = this;
        setStatus(Status.NEW);
    }

    @Override
    public void onEnable() {
        lastCheckNs = 0L;
        debtNs = 0L;
        lastRateUpdateNs = 0L;
        updateRate();
    }

    @Override
    public void onDisable() {
        lastCheckNs = 0L;
        debtNs = 0L;
    }

    /** true — этот кадр нужно пропустить. Вызывается с потока отрисовки. */
    public boolean shouldSkipFrame() {
        if (!isEnabled()) return false;

        long now = System.nanoTime();
        if (now - lastRateUpdateNs >= 1_000_000_000L) {
            updateRate();
            lastRateUpdateNs = now;
        }

        if (lastCheckNs == 0L) {
            lastCheckNs = now;
            return false;
        }

        long elapsed = now - lastCheckNs;
        lastCheckNs = now;

        // Долгая пауза (загрузка мира, alt-tab, лаг сервера): не копим долг,
        // иначе после неё игра начнёт выкидывать пачку пропущенных кадров.
        if (elapsed > frameTimeNs * 3L) {
            debtNs = 0L;
            return false;
        }

        debtNs += elapsed;
        if (debtNs < frameTimeNs) return true;

        debtNs -= frameTimeNs;
        if (debtNs > frameTimeNs) debtNs = frameTimeNs;
        return false;
    }

    /** Целевая частота: из настройки, иначе у монитора, иначе 60. */
    private void updateRate() {
        int fps = targetFps.getInt();
        if (fps <= 0) fps = monitorRate();
        if (fps <= 0) fps = 60;
        rate = fps;
        frameTimeNs = 1_000_000_000L / (long) fps;
    }

    private int monitorRate() {
        try {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client == null) return 0;
            Monitor monitor = client.getWindow().getMonitor();
            if (monitor == null) return 0;
            VideoMode mode = monitor.getCurrentVideoMode();
            if (mode == null) return 0;
            return mode.getRefreshRate();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** Текущая частота, к которой подстраивается модуль (для отладки/UI). */
    public int getRate() {
        return rate;
    }
}
