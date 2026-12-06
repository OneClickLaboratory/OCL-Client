package dev.ocl.client.util;

import dev.ocl.client.gui.menu.MenuSounds;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * Студия звуков: правила для любого звука игры. Правило привязано к группе («entity.cow» — все звуки коровы) или к конкретному
 * звуку («entity.cow.hurt»); конкретное сильнее группы. В правиле: выключить, громкость (%), высота тона (%) и замена на другой звук
 * (звук игры, встроенный клик или свой .wav). Громкость и тон применяются в SoundVolumeMixin, замена — в SoundManagerPlayMixin.
 */
public final class SoundStudio {
    public static final class Rule {
        public boolean mute;
        public int vol = 100;
        public int pitch = 100;
        /** "" — нет, "mc:id", "res:имя", "file:имя.wav". */
        public String repl = "";

        public boolean active() { return mute || vol != 100 || pitch != 100 || !repl.isEmpty(); }
    }

    private static final class State {
        boolean enabled = true;
        Map<String, Rule> rules = new LinkedHashMap<>();
    }

    /** Группа звуков для списка. */
    public record Group(String key, String title, int cat, List<String> ids) {}

    public static final String[] CATS = {"Все", "Существа", "Блоки", "Предметы", "Музыка", "Интерфейс", "Прочее"};

    private static State st;
    private static int version;
    private static final Map<Identifier, Rule> CACHE = new ConcurrentHashMap<>();
    private static final Rule NONE = new Rule();
    private static final Map<String, Long> RECENT = new ConcurrentHashMap<>();
    private static long pageSeen;
    private static boolean replacing;
    private static List<Group> groups;

    private SoundStudio() {}

    private static State st() {
        if (st == null) {
            st = DataStore.load("sound_studio.json", State.class, new State());
            if (st.rules == null) st.rules = new LinkedHashMap<>();
            for (Rule r : st.rules.values()) if (r.repl == null) r.repl = "";
        }
        return st;
    }

    private static void save() {
        version++;
        CACHE.clear();
        DataStore.save("sound_studio.json", st());
    }

    // ------------------------------------------------------------ правила

    public static boolean enabled() { return st().enabled; }
    public static void setEnabled(boolean v) { st().enabled = v; save(); }

    public static Rule rule(String key) { return st().rules.get(key); }

    public static Rule edit(String key) { return st().rules.computeIfAbsent(key, k -> new Rule()); }

    /** Вызывать после изменения правила из окна. */
    public static void changed(String key) {
        Rule r = st().rules.get(key);
        if (r != null && !r.active()) st().rules.remove(key);
        save();
    }

    public static void reset(String key) { st().rules.remove(key); save(); }

    public static int activeCount() {
        int n = 0;
        for (Rule r : st().rules.values()) if (r.active()) n++;
        return n;
    }

    public static String groupKey(String path) {
        String[] s = path.split("\\.");
        return s.length >= 3 ? s[0] + "." + s[1] : path;
    }

    private static Rule resolve(Identifier id) {
        Rule c = CACHE.get(id);
        if (c != null) return c == NONE ? null : c;
        String p = id.getPath();
        Rule r = st().rules.get(p);
        if (r == null || !r.active()) {
            Rule g = st().rules.get(groupKey(p));
            r = g != null && g.active() ? g : null;
        }
        CACHE.put(id, r == null ? NONE : r);
        return r;
    }

    private static void record(Identifier id) {
        long now = System.currentTimeMillis();
        if (now - pageSeen > 1200) return;
        RECENT.put(id.getPath(), now);
        if (RECENT.size() > 160) RECENT.values().removeIf(t -> now - t > 20000);
    }

    /** Множитель громкости звука (SoundVolumeMixin). */
    public static float volume(Identifier id) {
        if (id == null) return 1f;
        record(id);
        if (!enabled()) return 1f;
        Rule r = resolve(id);
        if (r == null) return 1f;
        return r.mute ? 0f : r.vol / 100f;
    }

    /** Множитель высоты тона звука (SoundVolumeMixin). */
    public static float pitch(Identifier id) {
        if (id == null || !enabled()) return 1f;
        Rule r = resolve(id);
        return r == null ? 1f : r.pitch / 100f;
    }

    /** Страница открыта: с этого момента ведём журнал недавних звуков. */
    public static void pageOpen() { pageSeen = System.currentTimeMillis(); }

    /** Недавно сыгравшие звуки (новые первыми). */
    public static List<String> recent() {
        long now = System.currentTimeMillis();
        List<Map.Entry<String, Long>> l = new ArrayList<>(RECENT.entrySet());
        l.removeIf(e -> now - e.getValue() > 20000);
        l.sort(Comparator.comparingLong((Map.Entry<String, Long> e) -> e.getValue()).reversed());
        List<String> r = new ArrayList<>();
        for (Map.Entry<String, Long> e : l) r.add(e.getKey());
        return r;
    }

    // ------------------------------------------------------------ замена звука

