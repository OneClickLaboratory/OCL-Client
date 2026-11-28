package dev.ocl.client.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryOps;

import java.util.ArrayList;
import java.util.List;

/**
 * Шаблоны инвентаря: 36 слотов (индексы как в PlayerInventory: 0–8 хотбар, 9–35 основной инвентарь).
 * Два хранилища: SORT — раскладки для автосортировки, BUILD — наборы для Creative helper.
 * Предметы хранятся как JSON (со всеми компонентами: зачарования, названия и т.д.) в config/oclclient/.
 */
public final class InvTemplates {
    public static final int SIZE = 36;
    public static final Store SORT = new Store("sort_templates.json");
    public static final Store BUILD = new Store("build_inventories.json");

    private InvTemplates() {}

    private static RegistryOps<JsonElement> ops() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return null;
        return mc.world.getRegistryManager().getOps(JsonOps.INSTANCE);
    }

    public static final class Tpl {
        public String name = "";
        public JsonElement[] slots = emptySlots();
        private transient ItemStack[] cache;

        private static JsonElement[] emptySlots() {
            JsonElement[] a = new JsonElement[SIZE];
            for (int i = 0; i < SIZE; i++) a[i] = new JsonObject();
            return a;
        }

        private void fixArray() {
            if (slots != null && slots.length == SIZE) return;
            JsonElement[] a = emptySlots();
            if (slots != null) for (int i = 0; i < Math.min(slots.length, SIZE); i++) if (slots[i] != null) a[i] = slots[i];
            slots = a;
        }

        private boolean ensure() {
            if (cache != null) return true;
            RegistryOps<JsonElement> ops = ops();
            if (ops == null) return false;
            fixArray();
            ItemStack[] c = new ItemStack[SIZE];
            for (int i = 0; i < SIZE; i++) {
                JsonElement e = slots[i];
                boolean empty = e == null || e.isJsonNull() || (e.isJsonObject() && e.getAsJsonObject().size() == 0);
                c[i] = empty ? ItemStack.EMPTY : ItemStack.OPTIONAL_CODEC.parse(ops, e).result().orElse(ItemStack.EMPTY);
            }
            cache = c;
            return true;
        }

        /** Стак в слоте (не менять напрямую — копировать). Вне мира вернёт пустой стак. */
        public ItemStack get(int i) {
            if (i < 0 || i >= SIZE || !ensure()) return ItemStack.EMPTY;
            return cache[i];
        }

        public void set(int i, ItemStack s) {
            if (i < 0 || i >= SIZE || !ensure()) return;
            RegistryOps<JsonElement> ops = ops();
            ItemStack c = s == null ? ItemStack.EMPTY : s.copy();
            cache[i] = c;
            slots[i] = c.isEmpty() ? new JsonObject()
                    : ItemStack.OPTIONAL_CODEC.encodeStart(ops, c).result().orElse(new JsonObject());
        }

        public boolean isEmpty() {
            for (int i = 0; i < SIZE; i++) if (!get(i).isEmpty()) return false;
            return true;
        }

        public boolean hasHotbar() {
            for (int i = 0; i < 9; i++) if (!get(i).isEmpty()) return true;
            return false;
        }

        public void clear() { for (int i = 0; i < SIZE; i++) set(i, ItemStack.EMPTY); }

        public Tpl copy() {
            Tpl t = new Tpl();
            t.name = name;
            fixArray();
            for (int i = 0; i < SIZE; i++) t.slots[i] = slots[i] == null ? new JsonObject() : slots[i].deepCopy();
            return t;
        }

        public void copyFromPlayer() {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null) return;
            for (int i = 0; i < SIZE; i++) set(i, mc.player.getInventory().getStack(i));
        }
    }

    public static final class Store {
        private final String file;
        private List<Tpl> list;
        /** Вызывается после каждого сохранения (AutoSort обновляет список шаблонов). */
        public Runnable onChange;

        private Store(String file) { this.file = file; }

        public List<Tpl> all() {
            if (list == null) list = DataStore.load(file, new TypeToken<List<Tpl>>() {}.getType(), new ArrayList<Tpl>());
            return list;
        }

        public void save() {
            if (list != null) DataStore.save(file, list);
            if (onChange != null) onChange.run();
        }

        public Tpl find(String name) {
            for (Tpl t : all()) if (t.name != null && t.name.equals(name)) return t;
            return null;
        }

        public String uniqueName(String base, Tpl except) {
            String b = base == null || base.isBlank() ? "Без названия" : base.trim();
            String n = b;
            int k = 2;
            while (true) {
                Tpl f = find(n);
                if (f == null || f == except) return n;
                n = b + " " + k++;
            }
        }

        public Tpl create(String base) {
            Tpl t = new Tpl();
            t.name = uniqueName(base, null);
            all().add(t);
            save();
            return t;
        }
    }
}
