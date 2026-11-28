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
    /** Дополнительные слоты после основных 36: 36 ботинки, 37 поножи, 38 нагрудник, 39 шлем, 40 вторая рука (как в PlayerInventory). */
    public static final int EXTRA = 5;
    public static final int END = SIZE + EXTRA;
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
        /** Броня и вторая рука (слоты 36–40). У старых сохранений поля нет — будет пустым. */
        public JsonElement[] extra = emptyExtra();
        /** Выбранный слот хотбара (что в основной руке), -1 — не запоминать. */
        public int selected = -1;
        private transient ItemStack[] cache;
        private transient ItemStack[] xcache;

        private static JsonElement[] emptyExtra() {
            JsonElement[] a = new JsonElement[EXTRA];
            for (int i = 0; i < EXTRA; i++) a[i] = new JsonObject();
            return a;
        }

        private void fixExtra() {
            if (extra != null && extra.length == EXTRA) return;
            JsonElement[] a = emptyExtra();
            if (extra != null) for (int i = 0; i < Math.min(extra.length, EXTRA); i++) if (extra[i] != null) a[i] = extra[i];
            extra = a;
        }

        private static ItemStack parse(RegistryOps<JsonElement> ops, JsonElement e) {
            boolean empty = e == null || e.isJsonNull() || (e.isJsonObject() && e.getAsJsonObject().size() == 0);
            return empty ? ItemStack.EMPTY : ItemStack.OPTIONAL_CODEC.parse(ops, e).result().orElse(ItemStack.EMPTY);
        }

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
            if (cache != null && xcache != null) return true;
            RegistryOps<JsonElement> ops = ops();
            if (ops == null) return false;
            fixArray();
            fixExtra();
            ItemStack[] c = new ItemStack[SIZE];
            for (int i = 0; i < SIZE; i++) c[i] = parse(ops, slots[i]);
            ItemStack[] x = new ItemStack[EXTRA];
            for (int i = 0; i < EXTRA; i++) x[i] = parse(ops, extra[i]);
            cache = c;
            xcache = x;
            return true;
        }

        /** Стак в слоте (не менять напрямую — копировать). Вне мира вернёт пустой стак. */
        public ItemStack get(int i) {
            if (i < 0 || i >= END || !ensure()) return ItemStack.EMPTY;
            return i < SIZE ? cache[i] : xcache[i - SIZE];
        }

        public void set(int i, ItemStack s) {
            if (i < 0 || i >= END || !ensure()) return;
            RegistryOps<JsonElement> ops = ops();
            ItemStack c = s == null ? ItemStack.EMPTY : s.copy();
            JsonElement js = c.isEmpty() ? new JsonObject()
                    : ItemStack.OPTIONAL_CODEC.encodeStart(ops, c).result().orElse(new JsonObject());
            if (i < SIZE) { cache[i] = c; slots[i] = js; }
            else { xcache[i - SIZE] = c; extra[i - SIZE] = js; }
        }

        public boolean isEmpty() {
            for (int i = 0; i < END; i++) if (!get(i).isEmpty()) return false;
            return true;
        }

        public boolean hasHotbar() {
            for (int i = 0; i < 9; i++) if (!get(i).isEmpty()) return true;
            return false;
        }

        public void clear() { for (int i = 0; i < END; i++) set(i, ItemStack.EMPTY); selected = -1; }

        public Tpl copy() {
            Tpl t = new Tpl();
            t.name = name;
            fixArray();
            for (int i = 0; i < SIZE; i++) t.slots[i] = slots[i] == null ? new JsonObject() : slots[i].deepCopy();
            fixExtra();
            for (int i = 0; i < EXTRA; i++) t.extra[i] = extra[i] == null ? new JsonObject() : extra[i].deepCopy();
            t.selected = selected;
            return t;
        }

        public void copyFromPlayer() {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null) return;
            for (int i = 0; i < END; i++) set(i, mc.player.getInventory().getStack(i)); // 36–40: броня и вторая рука
            selected = mc.player.getInventory().selectedSlot;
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