    /** Из SoundManagerPlayMixin: true — звук заменён и оригинал отменяется. */
    public static boolean onPlay(SoundInstance si) {
        if (replacing || si == null || !enabled()) return false;
        try {
            if (si instanceof TickableSoundInstance || si.isLooping()) return false;
            Rule r = resolve(si.getIdentifier());
            if (r == null || r.repl.isEmpty() || r.mute) return false;
            String ref = r.repl;
            Minecraft mc = Minecraft.getInstance();
            if (ref.startsWith("mc:")) {
                Identifier nid = Identifier.tryParse(ref.substring(3));
                if (nid == null || nid.equals(si.getIdentifier())) return false;
                replacing = true;
                try {
                    mc.getSoundManager().play(new SimpleSoundInstance(SoundEvent.createVariableRangeEvent(nid), si.getSource(),
                            si.getVolume(), si.getPitch(), RandomSource.create(), si.getX(), si.getY(), si.getZ()));
                } finally {
                    replacing = false;
                }
                return true;
            }
            float v = si.getVolume();
            if (!si.isRelative() && mc.player != null) {
                double d = Math.sqrt(mc.player.distanceToSqr(si.getX(), si.getY(), si.getZ()));
                v *= (float) Math.max(0.0, 1.0 - d / (16.0 * Math.max(1f, si.getVolume())));
            }
            v *= mc.options.getFinalSoundSourceVolume(SoundSource.MASTER) * mc.options.getFinalSoundSourceVolume(si.getSource());
            if (v <= 0.001f) return true;
            playRef(ref, Math.min(1f, v), si.getPitch());
            return true;
        } catch (Throwable t) {
            replacing = false;
            return false;
        }
    }

    /** Проигрывает ссылку библиотеки: «mc:id», «res:имя», «file:имя.wav». */
    public static void playRef(String ref, float volume, float pitch) {
        if (ref == null || ref.isEmpty()) return;
        try {
            if (ref.startsWith("res:")) MenuSounds.playResource(ref.substring(4), volume, pitch);
            else if (ref.startsWith("file:")) MenuSounds.playFile(new File(MenuSounds.dir(), ref.substring(5)), volume, pitch);
            else if (ref.startsWith("mc:")) {
                Identifier id = Identifier.tryParse(ref.substring(3));
                if (id != null) {
                    boolean was = replacing;
                    replacing = true; // проба не должна подменяться правилами
                    try {
                        Minecraft.getInstance().getSoundManager().play(Compat.uiSound(SoundEvent.createVariableRangeEvent(id), pitch, volume));
                    } finally {
                        replacing = was;
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Подпись ссылки для интерфейса. */
    public static String refLabel(String ref) {
        if (ref == null || ref.isEmpty()) return "";
        if (ref.startsWith("file:")) return ref.substring(5);
        if (ref.startsWith("res:")) {
            for (Map.Entry<String, String> e : MenuSounds.builtin().entrySet()) if (("res:" + e.getValue()).equals(ref)) return e.getKey();
        }
        if (ref.startsWith("mc:")) {
            String id = ref.substring(3);
            for (Map.Entry<String, String> e : MenuSounds.presets().entrySet()) if (e.getValue().equals(id)) return e.getKey();
            return id;
        }
        return ref;
    }

    // ------------------------------------------------------------ каталог звуков

    public static int catOf(String key) {
        String h = key.split("\\.")[0];
        return switch (h) {
            case "entity" -> 1;
            case "block" -> 2;
            case "item" -> 3;
            case "music" -> 4;
            case "ui" -> 5;
            default -> 6;
        };
    }

    public static String title(String key) {
        try {
            String[] s = key.split("\\.");
            String name = s.length > 1 ? s[1] : s[0];
            String head = s[0];
            if (s.length >= 3 && (head.equals("entity") || head.equals("block") || head.equals("item"))) {
                String k = head + ".minecraft." + name;
                if (Mc26.i18nExists(k)) return I18n.get(k);
                if (head.equals("item") && Mc26.i18nExists("block.minecraft." + name)) return I18n.get("block.minecraft." + name);
                if (head.equals("block") && Mc26.i18nExists("item.minecraft." + name)) return I18n.get("item.minecraft." + name);
            }
        } catch (Throwable ignored) {}
        return key;
    }

    /** Все группы звуков из реестра игры (строится один раз). */
    public static List<Group> groups() {
        if (groups == null) {
            Map<String, List<String>> by = new TreeMap<>();
            for (Identifier id : BuiltInRegistries.SOUND_EVENT.keySet()) {
                String p = id.getPath();
                by.computeIfAbsent(groupKey(p), k -> new ArrayList<>()).add(p);
            }
            List<Group> l = new ArrayList<>();
            for (Map.Entry<String, List<String>> e : by.entrySet()) {
                List<String> ids = e.getValue();
                ids.sort(String::compareTo);
                l.add(new Group(e.getKey(), title(e.getKey()), catOf(e.getKey()), ids));
            }
            l.sort(Comparator.comparing((Group g) -> g.title().toLowerCase(Locale.ROOT)));
            groups = l;
        }
        return groups;
    }

    public static Group group(String key) {
        for (Group g : groups()) if (g.key().equals(key)) return g;
        return null;
    }

    // ------------------------------------------------------------ библиотека звуков

    public record Lib(String label, String ref) {}

    public static List<Lib> libOwn() {
        List<Lib> r = new ArrayList<>();
        File[] fs = MenuSounds.dir().listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs);
            for (File f : fs) if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".wav")) r.add(new Lib(f.getName(), "file:" + f.getName()));
        }
        return r;
    }

    public static List<Lib> libPresets() {
        List<Lib> r = new ArrayList<>();
        for (Map.Entry<String, String> e : MenuSounds.builtin().entrySet()) r.add(new Lib(e.getKey(), "res:" + e.getValue()));
        for (Map.Entry<String, String> e : MenuSounds.presets().entrySet()) r.add(new Lib(e.getKey(), "mc:" + e.getValue()));
        return r;
    }

    private static List<Lib> allGame;

    public static List<Lib> libGame() {
        if (allGame == null) {
            List<Lib> r = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            for (Identifier id : BuiltInRegistries.SOUND_EVENT.keySet()) ids.add(id.getPath());
            ids.sort(String::compareTo);
            for (String p : ids) r.add(new Lib(p, "mc:" + p));
            allGame = r;
        }
        return allGame;
    }
}
