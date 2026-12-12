package dev.ocl.client.module.render;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

/**
 * Цвет брони на игроках.
 * «Один цвет» — вся броня красится выбранным цветом.
 * «У каждого свой» — каждый игрок получает свой цвет в момент, когда его впервые увидели на сервере:
 * цвета выдаются по золотому углу (0.618 круга оттенков), поэтому соседние игроки максимально различимы.
 * Ничего не загружается и не считается при заходе: на игрока приходится один поиск в int-таблице и один HSV→RGB за кадр.
 * Таблица очищается при входе на сервер и при выходе.
 */
public class ArmorColorModule extends Module {
    public static ArmorColorModule INSTANCE;

    private final ModeSetting mode = add(new ModeSetting("Режим", "Один цвет", "Один цвет", "У каждого свой"));
    private final ColorSetting color = add(new ColorSetting("Цвет", 0x4C8DFF));
    private final ModeSetting scope = add(new ModeSetting("Для кого", "Все игроки", "Только я", "Другие игроки", "Все игроки"));
    private final NumberSetting power = add(new NumberSetting("Сила окраски (%)", 100, 10, 100, 5));

    /** true, пока рисуется броня игрока, которую нужно покрасить (выставляет миксин ArmorFeatureRenderer). */
    public static boolean active;
    private static boolean friend;
    private static int current;

    /** Ключ игрока (hash UUID) → порядковый номер, выданный при первой встрече. */
    private static final Int2IntOpenHashMap SLOTS = new Int2IntOpenHashMap();
    private static int next;

    static { SLOTS.defaultReturnValue(-1); }

    public ArmorColorModule() {
        super("Цвет брони", "Красит броню игроков в выбранный цвет или выдаёт каждому игроку свой цвет", Category.RENDER);
        INSTANCE = this;
        ClientPlayConnectionEvents.JOIN.register((h, s, c) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> reset());
    }

    private static void reset() { SLOTS.clear(); next = 0; }

    /** Вызывается в начале отрисовки брони игрока: решает, красить ли её, и какой цвет взять. */
    public static void begin(Object state) {
        active = false;
        friend = false;
        if (!(state instanceof LocalFlag lf)) return;
        // броня друга красится отдельно (настройки модуля «Друзья»), независимо от этого модуля
        int fa = lf.oclFriendArmor();
        if (fa != 0) { current = fa & 0xFFFFFF; friend = true; active = true; return; }
        ArmorColorModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return;
        boolean self = lf.oclIsLocal();
        String s = m.scope.get();
        if (s.equals("Только я") && !self) return;
        if (s.equals("Другие игроки") && self) return;
        if (m.mode.is("Один цвет")) {
            current = m.color.get();
        } else {
            int key = lf.oclColorKey();
            int i = SLOTS.get(key);
            if (i < 0) { i = next++; SLOTS.put(key, i); }
            current = hsv((i * 0.61803398875f + 0.08f) % 1f, 0.75f, 1f);
        }
        active = true;
    }

    /** Цвет слоя брони: кожаные слои (серая текстура + цвет красителя) красятся целиком, остальные умножаются на цвет. */
    public static int tint(int argb) {
        ArmorColorModule m = INSTANCE;
        if (!active || (m == null && !friend)) return argb;
        float p = friend ? 1f : (float) (m.power.get() / 100.0);
        return (argb & 0xFF000000) | lerp(argb & 0xFFFFFF, current, p);
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static int hsv(float h, float s, float v) {
        float r, g, b;
        float x = h * 6f;
        int i = (int) Math.floor(x);
        float f = x - i, p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        switch (i % 6) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
    }
}
