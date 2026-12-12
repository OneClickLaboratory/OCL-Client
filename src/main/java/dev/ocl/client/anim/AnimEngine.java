package dev.ocl.client.anim;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.util.DataStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Движок анимаций. Работает только на клиенте: ничего не отправляется на сервер и не меняет игру — анимации лишь
 * сдвигают руку, камеру, окно и рисуют вспышку на экране игрока, а ванильные каналы ослабляют или усиливают штатные
 * анимации (взмах руки, подъём предмета).
 *
 * Как это устроено: событие (fire) запускает подходящие анимации, каждая идёт по времени и в любой момент отдаёт
 * значения каналов (value). Хуки в рендере (AnimHooks и миксины) читают эти значения каждый кадр. Анимация может плавно
 * включаться и выключаться, идти с другой скоростью, запускать на своём таймлайне события и другие анимации,
 * останавливаться по событию и передавать эстафету следующей. Graphs управляют движком через объект anim (script/AnimApi).
 * Чистая Java, кроме вызовов ScriptManager (события в Graphs).
 */
public final class AnimEngine {
    private AnimEngine() {}

    private static final String FILE = "animations.json";
    private static AnimDef.Store store;
    private static boolean dirty;
    private static long dirtyAt;

    private static boolean running;
    private static double master = 1.0;
    private static boolean camOn = true, handOn = true, screenOn = true, flashOn = true;

    private static final List<Inst> ACTIVE = new ArrayList<>();
    private static final Map<String, Hold> HOLDS = new HashMap<>();
    private static final Map<String, Long> LAST = new HashMap<>();
    private static final Set<String> STATES = new HashSet<>();
    private static int depth, fires, scriptCalls, markDepth;

    /** Просмотр в редакторе: анимация «заморожена» в одной точке времени. */
    private static Inst scrub;
    /** Просмотр в редакторе: слышна только эта дорожка (соло). */
    private static AnimDef.Track solo;

    private static final long NONE = Long.MIN_VALUE;

    // ------------------------------------------------------------------ хранилище

    public static AnimDef.Store store() {
        if (store == null) load();
        return store;
    }

    public static void load() {
        store = DataStore.load(FILE, new TypeToken<AnimDef.Store>() {}.getType(), null);
        if (store == null) store = new AnimDef.Store();
        store.fix();
    }

    public static void markDirty() {
        dirty = true;
        dirtyAt = System.currentTimeMillis();
    }

    /** Сохраняет файл, если были изменения (force — сразу, иначе не чаще раза в секунду). */
    public static void flush(boolean force) {
        if (!dirty || store == null) return;
        if (!force && System.currentTimeMillis() - dirtyAt < 1000) return;
        dirty = false;
        DataStore.save(FILE, store);
    }

    // ------------------------------------------------------------------ настройки и состояние

    /** Из модуля «Анимации»: общая сила (%) и какие группы каналов разрешены. */
    public static void configure(double masterPercent, boolean cam, boolean hand, boolean screen, boolean flash) {
        master = Math.max(0, Math.min(5, masterPercent / 100.0));
        camOn = cam;
        handOn = hand;
        screenOn = screen;
        flashOn = flash;
    }

    public static void setRunning(boolean on) {
        running = on;
        if (!on) {
            ACTIVE.clear();
            HOLDS.clear();
            scrub = null;
        }
    }

    public static boolean isRunning() { return running; }

    /** Есть ли сейчас хоть что-то, что двигается (быстрая проверка для хуков). */
    public static boolean anyActive() { return running && (!ACTIVE.isEmpty() || !HOLDS.isEmpty() || scrub != null); }

    /** Состояние игрока для условия «Когда» (ground, air, sprint…); выставляет модуль каждый тик. */
    public static void setState(String id, boolean on) {
        if (on) STATES.add(id); else STATES.remove(id);
    }

    public static boolean hasState(String id) { return STATES.contains(id); }

