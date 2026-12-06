package dev.ocl.client.script;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.script.js.*;
import dev.ocl.client.setting.*;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** Модуль, созданный скриптом: появляется в меню, имеет настройки из module({...}). */
public final class ScriptModule extends Module {
    public final ScriptInstance inst;
    private final Map<String, Setting> byKey = new LinkedHashMap<>();
    private final JSObject settingsObj;

    // слежение за здоровьем и входом в мир
    private boolean wasInWorld, wasDead;
    private float lastHealth = -1;
    private long tickCount;

    public ScriptModule(ScriptInstance inst, String name, String description) {
        super(name, description, Category.SCRIPTS);
        this.inst = inst;
        this.settingsObj = inst.settings;
    }

    public JSObject settingsObject() { return settingsObj; }

    /** Создаёт настройки по описанию: {ключ: {type, default, min, max, step, options, label}} . */
    public void declare(JSObject defs) {
        if (defs == null) return;
        Interp in = inst.in;
        for (String key : defs.keys()) {
            if (!(defs.get(key) instanceof JSObject d)) continue;
            String type = d.get("type") instanceof String s ? s : "number";
            String label = d.get("label") instanceof String s && !s.isBlank() ? s : key;
            Object def = d.get("default");
            Setting st;
            switch (type) {
                case "bool": case "boolean": case "toggle":
                    st = new BoolSetting(label, JS.truthy(def));
                    break;
                case "mode": case "select": case "choice": {
                    java.util.List<String> opts = new ArrayList<>();
                    if (d.get("options") instanceof JSArray a) for (Object o : a.list) opts.add(JS.toStr(o));
                    if (opts.isEmpty()) opts.add("-");
                    st = new ModeSetting(label, def instanceof String s ? s : opts.get(0), opts.toArray(new String[0]));
                    break;
                }
                case "text": case "string":
                    st = new TextSetting(label, def == JS.UNDEF ? "" : JS.toStr(def), d.get("max") instanceof Double m ? (int) Math.min(256, m) : 128);
                    break;
                case "color":
                    st = new ColorSetting(label, parseColor(def, 0xFFFFFF));
                    break;
                case "key": case "bind":
                    st = new KeybindSetting(label, def instanceof String s ? keyCode(s) : (def instanceof Double dd ? dd.intValue() : KeybindSetting.NONE));
                    break;
                default: {
                    double min = d.get("min") instanceof Double x ? x : 0;
                    double max = d.get("max") instanceof Double x ? x : 100;
                    double step = d.get("step") instanceof Double x ? x : 1;
                    double dv = def instanceof Double x ? x : min;
                    st = new NumberSetting(label, dv, min, max, step);
                }
            }
            add(st);
            byKey.put(key, st);
        }
        sync();
    }

    /** Копирует значения из старой версии модуля при перезагрузке файла (по названию настройки и типу). */
    public void adopt(ScriptModule old) {
        for (Setting n : getSettings()) {
            for (Setting o : old.getSettings()) {
                if (o.name.equals(n.name) && o.getClass() == n.getClass()) n.load(o.save());
            }
        }
        sync();
    }

    public void sync() {
        for (var e : byKey.entrySet()) {
            Setting s = e.getValue();
            Object v;
            if (s instanceof BoolSetting b) v = b.get();
            else if (s instanceof NumberSetting n) v = n.get();
            else if (s instanceof ModeSetting m) v = m.get();
            else if (s instanceof TextSetting t) v = t.get();
            else if (s instanceof ColorSetting c) v = (double) c.get();
            else if (s instanceof KeybindSetting k) v = (double) k.get();
            else continue;
            settingsObj.put(e.getKey(), v);
        }
    }

    // ---------------- события ----------------
    @Override public void onEnable() {
        sync();
        inst.error = null;
        inst.errorCount = 0;
        inst.emit("enable");
    }

    @Override public void onDisable() {
        inst.emit("disable");
        inst.timers.clear();
        inst.saveStorageIfDirty();
    }

