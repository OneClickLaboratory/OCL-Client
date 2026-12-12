package dev.ocl.client.anim;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

/**
 * Данные анимаций (хранятся в config/oclclient/animations.json). Чистая Java.
 *
 * Анимация состоит из дорожек: каждая двигает один канал (рука, камера, окно, вспышка, ванильный взмах…).
 * У дорожки — ключевые кадры с режимом перехода у каждого ключа (плавность, ступенька, кривая Безье с ручками),
 * повторы кривой, волна, шум и своя формула. У анимации — запуски, условия, время, затухание, метки на таймлайне.
 * Все новые поля имеют значения по умолчанию, поэтому старые файлы читаются как раньше.
 */
public final class AnimDef {
    private AnimDef() {}

    private static final Gson GSON = new Gson();

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    private static double fin(double v) { return Double.isNaN(v) || Double.isInfinite(v) ? 0 : v; }

    /** Ключевой кадр: t — доля длительности 0..1, v — значение канала в этот момент. */
    public static final class Key {
        public double t, v;
        /** Как идти от этого ключа к следующему: «» — как задано у дорожки, иначе плавность, «hold» или «bezier». */
        public String ip = "";
        /** Автоматические ручки Безье (иначе берутся ix/iy/ox/oy). */
        public boolean auto = true;
        /** Ручки Безье: входная (ix ≤ 0) и выходная (ox ≥ 0) — смещение по времени (доля 0..1) и по значению. */
        public double ix, iy, ox, oy;

        public Key() {}
        public Key(double t, double v) { this.t = t; this.v = v; }

        public Key copy() {
            Key k = new Key(t, v);
            k.ip = ip; k.auto = auto; k.ix = ix; k.iy = iy; k.ox = ox; k.oy = oy;
            return k;
        }
    }

    /** Метка на таймлайне: в нужный момент запускает событие, другую анимацию или останавливает её. */
    public static final class Marker {
        public double t;
        /** fire — вызвать событие, play — запустить анимацию по названию, stop — остановить анимацию. */
        public String kind = "fire";
        public String arg = "";
        public double power = 1;

        public Marker() {}
        public Marker(double t, String kind, String arg) { this.t = t; this.kind = kind; this.arg = arg; }
    }

    public static final String[] ENVS = {"none", "decay", "rise", "bell"};
    public static final String[] ENV_TITLES = {"Постоянная", "Затухает", "Нарастает", "Колокол"};

    /** Дорожка: один канал и его ключевые кадры. Между кадрами значение меняется по режиму ключа или плавности дорожки. */
    public static final class Track {
        public String ch = "hand.rx";
        public String ease = "smooth";
        public List<Key> keys = new ArrayList<>();

        public String name = "";
        public boolean mute, lock;
        /** Итог = кривая × mul + off. */
        public double mul = 1, off = 0;
        /** Повторить кривую N раз за длительность; «туда-обратно»; задержка начала (доля 0..1). */
        public int cycles = 1;
        public boolean pingCycles;
        public double shift;
        /** Волна: амплитуда в единицах канала, частота в Гц, фаза 0..1. */
        public double waveAmp, waveFreq = 2, wavePhase;
        /** Шум (дрожь): амплитуда, частота в Гц, зерно. */
        public double noiseAmp, noiseFreq = 6;
        public int noiseSeed;
        /** Как волна и шум меняются по времени анимации: none / decay / rise / bell. */
        public String env = "none";
        /** Формула вместо значения (см. AnimExpr), пусто — не используется. */
        public String expr = "";

        public Track() {}

        public Track(String ch, String ease, double... tv) {
            this.ch = ch;
            this.ease = ease;
            for (int i = 0; i + 1 < tv.length; i += 2) keys.add(new Key(tv[i], tv[i + 1]));
        }

        public void sort() { keys.sort((a, b) -> Double.compare(a.t, b.t)); }

        // ---- ручки Безье

