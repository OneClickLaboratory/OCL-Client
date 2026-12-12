package dev.ocl.client.friends;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.util.DataStore;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Список друзей (config/oclclient/friends.json) и «живые» данные о них.
 * Живые данные собираются из игроков, которых клиент сейчас видит (координаты, здоровье, руки, броня).
 * Хотбар и инвентарь другого игрока обычный сервер клиенту не присылает — их может дать только канал между
 * клиентами OCL: достаточно подставить свой {@link RemoteSource} (сейчас заглушка, возвращает null).
 */
public final class FriendsManager {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    /** Один друг. Поля сериализуются в friends.json. */
    public static final class Friend {
        public String name;
        public int color = 0x55FF55;     // цвет метки, луча и подписи (RGB)
        public int armorColor = -1;      // цвет брони друга (RGB); -1 — общий цвет из настроек модуля
        public boolean beam = false;     // «обозначить в мире»: луч, который всегда показывает, где друг
        public boolean hud = true;       // показывать в списке на экране
        // последние известные данные
        public String world = "", dim = "";
        public double x, y, z;
        public float hp = -1, maxHp = 20;
        public long seen;                // когда видели в последний раз (мс)
    }

    /** Мгновенный снимок состояния друга. Предметы заполняются только тем, что реально известно. */
    public static final class Snapshot {
        public double x, y, z;
        public String dim = "";
        public float hp, maxHp = 20, absorption;
        public long time;
        public ItemStack main = ItemStack.EMPTY, off = ItemStack.EMPTY;
        public final ItemStack[] armor = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY}; // голова, грудь, ноги, ботинки
        public ItemStack[] hotbar = new ItemStack[9];
        public ItemStack[] inv = new ItemStack[27];
        public boolean hasHotbar, hasInv;
        public boolean loaded;           // true — друг сейчас в зоне видимости клиента
    }

    /** Источник данных от клиентов OCL (хотбар, инвентарь, координаты вне зоны видимости). */
    public interface RemoteSource { Snapshot get(String name); }

    public static volatile RemoteSource remote = n -> null;

    private static final List<Friend> ALL = new ArrayList<>();
    private static final Map<String, Friend> BY_NAME = new HashMap<>();
    private static final Map<String, Snapshot> LIVE = new HashMap<>();
    private static boolean dirty;
    private static long lastSave;

    static {
        List<Friend> l = DataStore.load("friends.json", new TypeToken<List<Friend>>() {}.getType(), new ArrayList<Friend>());
        for (Friend f : l) if (f != null && f.name != null) { ALL.add(f); BY_NAME.put(key(f.name), f); }
    }

    private FriendsManager() {}

    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }

    public static List<Friend> list() { return ALL; }
    public static Friend get(String name) { return name == null ? null : BY_NAME.get(key(name)); }
    public static boolean isFriend(String name) { return get(name) != null; }
    public static boolean validName(String s) { return s != null && NAME.matcher(s).matches(); }

    /** Добавляет друга. null — неверный ник или такой друг уже есть. */
    public static Friend add(String name) {
        if (!validName(name) || get(name) != null) return null;
        Friend f = new Friend();
        f.name = name;
        ALL.add(f);
        BY_NAME.put(key(name), f);
        save();
        return f;
    }

    public static void remove(Friend f) {
        ALL.remove(f);
        BY_NAME.remove(key(f.name));
        LIVE.remove(key(f.name));
        save();
    }

    public static void save() {
        DataStore.save("friends.json", ALL);
        dirty = false;
        lastSave = System.currentTimeMillis();
    }

    public static void markDirty() { dirty = true; }

    /** Раз в несколько секунд сохраняет накопившиеся «последние данные». */
    public static void flushIfNeeded() {
        if (dirty && System.currentTimeMillis() - lastSave > 5000) save();
    }

    /** Живой снимок (создаётся при первом обращении), его обновляет FriendsModule каждый тик. */
    public static Snapshot live(Friend f) { return LIVE.computeIfAbsent(key(f.name), k -> new Snapshot()); }

    /** Лучший доступный снимок: живой (друг в зоне видимости) или от канала OCL; null — данных нет. */
    public static Snapshot snapshot(Friend f) {
        Snapshot live = LIVE.get(key(f.name));
        boolean liveOk = live != null && live.loaded && System.currentTimeMillis() - live.time < 1500;
        Snapshot r = null;
        try { r = remote.get(f.name); } catch (Throwable ignored) {}
        Snapshot base = liveOk ? live : r;
        if (base != null && r != null && base != r) {
            base.hotbar = r.hotbar; base.inv = r.inv; base.hasHotbar = r.hasHotbar; base.hasInv = r.hasInv;
        }
        return base;
    }
}
