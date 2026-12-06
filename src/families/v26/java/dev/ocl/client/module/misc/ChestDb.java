package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.waypoint.WaypointManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** База увиденных контейнеров по мирам/серверам. Хранится в config/oclclient/chests.json. */
public final class ChestDb {
    public static class Rec {
        public String dim;
        public int x, y, z;
        public boolean two;
        public int x2, y2, z2;
        public Map<String, Integer> items = new LinkedHashMap<>();
        public long time;

        public String key() { return dim + ":" + x + "," + y + "," + z; }
    }

    private static Map<String, List<Rec>> all;
    private static final Map<String, String> NAMES = new HashMap<>();

    private ChestDb() {}

    private static void ensure() {
        if (all == null) all = DataStore.load("chests.json", new TypeToken<Map<String, List<Rec>>>() {}.getType(), new HashMap<>());
    }

    public static void save() { if (all != null) DataStore.save("chests.json", all); }

    private static List<Rec> world() {
        ensure();
        return all.computeIfAbsent(WaypointManager.worldId(), k -> new ArrayList<>());
    }

    /** Контейнеры текущего мира и измерения. */
    public static List<Rec> current() {
        String dim = WaypointManager.dimId();
        List<Rec> r = new ArrayList<>();
        for (Rec c : world()) if (dim.equals(c.dim)) r.add(c);
        return r;
    }

    public static List<Rec> currentWorldAll() { return world(); }

    public static void put(Rec rec) {
        List<Rec> l = world();
        l.removeIf(o -> o.dim.equals(rec.dim) && ((o.x == rec.x && o.y == rec.y && o.z == rec.z)
                || (rec.two && o.x == rec.x2 && o.y == rec.y2 && o.z == rec.z2)
                || (o.two && o.x2 == rec.x && o.y2 == rec.y && o.z2 == rec.z)));
        l.add(rec);
        save();
    }

    public static void remove(Rec rec) {
        world().remove(rec);
        save();
    }

    public static String displayName(String id) {
        return NAMES.computeIfAbsent(id, k -> {
            Identifier i = Identifier.tryParse(k);
            return i == null ? k : Mc26.itemName(BuiltInRegistries.ITEM.getValue(i)).getString();
        });
    }

    /** Сколько предметов, подходящих под запрос, лежит в контейнере. Пустой запрос — всего предметов. */
    public static int count(Rec r, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        int n = 0;
        for (Map.Entry<String, Integer> e : r.items.entrySet()) {
            if (q.isEmpty() || e.getKey().contains(q) || displayName(e.getKey()).toLowerCase(Locale.ROOT).contains(q)) n += e.getValue();
        }
        return n;
    }

    /** Краткое описание найденного: "Алмаз ×12, Железо ×3". */
    public static String summary(Rec r, String query, int max) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Map.Entry<String, Integer>> l = new ArrayList<>();
        for (Map.Entry<String, Integer> e : r.items.entrySet()) {
            if (q.isEmpty() || e.getKey().contains(q) || displayName(e.getKey()).toLowerCase(Locale.ROOT).contains(q)) l.add(e);
        }
        l.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(max, l.size()); i++) {
            if (i > 0) sb.append(", ");
            sb.append(displayName(l.get(i).getKey())).append(" ×").append(l.get(i).getValue());
        }
        if (l.size() > max) sb.append("…");
        return sb.toString();
    }
}
