package dev.ocl.client.anim;

import java.util.ArrayList;
import java.util.List;

/** Данные анимаций (хранятся в config/oclclient/animations.json). Чистая Java. */
public final class AnimDef {
    private AnimDef() {}

    /** Ключевой кадр: t — доля длительности 0..1, v — значение канала в этот момент. */
    public static final class Key {
        public double t, v;
        public Key() {}
        public Key(double t, double v) { this.t = t; this.v = v; }
    }

    /** Дорожка: один канал и его ключевые кадры. Между кадрами значение меняется по плавности дорожки. */
    public static final class Track {
        public String ch = "hand.rx";
        public String ease = "smooth";
        public List<Key> keys = new ArrayList<>();

        public Track() {}
        public Track(String ch, String ease, double... tv) {
            this.ch = ch;
            this.ease = ease;
            for (int i = 0; i + 1 < tv.length; i += 2) keys.add(new Key(tv[i], tv[i + 1]));
        }

        public void sort() { keys.sort((a, b) -> Double.compare(a.t, b.t)); }

        public double at(double t) {
            int n = keys.size();
            if (n == 0) return 0;
            Key first = keys.get(0), last = keys.get(n - 1);
            if (n == 1 || t <= first.t) return first.v;
            if (t >= last.t) return last.v;
            for (int i = 0; i + 1 < n; i++) {
                Key a = keys.get(i), b = keys.get(i + 1);
                if (t >= a.t && t <= b.t) {
                    double span = b.t - a.t;
                    double u = span <= 1e-9 ? 1 : (t - a.t) / span;
                    return a.v + (b.v - a.v) * Easing.apply(ease, u);
                }
            }
            return last.v;
        }

        public Track copy() {
            Track c = new Track();
            c.ch = ch;
            c.ease = ease;
            for (Key k : keys) c.keys.add(new Key(k.t, k.v));
            return c;
        }
    }

    /** Одна анимация: когда запускается, как долго идёт и что двигает. */
    public static final class Anim {
        public String id = "";
        public String name = "Новая анимация";
        public boolean on = true;
        /** Событие-запуск: один из AnimEvents или имя своего события. */
        public String trigger = "swing";
        /** Условие по подробностям события: через запятую, «!» — исключить. Пусто — всегда. */
        public String filter = "";
        public int duration = 300;      // мс
        public int delay = 0;           // мс до начала
        public int cooldown = 0;        // мс между запусками
        public int power = 100;         // % силы
        public int loops = 1;           // 0 — пока не остановят
        public boolean ping = false;    // каждый второй повтор идёт назад
        public String repeat = "restart"; // restart | ignore | stack
        public int color = 0xFFFFFF;    // цвет вспышки (RGB)
        public List<Track> tracks = new ArrayList<>();

        public Track track(String ch) {
            for (Track t : tracks) if (t.ch.equals(ch)) return t;
            return null;
        }

        public Anim copy() {
            Anim a = new Anim();
            a.id = id; a.name = name; a.on = on; a.trigger = trigger; a.filter = filter;
            a.duration = duration; a.delay = delay; a.cooldown = cooldown; a.power = power; a.loops = loops;
            a.ping = ping; a.repeat = repeat; a.color = color;
            for (Track t : tracks) a.tracks.add(t.copy());
            return a;
        }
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
            for (Anim a : anims) {
                if (a.id == null || a.id.isEmpty()) a.id = "a" + (nextId++);
                if (a.name == null) a.name = "Анимация";
                if (a.trigger == null) a.trigger = "swing";
                if (a.filter == null) a.filter = "";
                if (a.repeat == null) a.repeat = "restart";
                if (a.tracks == null) a.tracks = new ArrayList<>();
                a.duration = Math.max(20, Math.min(20000, a.duration));
                a.delay = Math.max(0, Math.min(20000, a.delay));
                a.loops = Math.max(0, Math.min(100, a.loops));
                a.power = Math.max(0, Math.min(500, a.power));
                for (Track t : a.tracks) {
                    if (t.keys == null) t.keys = new ArrayList<>();
                    if (!Easing.known(t.ease)) t.ease = "smooth";
                    t.sort();
                }
            }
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