        private double autoSlope(int i) {
            int n = keys.size();
            if (i <= 0 || i >= n - 1) return 0;
            Key p = keys.get(i - 1), k = keys.get(i), q = keys.get(i + 1);
            double s1 = (k.v - p.v) / Math.max(1e-9, k.t - p.t), s2 = (q.v - k.v) / Math.max(1e-9, q.t - k.t);
            if (s1 * s2 <= 0) return 0;
            return 2 * s1 * s2 / (s1 + s2);
        }

        /** Выходная ручка ключа i: {смещение по времени ≥ 0, смещение по значению}. */
        public double[] outHandle(int i) {
            if (i < 0 || i >= keys.size() - 1) return new double[]{0, 0};
            Key k = keys.get(i);
            double span = keys.get(i + 1).t - k.t;
            if (!k.auto) return new double[]{clamp(k.ox, 0, span), k.oy};
            double dt = span / 3;
            return new double[]{dt, autoSlope(i) * dt};
        }

        /** Входная ручка ключа i: {смещение по времени ≤ 0, смещение по значению}. */
        public double[] inHandle(int i) {
            if (i <= 0 || i >= keys.size()) return new double[]{0, 0};
            Key k = keys.get(i);
            double span = k.t - keys.get(i - 1).t;
            if (!k.auto) return new double[]{clamp(k.ix, -span, 0), k.iy};
            double dt = -span / 3;
            return new double[]{dt, autoSlope(i) * dt};
        }

        private static double cubic(double a, double b, double c, double d, double s) {
            double u = 1 - s;
            return u * u * u * a + 3 * u * u * s * b + 3 * u * s * s * c + s * s * s * d;
        }

        private double bezier(int i, Key a, Key b, double t) {
            double[] oh = outHandle(i), ih = inHandle(i + 1);
            double span = b.t - a.t;
            double sum = oh[0] - ih[0];
            double k = sum > span && sum > 1e-12 ? span / sum : 1;     // ручки не должны пересекаться — иначе время пошло бы назад
            double x0 = a.t, x1 = a.t + oh[0] * k, x2 = b.t + ih[0] * k, x3 = b.t;
            double y0 = a.v, y1 = a.v + oh[1] * k, y2 = b.v + ih[1] * k, y3 = b.v;
            double lo = 0, hi = 1, s = (t - x0) / (x3 - x0);
            for (int it = 0; it < 22; it++) {
                if (cubic(x0, x1, x2, x3, s) < t) lo = s; else hi = s;
                s = (lo + hi) / 2;
            }
            return cubic(y0, y1, y2, y3, s);
        }

        /** Чистая кривая по ключам (без повторов, волны, шума и формулы). t — 0..1. */
        public double curve(double t) {
            int n = keys.size();
            if (n == 0) return 0;
            Key first = keys.get(0), last = keys.get(n - 1);
            if (n == 1 || t <= first.t) return first.v;
            if (t >= last.t) return last.v;
            for (int i = 0; i + 1 < n; i++) {
                Key a = keys.get(i), b = keys.get(i + 1);
                if (t < a.t || t > b.t) continue;
                double span = b.t - a.t;
                if (span <= 1e-9) return b.v;
                String mode = a.ip == null || a.ip.isEmpty() ? ease : a.ip;
                if (Easing.HOLD.equals(mode)) return t >= b.t ? b.v : a.v;
                if (Easing.BEZIER.equals(mode)) return bezier(i, a, b, t);
                return a.v + (b.v - a.v) * Easing.apply(mode, (t - a.t) / span);
            }
            return last.v;
        }

        private double timeMap(double t) {
            double x = t - shift;
            if (cycles <= 1) return clamp(x, 0, 1);
            double xc = clamp(x, 0, 1) * cycles;
            int idx = Math.min(cycles - 1, (int) Math.floor(xc));
            double fr = xc - idx;
            if (pingCycles && (idx & 1) == 1) fr = 1 - fr;
            return fr;
        }

