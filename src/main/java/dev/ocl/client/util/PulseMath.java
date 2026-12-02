package dev.ocl.client.util;

/** Волны для пульсации и мерцания (общие для отделки брони и светящихся предметов). */
public final class PulseMath {
    private PulseMath() {}

    public static double seconds() { return System.nanoTime() / 1.0e9; }

    /** Плавная пульсация 0..1. speed 1..20 — скорость. */
    public static double wave(double speed) {
        return 0.5 + 0.5 * Math.sin(seconds() * speed * 0.55);
    }

    /** Неровное мерцание 0..1 (как у огня): сумма нескольких волн. */
    public static double flicker(double speed) {
        double t = seconds() * speed * 0.55;
        double v = 0.55 * Math.sin(t * 1.3) + 0.30 * Math.sin(t * 3.1 + 1.7) + 0.15 * Math.sin(t * 7.9 + 0.4);
        return Math.max(0, Math.min(1, 0.5 + 0.5 * v));
    }
}