    @Override public void onTick() {
        tickCount++;
        sync();
        boolean inWorld = mc.player != null && mc.level != null;
        if (inWorld && !wasInWorld) { lastHealth = mc.player.getHealth(); wasDead = false; inst.emit("join"); }
        if (!inWorld) { wasInWorld = false; return; }
        wasInWorld = true;

        float hp = mc.player.getHealth();
        if (lastHealth >= 0 && hp < lastHealth - 0.01f && hp > 0) inst.emit("damage", (double) (lastHealth - hp), (double) hp);
        if (lastHealth >= 0 && hp > lastHealth + 0.01f) inst.emit("heal", (double) (hp - lastHealth), (double) hp);
        lastHealth = hp;
        boolean dead = mc.player.isDeadOrDying() || hp <= 0;
        if (dead && !wasDead) inst.emit("death");
        wasDead = dead;

        // клавиши из настроек типа key
        if (Mc26.screen() == null) {
            long w = mc.getWindow().handle();
            for (var e : byKey.entrySet()) {
                if (e.getValue() instanceof KeybindSetting k && k.consumePress(w, true)) inst.emit("key", e.getKey());
            }
        } else {
            for (Setting s : byKey.values()) if (s instanceof KeybindSetting k) k.consumePress(0, false);
        }

        // таймеры
        if (!inst.timers.isEmpty()) {
            for (ScriptInstance.Timer t : new ArrayList<>(inst.timers)) {
                if (tickCount < t.dueTick) continue;
                if (t.periodTicks > 0) t.dueTick = tickCount + t.periodTicks; else inst.timers.remove(t);
                inst.call(t.fn, inst.eventSteps(), inst.eventMs());
            }
        }
        inst.emit("tick", (double) tickCount);
        if ((tickCount & 63) == 0) inst.saveStorageIfDirty();
    }

    public long ticks() { return tickCount; }

    @Override public void renderHud(GuiGraphicsExtractor ctx) {
        if (!inst.handlers.containsKey("hud") || mc.player == null) return;
        ScriptApi.drawHud(inst, ctx);
    }

    /** Событие on("world", ctx => …): контекст рендера мира как объект Java. Только для скриптов с разрешением «java». */
    @Override public void renderWorld(WorldRenderContext ctx) {
        if (!inst.handlers.containsKey("world") || !inst.has("java") || inst.bridge == null) return;
        Object w;
        try { w = inst.bridge.wrap(ctx); } catch (RuntimeException e) { return; }
        inst.emit("world", w);
    }

    // ---------------- помощники ----------------
    public static int parseColor(Object v, int dflt) {
        if (v instanceof JSObject o && o.has("r")) {
            java.util.function.Function<Object, Integer> c = x -> x instanceof Double d ? Math.max(0, Math.min(255, (int) Math.round(d))) : 0;
            return c.apply(o.get("r")) << 16 | c.apply(o.get("g")) << 8 | c.apply(o.get("b"));
        }
        if (v instanceof Double d) return d.intValue() & 0xFFFFFF;
        if (v instanceof String s) {
            s = s.trim();
            if (s.startsWith("#")) s = s.substring(1);
            try { return (int) (Long.parseLong(s, 16) & 0xFFFFFF); } catch (NumberFormatException ignored) {}
        }
        return dflt;
    }

    public static int keyCode(String s) {
        s = s.trim().toUpperCase();
        if (s.length() == 1) {
            char c = s.charAt(0);
            if (c >= 'A' && c <= 'Z') return GLFW.GLFW_KEY_A + (c - 'A');
            if (c >= '0' && c <= '9') return GLFW.GLFW_KEY_0 + (c - '0');
        }
        if (s.matches("F([1-9]|1[0-2])")) return GLFW.GLFW_KEY_F1 + Integer.parseInt(s.substring(1)) - 1;
        switch (s) {
            case "SPACE": return GLFW.GLFW_KEY_SPACE;
            case "TAB": return GLFW.GLFW_KEY_TAB;
            case "LSHIFT": return GLFW.GLFW_KEY_LEFT_SHIFT;
            case "LCTRL": return GLFW.GLFW_KEY_LEFT_CONTROL;
            case "LALT": return GLFW.GLFW_KEY_LEFT_ALT;
            case "UP": return GLFW.GLFW_KEY_UP;
            case "DOWN": return GLFW.GLFW_KEY_DOWN;
            case "LEFT": return GLFW.GLFW_KEY_LEFT;
            case "RIGHT": return GLFW.GLFW_KEY_RIGHT;
            default: return KeybindSetting.NONE;
        }
    }
}