        private int cycleIndex(double t) {
            if (cycles <= 1) return 0;
            return Math.min(cycles - 1, (int) Math.floor(clamp(t - shift, 0, 1) * cycles));
        }

        private double envelope(double t) {
            if (env == null) return 1;
            switch (env) {
                case "decay": return clamp(1 - t, 0, 1);
                case "rise": return clamp(t, 0, 1);
                case "bell": return Math.sin(Math.PI * clamp(t, 0, 1));
                default: return 1;
            }
        }

        /** Значение дорожки в момент t (0..1) анимации длиной durMs при силе запуска power. */
        public double at(double t, double durMs, double power) {
            double v = curve(timeMap(t)) * mul + off;
            double s = t * durMs / 1000.0;
            if (waveAmp != 0 || noiseAmp != 0) {
                double e = envelope(t);
                if (waveAmp != 0) v += waveAmp * e * Math.sin(2 * Math.PI * (waveFreq * s + wavePhase));
                if (noiseAmp != 0) v += noiseAmp * e * AnimExpr.noise(noiseFreq * s + noiseSeed * 31.7);
            }
            if (expr != null && !expr.isEmpty()) {
                AnimExpr ex = AnimExpr.get(expr);
                if (ex != null) v = ex.eval(t, s, v, durMs / 1000.0, power, cycleIndex(t));
            }
            return v;
        }

        public double at(double t) { return at(t, 1000, 1); }

        public Track copy() { return GSON.fromJson(GSON.toJson(this), Track.class); }
    }

    /** Одна анимация: когда запускается, как долго идёт и что двигает. */
    public static final class Anim {
        public String id = "";
        public String name = "Новая анимация";
        public boolean on = true;
        /** Событие-запуск: один из AnimEvents или имя своего события. */
        public String trigger = "swing";
        /** Дополнительные запуски: анимация стартует и по ним тоже. */
        public List<String> more = new ArrayList<>();
        /** Условие по подробностям события: через запятую, «!» — исключить. Пусто — всегда. */
        public String filter = "";
        /** Условие по состоянию игрока (на земле, бег, в воде…): через запятую, «!» — наоборот, нужны все. */
        public String when = "";
        /** Событие, которое останавливает анимацию (с затуханием). */
        public String stopOn = "";
        /** Какую анимацию запустить сразу после этой (по названию). */
        public String next = "";
        public String folder = "";
        public int duration = 300;      // мс
        public int delay = 0;           // мс до начала
        public int cooldown = 0;        // мс между запусками
        public int power = 100;         // % силы
        public int speed = 100;         // % скорости проигрывания
        public int fadeIn = 0, fadeOut = 0; // мс плавного включения и выключения
        public int loops = 1;           // 0 — пока не остановят
        public boolean ping = false;    // каждый второй повтор идёт назад
        public String repeat = "restart"; // restart | ignore | stack
        public int color = 0xFFFFFF;    // цвет вспышки (RGB)
        public List<Track> tracks = new ArrayList<>();
        public List<Marker> marks = new ArrayList<>();

        public boolean hasTrigger(String ev) {
            if (ev == null) return false;
            return ev.equals(trigger) || (more != null && more.contains(ev));
        }

        public Track track(String ch) {
            for (Track t : tracks) if (t.ch.equals(ch)) return t;
            return null;
        }

        public Anim copy() { return GSON.fromJson(GSON.toJson(this), Anim.class); }
    }

    /** Весь файл. */
    public static final class Store {
        public List<Anim> anims = new ArrayList<>();
        /** Свои события (их можно вызывать из Graphs: anim.fire("имя")). */
        public List<String> events = new ArrayList<>();
        public int nextId = 1;

