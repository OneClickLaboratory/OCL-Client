package dev.ocl.client.gui.menu;

/**
 * Позиция прокрутки с плавным догоняющим движением к цели.
 * Если настройка «Плавная прокрутка» выключена — позиция меняется сразу.
 */
public final class SmoothScroll {
    /** Постоянная времени догоняния, сек: меньше — резче, больше — плавнее. */
    private static final double TAU = 0.055;

    private double value;
    private double target;
    private double max;
    private long lastNanos;

    public double value() { return value; }

    public void reset() {
        value = 0;
        target = 0;
        lastNanos = 0;
    }

    /** Мгновенно перейти к позиции (например, при выборе элемента). */
    public void set(double v) {
        value = v;
        target = v;
        lastNanos = 0;
    }

    /** Прокрутить на delta (положительное — вниз). */
    public void scrollBy(double delta) {
        target += delta;
        clampTarget();
        if (!MenuOptions.smoothScroll()) {
            value = target;
            lastNanos = 0;
        }
    }

    /** Пересчитать позицию за текущий кадр; newMax — максимальная прокрутка при текущем размере содержимого. */
    public double update(double newMax) {
        max = Math.max(0, newMax);
        clampTarget();
        value = Math.max(0, Math.min(max, value));
        long now = System.nanoTime();
        if (!MenuOptions.smoothScroll()) {
            value = target;
            lastNanos = now;
            return value;
        }
        if (lastNanos == 0) lastNanos = now;
        double dt = Math.max(0, Math.min(0.1, (now - lastNanos) / 1e9));
        lastNanos = now;
        if (value != target) {
            double k = 1.0 - Math.exp(-dt / TAU);
            value += (target - value) * k;
            if (Math.abs(target - value) < 0.05) value = target;
        }
        return value;
    }

    /** Доля прокрутки 0..1 — для полосы прокрутки. */
    public double fraction() {
        return max <= 0 ? 0 : Math.max(0, Math.min(1, value / max));
    }

    private void clampTarget() {
        if (target < 0) target = 0;
        else if (target > max) target = max;
    }
}