    /** Условие по состояниям: слова через запятую, все должны выполняться, «!» — наоборот. */
    public static boolean whenOk(String when) {
        if (when == null || when.isBlank()) return true;
        for (String tok : when.toLowerCase(Locale.ROOT).split(",")) {
            tok = tok.strip();
            if (tok.isEmpty()) continue;
            boolean neg = tok.startsWith("!");
            if (neg) tok = tok.substring(1).strip();
            if (STATES.contains(tok) == neg) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ внутренности

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    private static double smooth(double u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static final class Inst {
        final AnimDef.Anim a;
        final long start, durNs, fadeInNs, fadeOutNs;
        final double power;
        final boolean synthetic;
        /** ≥ 0 — время заморожено на этой доле (просмотр в редакторе). */
        double fixed = -1;
        long stopAt = NONE;
        double lastAbs = -1;

        Inst(AnimDef.Anim a, long start, long durNs, double power, boolean synthetic) {
            this.a = a;
            this.start = start;
            this.durNs = Math.max(1, durNs);
            this.power = power;
            this.synthetic = synthetic;
            this.fadeInNs = a.fadeIn * 1_000_000L;
            this.fadeOutNs = a.fadeOut * 1_000_000L;
        }

        long totalNs() { return a.loops > 0 ? durNs * a.loops : Long.MAX_VALUE; }

        boolean finished(long now) {
            if (fixed >= 0) return false;
            if (stopAt != NONE && now >= stopAt + fadeOutNs) return true;
            return a.loops > 0 && now - start >= durNs * a.loops;
        }

        double phase(long now) {
            if (fixed >= 0) return fixed;
            double p = (double) (now - start) / (double) durNs;
            double t = p - Math.floor(p);
            if (a.ping && (((long) Math.floor(p)) & 1L) == 1L) t = 1 - t;
            return t;
        }

        /** Вес 0..1: плавное включение, выключение в конце и после остановки. */
        double weight(long now) {
            if (fixed >= 0) return 1;
            double w = 1;
            long el = now - start;
            if (fadeInNs > 0 && el < fadeInNs) w *= smooth((double) el / fadeInNs);
            if (stopAt != NONE) {
                long since = now - stopAt;
                if (since > 0) w *= fadeOutNs <= 0 ? 0 : smooth(1 - (double) since / fadeOutNs);
            } else if (a.loops > 0 && fadeOutNs > 0) {
                long rem = durNs * a.loops - el;
                if (rem < fadeOutNs) w *= smooth((double) rem / fadeOutNs);
            }
            return w;
        }

        double sample(String ch, long now) {
            if (fixed < 0 && (now < start || finished(now))) return 0;
            double t = phase(now);
            double durMs = a.duration;
            double sum = 0;
            for (int i = 0; i < a.tracks.size(); i++) {
                AnimDef.Track tr = a.tracks.get(i);
                if (tr.mute || !tr.ch.equals(ch)) continue;
                if (solo != null && tr != solo) continue;
                sum += tr.at(t, durMs, power);
            }
            return sum * (a.power / 100.0) * power * weight(now);
        }
    }

    private static final class Hold {
        double from, to;
        long start, dur;
        String ease = "smooth";
        boolean drop;

        double at(long now) {
            if (dur <= 0 || now - start >= dur) return to;
            return from + (to - from) * Easing.apply(ease, (double) (now - start) / (double) dur);
        }
    }

    private static boolean groupOn(String ch) {
        if (ch.startsWith("cam.")) return camOn;
        if (ch.startsWith("screen.")) return screenOn;
        if (ch.startsWith("ui.")) return true;
        if (ch.equals("flash")) return flashOn;
        return handOn;
    }

    // ------------------------------------------------------------------ значения каналов (каждый кадр)

    /** Значение канала только от анимации с таким названием (блоки интерфейса читают свою анимацию, а не чужие). */
    public static double valueOf(String animName, String ch) {
        if (!running || ACTIVE.isEmpty() || animName == null || animName.isBlank()) return 0;
        String n = animName.strip();
        long now = System.nanoTime();
        double sum = 0;
        for (int i = 0; i < ACTIVE.size(); i++) {
            Inst in = ACTIVE.get(i);
            if (!in.synthetic && in.a.name.equalsIgnoreCase(n)) sum += in.sample(ch, now);
        }
        return sum * master;
    }

    /** Сумма всех идущих анимаций и удерживаемых значений по каналу; 0 — «как обычно». */
    public static double value(String ch) {
        if (!running || (ACTIVE.isEmpty() && HOLDS.isEmpty() && scrub == null) || !groupOn(ch)) return 0;
        long now = System.nanoTime();
        double sum = 0;
        for (int i = 0; i < ACTIVE.size(); i++) sum += ACTIVE.get(i).sample(ch, now);
        if (scrub != null) sum += scrub.sample(ch, now);
        Hold h = HOLDS.get(ch);
        if (h != null) sum += h.at(now);
        AnimChannels.Ch c = AnimChannels.get(ch);
        if (c != null) sum = clamp(sum * master, c.min() * 1.5, c.max() * 1.5);
        else sum *= master;
        return sum;
    }

    public static float camYaw() { return (float) value("cam.yaw"); }
    public static float camPitch() { return (float) value("cam.pitch"); }
    public static float fovDelta() { return (float) value("cam.fov"); }

    public static float screenX() { return (float) value("screen.x"); }
    public static float screenY() { return (float) value("screen.y"); }
    public static float screenScale() { return (float) clamp(1 + value("screen.s") / 100.0, 0.05, 3.0); }

    private static double vanillaFactor(String ch) {
        return clamp(1 + value(ch) / 100.0, 0, 5);
    }

    /** Из миксина руки: прогресс ванильного взмаха с учётом канала vanilla.swing. */
    public static float vanillaSwing(float progress) {
        if (!anyActive()) return progress;
        return (float) (progress * vanillaFactor("vanilla.swing"));
    }

    /** Из миксина руки: прогресс ванильного подъёма предмета (0 — предмет поднят) с учётом канала vanilla.equip. */
    public static float vanillaEquip(float progress) {
        if (!anyActive()) return progress;
        return (float) (progress * vanillaFactor("vanilla.equip"));
    }

    /** Цвет вспышки (ARGB) или 0, если вспышки нет. */
    public static int flashArgb() {
        if (!running || !flashOn || (ACTIVE.isEmpty() && HOLDS.isEmpty() && scrub == null)) return 0;
        long now = System.nanoTime();
        double w = 0, r = 0, g = 0, b = 0;
        int n = ACTIVE.size() + (scrub != null ? 1 : 0);
        for (int i = 0; i < n; i++) {
            Inst in = i < ACTIVE.size() ? ACTIVE.get(i) : scrub;
            double v = in.sample("flash", now);
            if (v <= 0) continue;
            int c = in.a.color;
            w += v; r += ((c >> 16) & 255) * v; g += ((c >> 8) & 255) * v; b += (c & 255) * v;
        }
        Hold h = HOLDS.get("flash");
        if (h != null) {
            double v = h.at(now);
            if (v > 0) { w += v; r += 255 * v; g += 255 * v; b += 255 * v; }
        }
        if (w <= 0) return 0;
        int al = (int) Math.round(Math.min(100, w * master) * 2.55);
        if (al <= 0) return 0;
        return al << 24 | ((int) Math.round(r / w) & 255) << 16 | ((int) Math.round(g / w) & 255) << 8 | ((int) Math.round(b / w) & 255);
    }

    // ------------------------------------------------------------------ запуск

    private static boolean start(AnimDef.Anim a, double power, boolean forced) {
        if (!running || a == null || a.tracks.isEmpty()) return false;
        long now = System.nanoTime();
        if (!forced && !whenOk(a.when)) return false;
        if (!forced && a.cooldown > 0 && !a.id.isEmpty()) {
            Long last = LAST.get(a.id);
            if (last != null && now - last < a.cooldown * 1_000_000L) return false;
        }
        int same = 0;
        for (Inst i : ACTIVE) if (i.a == a && i.stopAt == NONE) same++;
        if (same > 0) {
            if ("ignore".equals(a.repeat) && !forced) return false;
            if ("stack".equals(a.repeat) && !forced) { if (same >= 4) return false; }
            else ACTIVE.removeIf(i -> i.a == a);
        }
        if (ACTIVE.size() >= 64) return false;
        if (!a.id.isEmpty()) LAST.put(a.id, now);
        long dur = (long) (a.duration * 1_000_000.0 * 100.0 / Math.max(10, a.speed));
        ACTIVE.add(new Inst(a, now + a.delay * 1_000_000L, dur, clamp(power, 0, 5), false));
        return true;
    }

    /** Запустить анимацию (учитывает условие, кулдаун и правило повторного запуска). */
    public static boolean play(AnimDef.Anim a, double power) { return start(a, power, false); }

    /** Проверочный запуск из редактора: без кулдауна и условий. */
    public static boolean test(AnimDef.Anim a) { return start(a, 1, true); }

    public static boolean playByName(String name, double power) {
        AnimDef.Anim a = store().find(name);
        return a != null && start(a, power, false);
    }

    /** Остановить анимацию по названию; пустое название — все. Анимации с затуханием гаснут плавно. */
    public static void stop(String name) {
        if (name == null || name.isBlank()) { ACTIVE.clear(); return; }
        final String n = name.strip();
        long now = System.nanoTime();
        for (Inst i : new ArrayList<>(ACTIVE)) {
            if (i.synthetic || !i.a.name.equalsIgnoreCase(n)) continue;
            if (i.fadeOutNs > 0) { if (i.stopAt == NONE) i.stopAt = now; }
            else ACTIVE.remove(i);
        }
    }

    private static void stopAnim(AnimDef.Anim a) {
        long now = System.nanoTime();
        for (Inst i : new ArrayList<>(ACTIVE)) {
            if (i.a != a) continue;
            if (i.fadeOutNs > 0) { if (i.stopAt == NONE) i.stopAt = now; }
            else ACTIVE.remove(i);
        }
    }

    /** Остановить только эту анимацию сразу (для редактора). */
    public static void kill(AnimDef.Anim a) { ACTIVE.removeIf(i -> i.a == a); }

    public static boolean playing(String name) {
        if (name == null) return false;
        long now = System.nanoTime();
        for (Inst i : ACTIVE) if (!i.synthetic && i.a.name.equalsIgnoreCase(name.strip()) && !i.finished(now)) return true;
        return false;
    }

    public static boolean isPlaying(AnimDef.Anim a) {
        long now = System.nanoTime();
        for (Inst i : ACTIVE) if (i.a == a && !i.finished(now)) return true;
        return false;
    }

    /** Где сейчас идёт анимация (0..1) — для бегунка в редакторе; -1 — не идёт. */
    public static double progress(AnimDef.Anim a) {
        long now = System.nanoTime();
        for (int k = ACTIVE.size() - 1; k >= 0; k--) {
            Inst i = ACTIVE.get(k);
            if (i.a != a || i.finished(now)) continue;
            return now < i.start ? 0 : i.phase(now);
        }
        return -1;
    }

    /** Просмотр в редакторе: показать анимацию «замороженной» на доле phase (0..1). null — выключить. */
    public static void scrub(AnimDef.Anim a, double phase) {
        if (a == null || !running) { scrub = null; return; }
        if (scrub == null || scrub.a != a) {
            scrub = new Inst(a, 0, (long) (a.duration * 1_000_000.0), 1, true);
        }
        scrub.fixed = clamp(phase, 0, 1);
    }

    public static void clearScrub() { scrub = null; }

    /** Просмотр в редакторе: оставить звучащей только одну дорожку (null — все). */
    public static void setSolo(AnimDef.Track t) { solo = t; }

    /**
     * Событие: запускает все включённые анимации с этим запуском, условием и состоянием, останавливает те, у кого оно
     * указано в «Остановить по», затем сообщает Graphs (on("anim", …)). ctx — подробности события для условия.
     * Возвращает, сколько анимаций запущено.
     */
    public static int fire(String event, double power, String ctx) {
        if (!running || event == null || event.isEmpty()) return 0;
        String c = ctx == null ? "" : ctx;
        int n = 0;
        List<AnimDef.Anim> list = store().anims;
        for (int i = 0; i < list.size(); i++) {
            AnimDef.Anim a = list.get(i);
            if (!a.on) continue;
            if (!a.stopOn.isEmpty() && event.equals(a.stopOn)) stopAnim(a);
            if (!a.hasTrigger(event) || !matches(a.filter, c)) continue;
            if (start(a, power, false)) n++;
        }
        notifyScripts(event, power, c);
        return n;
    }

    public static int fire(String event) { return fire(event, 1, ""); }

    /** Условие: слова через запятую (хотя бы одно должно встретиться в тексте), слово с «!» — исключает. */
    public static boolean matches(String filter, String ctx) {
        if (filter == null || filter.isBlank()) return true;
        String c = ctx == null ? "" : ctx.toLowerCase(Locale.ROOT);
        boolean any = false, ok = false;
        for (String tok : filter.toLowerCase(Locale.ROOT).split(",")) {
            tok = tok.strip();
            if (tok.isEmpty()) continue;
            if (tok.startsWith("!")) {
                String w = tok.substring(1).strip();
                if (!w.isEmpty() && c.contains(w)) return false;
            } else {
                any = true;
                if (c.contains(tok)) ok = true;
            }
        }
        return !any || ok;
    }

    // ------------------------------------------------------------------ управление из Graphs

    /** Импульс: канал плавно идёт к значению и возвращается (из Graphs: anim.pulse). */
    public static boolean pulse(String ch, double amount, double ms, String ease) {
        if (!running || !AnimChannels.known(ch)) return false;
        AnimDef.Anim a = new AnimDef.Anim();
        a.name = "~pulse";
        a.id = "";
        a.duration = (int) clamp(ms, 20, 20000);
        a.tracks.add(new AnimDef.Track(ch, Easing.known(ease) ? ease : "smooth", 0, 0, 0.5, amount, 1, 0));
        if (ACTIVE.size() >= 64) return false;
        ACTIVE.add(new Inst(a, System.nanoTime(), a.duration * 1_000_000L, 1, true));
        return true;
    }

    /** Плавно привести канал к значению и держать его (из Graphs: anim.tween). */
    public static boolean tween(String ch, double to, double ms, String ease) {
        if (!running || !AnimChannels.known(ch)) return false;
        long now = System.nanoTime();
        Hold h = new Hold();
        Hold old = HOLDS.get(ch);
        h.from = old == null ? 0 : old.at(now);
        AnimChannels.Ch c = AnimChannels.get(ch);
        h.to = clamp(to, c.min(), c.max());
        h.start = now;
        h.dur = (long) (clamp(ms, 0, 60000) * 1_000_000.0);
        h.ease = Easing.known(ease) ? ease : "smooth";
        HOLDS.put(ch, h);
        return true;
    }

    /** Вернуть удерживаемый канал в ноль за ms; пустой канал — все. */
    public static void release(String ch, double ms) {
        long now = System.nanoTime();
        List<String> keys = new ArrayList<>();
        if (ch == null || ch.isBlank()) keys.addAll(HOLDS.keySet()); else keys.add(ch);
        for (String k : keys) {
            Hold old = HOLDS.get(k);
            if (old == null) continue;
            Hold h = new Hold();
            h.from = old.at(now);
            h.to = 0;
            h.start = now;
            h.dur = (long) (clamp(ms, 0, 60000) * 1_000_000.0);
            h.ease = "smooth";
            h.drop = true;
            HOLDS.put(k, h);
        }
    }

    /** Не больше 128 вызовов управления из скриптов за тик. */
    public static boolean allowScriptCall() { return ++scriptCalls <= 128; }

    // ------------------------------------------------------------------ каждый тик

    public static void update() {
        fires = 0;
        scriptCalls = 0;
        if (ACTIVE.isEmpty() && HOLDS.isEmpty()) return;
        long now = System.nanoTime();
        for (Inst i : new ArrayList<>(ACTIVE)) {
            if (!i.synthetic && !i.a.marks.isEmpty()) runMarks(i, now);
            if (!i.finished(now)) continue;
            ACTIVE.remove(i);
            if (i.synthetic) continue;
            notifyEnd(i.a.name);
            if (i.stopAt == NONE && !i.a.next.isEmpty() && markDepth < 3) {
                markDepth++;
                try { playByName(i.a.next, i.power); } finally { markDepth--; }
            }
        }
        HOLDS.entrySet().removeIf(e -> e.getValue().drop && now - e.getValue().start >= e.getValue().dur);
    }

    /** Метки таймлайна: срабатывают, когда игра проходит их момент (с точностью до тика). */
    private static void runMarks(Inst in, long now) {
        if (now < in.start) return;
        long el = Math.min(now - in.start, in.a.loops > 0 ? in.durNs * in.a.loops : Long.MAX_VALUE);
        double abs = (double) el / in.durNs;
        double prev = in.lastAbs;
        in.lastAbs = abs;
        if (markDepth >= 3) return;
        int fromLoop = prev < 0 ? 0 : (int) Math.floor(prev);
        int toLoop = (int) Math.floor(abs);
        if (toLoop - fromLoop > 40) fromLoop = toLoop - 40;
        for (int loop = fromLoop; loop <= toLoop; loop++) {
            if (in.a.loops > 0 && loop >= in.a.loops) break;     // за последним повтором меток нет
            double lo = loop == fromLoop && prev >= 0 ? prev - loop : -1;
            double hi = loop == toLoop ? abs - loop : 1;
            boolean odd = in.a.ping && (loop & 1) == 1;
            for (AnimDef.Marker m : new ArrayList<>(in.a.marks)) {
                double u = odd ? 1 - m.t : m.t;
                if (u > lo && u <= hi) fireMark(m, in.power);
            }
        }
    }

    private static void fireMark(AnimDef.Marker m, double power) {
        if (m.arg == null || m.arg.isEmpty()) return;
        markDepth++;
        try {
            switch (m.kind) {
                case "play": playByName(m.arg, power * m.power); break;
                case "stop": stop(m.arg); break;
                default: fire(m.arg, power * m.power, "marker"); break;
            }
        } finally {
            markDepth--;
        }
    }

    private static void notifyScripts(String event, double power, String ctx) {
        if (depth >= 3 || ++fires > 200) return;
        depth++;
        try {
            dev.ocl.client.script.ScriptManager.onAnim(event, power, ctx);
        } catch (Throwable ignored) {
            // ошибка в скрипте не должна ломать игру
        } finally {
            depth--;
        }
    }

    private static void notifyEnd(String name) {
        if (depth >= 3) return;
        depth++;
        try {
            dev.ocl.client.script.ScriptManager.onAnimEnd(name);
        } catch (Throwable ignored) {
        } finally {
            depth--;
        }
    }
}