        /** Приводит данные к допустимому виду после чтения файла. */
        public void fix() {
            if (anims == null) anims = new ArrayList<>();
            if (events == null) events = new ArrayList<>();
            for (Anim a : anims) fixAnim(a);
            for (Anim a : anims) if (a.id == null || a.id.isEmpty()) a.id = newId();
        }

        public void fixAnim(Anim a) {
            if (a.name == null) a.name = "Анимация";
            if (a.trigger == null) a.trigger = "swing";
            if (a.filter == null) a.filter = "";
            if (a.when == null) a.when = "";
            if (a.stopOn == null) a.stopOn = "";
            if (a.next == null) a.next = "";
            if (a.folder == null) a.folder = "";
            if (a.repeat == null) a.repeat = "restart";
            if (a.more == null) a.more = new ArrayList<>();
            a.more.removeIf(s -> s == null || s.isEmpty() || s.equals(a.trigger));
            if (a.tracks == null) a.tracks = new ArrayList<>();
            if (a.marks == null) a.marks = new ArrayList<>();
            a.duration = Math.max(20, Math.min(20000, a.duration));
            a.delay = Math.max(0, Math.min(20000, a.delay));
            a.cooldown = Math.max(0, Math.min(60000, a.cooldown));
            a.loops = Math.max(0, Math.min(100, a.loops));
            a.power = Math.max(0, Math.min(500, a.power));
            a.speed = Math.max(10, Math.min(1000, a.speed));
            a.fadeIn = Math.max(0, Math.min(20000, a.fadeIn));
            a.fadeOut = Math.max(0, Math.min(20000, a.fadeOut));
            a.tracks.removeIf(t -> t == null);
            for (Track t : a.tracks) fixTrack(t);
            a.marks.removeIf(m -> m == null);
            for (Marker m : a.marks) {
                m.t = clamp(fin(m.t), 0, 1);
                if (m.kind == null || !(m.kind.equals("fire") || m.kind.equals("play") || m.kind.equals("stop"))) m.kind = "fire";
                if (m.arg == null) m.arg = "";
                m.power = clamp(fin(m.power), 0, 5);
            }
            a.marks.sort((x, y) -> Double.compare(x.t, y.t));
        }

        private void fixTrack(Track t) {
            if (t.ch == null) t.ch = "hand.rx";
            if (t.name == null) t.name = "";
            if (t.keys == null) t.keys = new ArrayList<>();
            if (t.ease == null || !Easing.known(t.ease)) t.ease = "smooth";
            if (t.env == null || !java.util.Arrays.asList(ENVS).contains(t.env)) t.env = "none";
            if (t.expr == null) t.expr = "";
            t.cycles = Math.max(1, Math.min(64, t.cycles));
            t.mul = fin(t.mul);
            t.off = fin(t.off);
            t.shift = clamp(fin(t.shift), -1, 1);
            t.waveAmp = fin(t.waveAmp);
            t.waveFreq = clamp(fin(t.waveFreq), 0, 200);
            t.wavePhase = fin(t.wavePhase);
            t.noiseAmp = fin(t.noiseAmp);
            t.noiseFreq = clamp(fin(t.noiseFreq), 0, 200);
            t.keys.removeIf(k -> k == null);
            for (Key k : t.keys) {
                k.t = clamp(fin(k.t), 0, 1);
                k.v = fin(k.v);
                if (!Easing.knownMode(k.ip)) k.ip = "";
                if (k.ip == null) k.ip = "";
                k.ix = Math.min(0, fin(k.ix));
                k.ox = Math.max(0, fin(k.ox));
                k.iy = fin(k.iy);
                k.oy = fin(k.oy);
            }
            t.sort();
        }

        public Anim find(String name) {
            if (name == null) return null;
            for (Anim a : anims) if (a.name.equalsIgnoreCase(name.strip())) return a;
            return null;
        }

        public Anim byId(String id) {
            for (Anim a : anims) if (a.id.equals(id)) return a;
            return null;
        }

        public String newId() { return "a" + (nextId++); }
    }
}
