package dev.ocl.client.ui;

import java.util.HashMap;
import java.util.Map;

/** Переменные интерфейса: кнопки меняют их действием «set:имя=число», блоки читают в условиях («cat == 2»). */
public final class UiState {
    private UiState() {}

    private static final Map<String, Double> V = new HashMap<>();

    public static boolean has(String name) { return V.containsKey(name); }
    public static double get(String name) { return V.getOrDefault(name, 0.0); }
    public static void set(String name, double v) { V.put(name, v); }
}
