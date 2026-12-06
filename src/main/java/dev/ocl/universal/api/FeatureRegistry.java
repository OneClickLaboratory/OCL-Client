package dev.ocl.universal.api;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Реестр функций, которые на текущей версии Minecraft не работают.
 * Данные берутся из versions/&lt;mc&gt;.unsupported (кладётся в jar как ocl-unsupported.txt).
 * Без зависимостей от Minecraft — безопасно использовать из общего кода.
 *
 * Использование в модуле:
 *   if (!FeatureRegistry.isSupported("render.skybox")) return;   // тихий выход, без падения
 * или при регистрации:
 *   FeatureRegistry.logUnsupportedOnce("cosmetics.bandana");     // один раз пишет причину в лог
 */
public final class FeatureRegistry {
    private static final Map<String, String> UNSUPPORTED = new LinkedHashMap<>();
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();
    private static String mc = "unknown";
    private static String family = "unknown";

    static {
        try (InputStream in = FeatureRegistry.class.getResourceAsStream("/ocl-unsupported.txt")) {
            if (in != null) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        line = line.trim();
                        if (line.isEmpty() || line.startsWith("#")) continue;
                        int i = line.indexOf('|');
                        String id = (i < 0 ? line : line.substring(0, i)).trim();
                        String why = i < 0 ? "причина не указана" : line.substring(i + 1).trim();
                        UNSUPPORTED.put(id, why);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[OCL] не удалось прочитать ocl-unsupported.txt: " + e);
        }
        try (InputStream in = FeatureRegistry.class.getResourceAsStream("/ocl-version.properties")) {
            if (in != null) {
                Properties p = new Properties();
                p.load(in);
                mc = p.getProperty("mc", mc);
                family = p.getProperty("family", family);
            }
        } catch (Exception ignored) { }
    }

    private FeatureRegistry() {}

    public static String minecraftVersion() { return mc; }
    public static String family() { return family; }

    public static boolean isSupported(String featureId) { return !UNSUPPORTED.containsKey(featureId); }

    /** Причина несовместимости или null, если функция поддерживается. */
    public static String reason(String featureId) { return UNSUPPORTED.get(featureId); }

    public static Map<String, String> allUnsupported() { return Collections.unmodifiableMap(UNSUPPORTED); }

    /** Пишет причину в лог один раз за запуск. Возвращает true, если функция НЕ поддерживается. */
    public static boolean logUnsupportedOnce(String featureId) {
        String why = UNSUPPORTED.get(featureId);
        if (why == null) return false;
        if (LOGGED.add(featureId)) {
            System.out.println("[OCL] '" + featureId + "' недоступна на Minecraft " + mc + ": " + why);
        }
        return true;
    }

    /** Сводка при старте клиента. */
    public static void logSummary() {
        System.out.println("[OCL] Minecraft " + mc + ", адаптер " + family
                + ", функций недоступно: " + UNSUPPORTED.size());
        UNSUPPORTED.keySet().forEach(FeatureRegistry::logUnsupportedOnce);
    }
}
