package dev.ocl.client.util;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.gui.BindWheelScreen;
import dev.ocl.client.module.misc.BinderModule;
import dev.ocl.client.setting.KeybindSetting;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Запускает бинды Биндера по нажатию, зажатию, двойному нажатию и отпусканию клавиши.
 * Если на одной клавише для одного и того же события больше одного действия (бинды Биндера и клавиши функций),
 * открывается радиальное меню выбора. Для каждой клавиши его можно выключить — тогда выполняются все действия сразу.
 */
public final class BindDispatcher {
    private BindDispatcher() {}

    private static final class St { boolean down, holdFired; long downAt, lastPress; }

    private static final Map<Integer, St> states = new HashMap<>();
    /** Клавиши функций, которые сейчас «ждут выбора» в радиальном меню и поэтому не срабатывают сами. */
    private static final Set<KeybindSetting> blocked = Collections.newSetFromMap(new IdentityHashMap<>());
    private static List<Integer> radialOff;

    public static void init() { KeybindSetting.gate = blocked::contains; }

    public static void clear() {
        blocked.clear();
        states.clear();
    }

    // ------------------------------------------------------------------ радиальное меню на клавише

    private static List<Integer> off() {
        if (radialOff == null) radialOff = DataStore.load("bindkeys.json", new TypeToken<List<Integer>>() {}.getType(), new ArrayList<Integer>());
        return radialOff;
    }

    public static boolean radialEnabled(int code) { return !off().contains(code); }

    public static void setRadial(int code, boolean on) {
        List<Integer> l = off();
        if (on) l.remove((Integer) code);
        else if (!l.contains(code)) l.add(code);
        DataStore.save("bindkeys.json", l);
    }

    // ------------------------------------------------------------------ тик

    public static void tick(MinecraftClient mc, int wheelKeyCode, int holdMs, int doubleMs) {
        long win = mc.getWindow().getHandle();
        long now = System.currentTimeMillis();
        KeyActions.Snapshot snap = KeyActions.snapshot(false);

        // какие клавиши функций сейчас ждут выбора в радиальном меню
        blocked.clear();
        Set<Integer> arb = new HashSet<>();
        for (int code : snap.oclCodes()) {
            if (code == wheelKeyCode || !radialEnabled(code)) continue;
            if (snap.group(code, BindTrigger.PRESS).size() >= 2) {
                arb.add(code);
                for (KeyActions.Item i : snap.on(code)) if (i.setting != null && i.arbitrates()) blocked.add(i.setting);
            }
        }

        Set<Integer> codes = new HashSet<>();
        for (BindManager.Bind b : BindManager.all()) {
            if (b.key >= 0 && b.key != wheelKeyCode && b.value != null && !b.value.isBlank()) codes.add(b.key);
        }
        codes.addAll(arb);   // клавиши, где выбирают только между функциями (бинда может не быть)
        states.keySet().removeIf(k -> !codes.contains(k));

        for (int code : codes) {
            St st = states.computeIfAbsent(code, k -> new St());
            boolean down = BindManager.isDown(win, code);
            if (mc.currentScreen != null) {            // в меню ничего не запускаем, но состояние клавиши помним
                if (down && !st.down) st.holdFired = true;
                st.down = down;
                continue;
            }
            if (down && !st.down) {
                boolean dbl = st.lastPress > 0 && now - st.lastPress <= doubleMs;
                st.lastPress = dbl ? 0 : now;
                st.downAt = now;
                st.holdFired = false;
                st.down = true;
                if (dbl && !snap.group(code, BindTrigger.DOUBLE).isEmpty()) fire(mc, snap, code, BindTrigger.DOUBLE);
                else fire(mc, snap, code, BindTrigger.PRESS);
            } else if (down && !st.holdFired && now - st.downAt >= holdMs) {
                st.holdFired = true;
                fire(mc, snap, code, BindTrigger.HOLD);
            } else if (!down && st.down) {
                st.holdFired = false;
                fire(mc, snap, code, BindTrigger.RELEASE);
            }
            st.down = down;
        }
    }

    private static void fire(MinecraftClient mc, KeyActions.Snapshot snap, int code, BindTrigger t) {
        List<KeyActions.Item> group = snap.group(code, t);
        if (group.isEmpty()) return;
        if (group.size() >= 2 && radialEnabled(code)) {
            List<BindManager.Bind> entries = new ArrayList<>();
            for (KeyActions.Item i : group) {
                if (entries.size() >= 16) break;
                if (i.bind != null) { entries.add(i.bind); continue; }
                BindManager.Bind e = new BindManager.Bind();
                e.name = i.module.name;
                KeybindSetting k = i.setting;
                e.action = k::fire;
                entries.add(e);
            }
            mc.setScreen(new BindWheelScreen(entries, new KeybindSetting("tmp", code), BindManager.keyName(code) + " · " + t.label));
            return;
        }
        // колесо выключено (или действие одно): выполняем всё; клавиши функций сработают сами
        for (KeyActions.Item i : group) if (i.bind != null) BindManager.run(i.bind);
    }
}
