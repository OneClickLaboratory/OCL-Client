package dev.ocl.client.module.render;

import dev.ocl.client.gui.RpToolsScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.util.DataStore;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * RP tools: большая жемчужина Края в полёте и размер выбранных предметов на полу.
 * Состояние хранится в config/oclclient/rptools.json; настройки открываются кнопкой из модуля.
 */
public class RpToolsModule extends Module {
    private static final String FILE = "rptools.json";

    public static final int MIN_PERCENT = 25;
    public static final int MAX_PERCENT = 500;
    public static final int STEP_PERCENT = 5;
    public static final int DEFAULT_ITEM_PERCENT = 150;
    public static final int DEFAULT_PEARL_PERCENT = 180;
    public static final int PEARL_MIN_PERCENT = 50;
    public static final int MAX_SHIELD_TRANSPARENCY = 100;

    private static final class State {
        boolean bigPearl = true;
        boolean pearlOnlyEnemies;
        int pearlPercent = DEFAULT_PEARL_PERCENT;
        Integer shieldTransparency;
        Map<String, Integer> ground = new LinkedHashMap<>();
    }

    private static State state;

    public RpToolsModule() {
        super("RP tools", "Большая жемчужина в полёте и размер предметов на полу", Category.RENDER);
        add(new ButtonSetting("Открыть настройки", () -> mc.setScreen(new RpToolsScreen(mc.currentScreen))));
    }

    private static State st() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state == null) state = new State();
            if (state.ground == null) state.ground = new LinkedHashMap<>();
            state.pearlPercent = clamp(state.pearlPercent, PEARL_MIN_PERCENT, MAX_PERCENT);
            if (state.shieldTransparency != null) {
                state.shieldTransparency = clamp(state.shieldTransparency, 0, MAX_SHIELD_TRANSPARENCY);
            }
        }
        return state;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int roundStep(int v) {
        int c = clamp(v, MIN_PERCENT, MAX_PERCENT);
        return clamp(Math.round(c / (float) STEP_PERCENT) * STEP_PERCENT, MIN_PERCENT, MAX_PERCENT);
    }

    public static synchronized void save() {
        DataStore.save(FILE, st());
    }

    // ---------------------------------------------------------------- жемчужина

    public static boolean bigPearl() { return st().bigPearl; }

    public static void setBigPearl(boolean on) {
        st().bigPearl = on;
        save();
    }

    /** true — увеличивать только чужие жемчуга, свой оставлять обычного размера. */
    public static boolean pearlOnlyEnemies() { return st().pearlOnlyEnemies; }

    public static void setPearlOnlyEnemies(boolean on) {
        st().pearlOnlyEnemies = on;
        save();
    }

    public static int pearlPercent() { return st().pearlPercent; }

    public static void setPearlPercent(int percent) {
        st().pearlPercent = roundStep(percent);
    }

    public static float pearlFactor() {
        State s = st();
        if (!s.bigPearl) return 1f;
        return Math.max(0.05f, s.pearlPercent / 100f);
    }

    public static boolean pearlActive() {
        float f = pearlFactor();
        return Math.abs(f - 1f) > 0.001f;
    }

    // ---------------------------------------------------------------- прозрачность щита

    /** Прозрачность щита в руке от первого лица: 0 — обычный, 100 — полностью прозрачный. */
    public static int shieldTransparency() {
        Integer v = st().shieldTransparency;
        return v == null ? 0 : clamp(v, 0, MAX_SHIELD_TRANSPARENCY);
    }

    public static void setShieldTransparency(int percent) {
        st().shieldTransparency = clamp(percent, 0, MAX_SHIELD_TRANSPARENCY);
    }

    /** Множитель альфы для щита в руке: 1 — непрозрачный, 0 — невидимый. */
    public static float shieldAlpha() {
        return 1f - shieldTransparency() / (float) MAX_SHIELD_TRANSPARENCY;
    }

    public static boolean shieldTranslucent() {
        return shieldTransparency() > 0;
    }

    // ---------------------------------------------------------------- предметы на полу

    /** id предмета -> размер в процентах. */
    public static Map<String, Integer> groundItems() {
        return Collections.unmodifiableMap(st().ground);
    }

    public static boolean addGroundItem(String id) {
        if (id == null || id.isEmpty()) return false;
        State s = st();
        if (s.ground.containsKey(id)) return false;
        s.ground.put(id, DEFAULT_ITEM_PERCENT);
        save();
        return true;
    }

    public static void setGroundPercent(String id, int percent) {
        State s = st();
        if (s.ground.containsKey(id)) s.ground.put(id, roundStep(percent));
    }

    public static void resetGroundItem(String id) {
        State s = st();
        if (s.ground.containsKey(id)) {
            s.ground.put(id, 100);
            save();
        }
    }

    public static void removeGroundItem(String id) {
        if (id == null) return;
        if (st().ground.remove(id) != null) save();
    }

    /** Множитель размера для предмета на полу (1 — ванильный размер). */
    public static float groundFactor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 1f;
        Identifier id = Registries.ITEM.getId(stack.getItem());
        if (id == null) return 1f;
        Integer pct = st().ground.get(id.toString());
        if (pct == null) return 1f;
        return Math.max(0.05f, pct / 100f);
    }
}
