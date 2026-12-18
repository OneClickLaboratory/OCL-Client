package dev.ocl.client.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Поиск предметов по названиям на всех языках из загруженных ресурсов.
 * Индекс строится лениво по ResourceManager и сбрасывается при перезагрузке ресурсов.
 */
public final class LangSearchIndex {
    private LangSearchIndex() {}

    private static ResourceManager cachedManager;
    private static Map<String, List<String>> cachedLower;

    /** Сбросить кэш (вызывается при перезагрузке ресурсов/языка). */
    public static synchronized void invalidate() {
        cachedManager = null;
        cachedLower = null;
    }

    private static synchronized Map<String, List<String>> index() {
        MinecraftClient mc = MinecraftClient.getInstance();
        ResourceManager rm = mc == null ? null : mc.getResourceManager();
        if (rm == null) return Map.of();
        if (rm == cachedManager && cachedLower != null) return cachedLower;

        Map<String, List<String>> out = new HashMap<>();
        try {
            Map<Identifier, Resource> resources = rm.findResources("lang",
                    id -> id.getPath().endsWith(".json"));
            for (Resource resource : resources.values()) {
                try (InputStream in = resource.getInputStream();
                     InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    JsonElement root = JsonParser.parseReader(reader);
                    if (!root.isJsonObject()) continue;
                    JsonObject obj = root.getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                        String key = e.getKey();
                        if (!key.startsWith("item.") && !key.startsWith("block.")) continue;
                        JsonElement val = e.getValue();
                        if (!val.isJsonPrimitive() || !val.getAsJsonPrimitive().isString()) continue;
                        String name = val.getAsString();
                        if (name == null || name.isBlank()) continue;
                        String low = name.toLowerCase(Locale.ROOT);
                        List<String> list = out.computeIfAbsent(key, k -> new ArrayList<>());
                        if (!list.contains(low)) list.add(low);
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {
            // ресурсы недоступны — поиск остаётся ванильным
        }
        cachedManager = rm;
        cachedLower = out;
        return out;
    }

    /** Есть ли у ключа перевода название, содержащее запрос (в любом языке). */
    public static boolean matchesKey(String translationKey, String lowerQuery) {
        if (lowerQuery == null || lowerQuery.isEmpty()) return true;
        if (translationKey == null) return false;
        List<String> names = index().get(translationKey);
        if (names == null || names.isEmpty()) return false;
        for (String name : names) {
            if (name.contains(lowerQuery)) return true;
        }
        return false;
    }

    /** Поиск для пикеров: id, текущее название и названия на всех языках. */
    public static boolean matches(ItemStack stack, String query) {
        if (query == null || query.isEmpty()) return true;
        if (stack == null || stack.isEmpty()) return false;
        String q = query.toLowerCase(Locale.ROOT);
        Identifier id = Registries.ITEM.getId(stack.getItem());
        if (id != null && id.toString().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (stack.getName().getString().toLowerCase(Locale.ROOT).contains(q)) return true;
        return matchesKey(stack.getItem().getTranslationKey(), q);
    }

    /**
     * Добавляет в список результаты поиска по названиям на всех языках,
     * которых там ещё нет (например, после ванильного поиска в креативе).
     */
    public static void appendMatches(List<ItemStack> out, String query) {
        if (out == null || query == null) return;
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return;

        Map<String, List<String>> idx = index();
        if (idx.isEmpty()) return;

        Set<Item> present = new HashSet<>();
        for (ItemStack s : out) {
            if (s != null && !s.isEmpty()) present.add(s.getItem());
        }
        Registry<Item> registry = Registries.ITEM;
        for (Item item : registry) {
            if (present.contains(item)) continue;
            ItemStack stack = new ItemStack(item);
            if (stack.isEmpty()) continue;
            String key = item.getTranslationKey();
            List<String> names = idx.get(key);
            if (names == null || names.isEmpty()) continue;
            boolean hit = false;
            for (String name : names) {
                if (name.contains(q)) { hit = true; break; }
            }
            if (hit) {
                out.add(stack);
                present.add(item);
            }
        }
    }
}
