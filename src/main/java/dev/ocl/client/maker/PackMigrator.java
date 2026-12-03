package dev.ocl.client.maker;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Перенос ресурспака под другую версию Minecraft: меняет pack.mcmeta, переименовывает текстуры и модели,
 * которые Mojang переименовала/переместила, и правит ссылки на них в json-моделях.
 * Не зависит от классов игры — можно гонять и тестировать отдельно.
 */
public final class PackMigrator {
    private PackMigrator() {}

    // ------------------------------------------------------------------ версии

    public record Target(String label, int format) {
        /** Часть имени файла: «1.21.9-1.21.10». */
        public String tag() { return label.replace('–', '-'); }
    }

    /** Группы версий с общим форматом пака (по возрастанию). */
    public static final List<Target> TARGETS = List.of(
            new Target("1.13–1.14.4", 4),
            new Target("1.15–1.16.1", 5),
            new Target("1.16.2–1.16.5", 6),
            new Target("1.17–1.17.1", 7),
            new Target("1.18–1.18.2", 8),
            new Target("1.19–1.19.2", 9),
            new Target("1.19.3", 12),
            new Target("1.19.4", 13),
            new Target("1.20–1.20.1", 15),
            new Target("1.20.2", 18),
            new Target("1.20.3–1.20.4", 22),
            new Target("1.20.5–1.20.6", 32),
            new Target("1.21–1.21.1", 34),
            new Target("1.21.2–1.21.3", 42),
            new Target("1.21.4", 46),
            new Target("1.21.5", 55),
            new Target("1.21.6", 63),
            new Target("1.21.7–1.21.8", 64),
            new Target("1.21.9–1.21.10", 69),
            new Target("1.21.11", 75),
            new Target("26.1", 84),
            new Target("26.2", 88),
            new Target("26.3", 97)
    );

    /** Название версии по формату (для показа найденного формата). */
    public static String labelOf(int format) {
        String best = null;
        for (Target t : TARGETS) {
            if (t.format() == format) return t.label();
            if (t.format() < format) best = t.label();
        }
        return best == null ? "формат " + format : "формат " + format + " (≈ " + best + ")";
    }

    public interface Progress { void update(float fraction, String text); }

    public record Result(Path file, String fileName, int sourceFormat, int targetFormat,
                         int renamedFiles, int fixedRefs, List<String> warnings) {}

    // ------------------------------------------------------------------ правила переименования

    /** from/to — пути относительно assets/minecraft/. */
    private record Rule(int since, String from, String to, boolean keepOld) {}

    private static final List<Rule> RULES = buildRules();

    private static void tex(List<Rule> r, int since, String from, String to) {
        r.add(new Rule(since, "textures/" + from, "textures/" + to, false));
        r.add(new Rule(since, "textures/" + from + ".mcmeta", "textures/" + to + ".mcmeta", false));
    }

    private static void texCopy(List<Rule> r, int since, String from, String to) {
        r.add(new Rule(since, "textures/" + from, "textures/" + to, true));
        r.add(new Rule(since, "textures/" + from + ".mcmeta", "textures/" + to + ".mcmeta", true));
    }

    private static void file(List<Rule> r, int since, String from, String to) {
        r.add(new Rule(since, from, to, false));
    }

    private static List<Rule> buildRules() {
        List<Rule> r = new ArrayList<>();

        // 1.17 (7): тропинка стала dirt_path
        tex(r, 7, "block/grass_path_side.png", "block/dirt_path_side.png");
        tex(r, 7, "block/grass_path_top.png", "block/dirt_path_top.png");

        // 1.21.2 (42): броня и прочая экипировка стала «equipment layers»
        for (String m : new String[]{"chainmail", "iron", "gold", "diamond", "netherite"}) {
            tex(r, 42, "models/armor/" + m + "_layer_1.png", "entity/equipment/humanoid/" + m + ".png");
            tex(r, 42, "models/armor/" + m + "_layer_2.png", "entity/equipment/humanoid_leggings/" + m + ".png");
        }
        tex(r, 42, "models/armor/leather_layer_1.png", "entity/equipment/humanoid/leather.png");
        tex(r, 42, "models/armor/leather_layer_1_overlay.png", "entity/equipment/humanoid/leather_overlay.png");
        tex(r, 42, "models/armor/leather_layer_2.png", "entity/equipment/humanoid_leggings/leather.png");
        tex(r, 42, "models/armor/leather_layer_2_overlay.png", "entity/equipment/humanoid_leggings/leather_overlay.png");
        tex(r, 42, "models/armor/turtle_layer_1.png", "entity/equipment/humanoid/turtle_scute.png");
        tex(r, 42, "entity/elytra.png", "entity/equipment/wings/elytra.png");
        for (String m : new String[]{"iron", "gold", "diamond", "leather"}) {
            tex(r, 42, "entity/horse/armor/horse_armor_" + m + ".png", "entity/equipment/horse_body/" + m + ".png");
        }

        // 1.21.5 (55)
        tex(r, 55, "misc/enchanted_glint_entity.png", "misc/enchanted_glint_armor.png");
        tex(r, 55, "block/creaking_heart_active.png", "block/creaking_heart_awake.png");
        tex(r, 55, "block/creaking_heart_top_active.png", "block/creaking_heart_top_awake.png");
        tex(r, 55, "entity/chicken.png", "entity/chicken/temperate_chicken.png");
        tex(r, 55, "entity/pig/pig.png", "entity/pig/temperate_pig.png");
        tex(r, 55, "entity/cow/cow.png", "entity/cow/temperate_cow.png");
        tex(r, 55, "entity/sheep/sheep_fur.png", "entity/sheep/sheep_wool.png");

        // 1.21.9 (69): chain → iron_chain
        tex(r, 69, "block/chain.png", "block/iron_chain.png");
        tex(r, 69, "item/chain.png", "item/iron_chain.png");
        file(r, 69, "models/block/chain.json", "models/block/iron_chain.json");
        file(r, 69, "models/item/chain.json", "models/item/iron_chain.json");
        file(r, 69, "blockstates/chain.json", "blockstates/iron_chain.json");
        file(r, 69, "items/chain.json", "items/iron_chain.json");

        // 1.21.11 (75): небесные тела (лунный лист режется отдельно)
        tex(r, 75, "environment/sun.png", "environment/celestial/sun.png");
        tex(r, 75, "environment/end_flash.png", "environment/celestial/end_flash.png");

        // 26.1 (84): текстуры мобов разложили по папкам и переименовали
        String[][] moved = {
                {"armadillo", "armadillo/armadillo"}, {"banner_base", "banner/banner_base"},
                {"bat", "bat/bat"}, {"beacon_beam", "beacon/beacon_beam"}, {"blaze", "blaze/blaze"},
                {"dolphin", "dolphin/dolphin"}, {"enchanting_table_book", "enchantment/enchanting_table_book"},
                {"endermite", "endermite/endermite"}, {"experience_orb", "experience/experience_orb"},
                {"fishing_hook", "fishing/fishing_hook"}, {"guardian", "guardian/guardian"},
                {"guardian_beam", "guardian/guardian_beam"}, {"guardian_elder", "guardian/guardian_elder"},
                {"lead_knot", "lead_knot/lead_knot"}, {"minecart", "minecart/minecart"},
                {"phantom", "phantom/phantom"}, {"phantom_eyes", "phantom/phantom_eyes"},
                {"shield_base", "shield/shield_base"}, {"shield_base_nopattern", "shield/shield_base_nopattern"},
                {"silverfish", "silverfish/silverfish"}, {"snow_golem", "snow_golem/snow_golem"},
                {"spider_eyes", "spider/spider_eyes"}
        };
        for (String[] m : moved) tex(r, 84, "entity/" + m[0] + ".png", "entity/" + m[1] + ".png");
        tex(r, 84, "entity/armorstand/wood.png", "entity/armorstand/armorstand.png");
        tex(r, 84, "entity/turtle/big_sea_turtle.png", "entity/turtle/turtle.png");
        tex(r, 84, "entity/projectiles/tipped_arrow.png", "entity/projectiles/arrow_tipped.png");
        tex(r, 84, "entity/projectiles/spectral_arrow.png", "entity/projectiles/arrow_spectral.png");
        for (String c : new String[]{"all_black", "black", "british_shorthair", "calico", "jellie", "persian",
                "ragdoll", "red", "siamese", "tabby", "white"}) {
            tex(r, 84, "entity/cat/" + c + ".png", "entity/cat/cat_" + c + ".png");
        }
        for (String c : new String[]{"exposed", "weathered", "oxidized"}) {
            tex(r, 84, "entity/copper_golem/" + c + "_copper_golem.png", "entity/copper_golem/copper_golem_" + c + ".png");
        }
        for (String mob : new String[]{"cow", "chicken", "pig", "frog"}) {
            for (String c : new String[]{"cold", "temperate", "warm"}) {
                tex(r, 84, "entity/" + mob + "/" + c + "_" + mob + ".png", "entity/" + mob + "/" + mob + "_" + c + ".png");
            }
        }
        tex(r, 84, "entity/chicken/temperate_chicken.png", "entity/chicken/chicken_temperate.png");
        tex(r, 84, "entity/cow/red_mooshroom.png", "entity/cow/mooshroom_red.png");
        tex(r, 84, "entity/cow/brown_mooshroom.png", "entity/cow/mooshroom_brown.png");

        // 26.2 (88): у столбов появился суффикс _side (старый файл оставляем — на него могут ссылаться свои модели)
        texCopy(r, 88, "block/quartz_pillar.png", "block/quartz_pillar_side.png");
        texCopy(r, 88, "block/purpur_pillar.png", "block/purpur_pillar_side.png");

        return List.copyOf(r);
    }

    private static final String[] MOON = {
            "full_moon", "waning_gibbous", "third_quarter", "waning_crescent",
            "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous"
    };
    private static final String MOON_SHEET = "assets/minecraft/textures/environment/moon_phases.png";
    private static final String NS = "assets/minecraft/";

    // ------------------------------------------------------------------ источник (zip или папка)

    private interface Source extends AutoCloseable {
        List<String> names();
        InputStream open(String name) throws IOException;
        @Override void close() throws IOException;
    }

    private static boolean junk(String n) {
        return n.startsWith("__MACOSX/") || n.endsWith(".DS_Store") || n.endsWith("Thumbs.db") || n.endsWith("/");
    }

    private static boolean unsafe(String n) {
        return n.isEmpty() || n.startsWith("/") || n.contains("..") || n.contains(":");
    }

    private static final class ZipSrc implements Source {
        private final ZipFile zf;
        private final String prefix;
        private final List<String> names = new ArrayList<>();

        ZipSrc(Path p) throws IOException {
            zf = new ZipFile(p.toFile(), StandardCharsets.UTF_8);
            String pre = "";
            if (zf.getEntry("pack.mcmeta") == null) {
                // пак мог быть заархивирован вместе с папкой: Папка/pack.mcmeta
                var en = zf.entries();
                while (en.hasMoreElements()) {
                    String n = en.nextElement().getName().replace('\\', '/');
                    int i = n.indexOf('/');
                    if (i > 0 && n.equals(n.substring(0, i + 1) + "pack.mcmeta")) { pre = n.substring(0, i + 1); break; }
                }
            }
            prefix = pre;
            var en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                String n = e.getName().replace('\\', '/');
                if (!n.startsWith(prefix)) continue;
                n = n.substring(prefix.length());
                if (junk(n) || unsafe(n)) continue;
                names.add(n);
            }
        }

        @Override public List<String> names() { return names; }

        @Override
        public InputStream open(String name) throws IOException {
            ZipEntry e = zf.getEntry(prefix + name);
            if (e == null) e = zf.getEntry((prefix + name).replace('/', '\\'));
            if (e == null) throw new IOException("нет файла в архиве: " + name);
            return zf.getInputStream(e);
        }

        @Override public void close() throws IOException { zf.close(); }
    }

    private static final class DirSrc implements Source {
        private final Path root;
        private final List<String> names = new ArrayList<>();

        DirSrc(Path root) throws IOException {
            this.root = root;
            try (Stream<Path> s = Files.walk(root)) {
                for (Path p : s.filter(Files::isRegularFile).toList()) {
                    String n = root.relativize(p).toString().replace('\\', '/');
                    if (junk(n) || unsafe(n)) continue;
                    names.add(n);
                }
            }
        }

        @Override public List<String> names() { return names; }
        @Override public InputStream open(String name) throws IOException { return Files.newInputStream(root.resolve(name)); }
        @Override public void close() {}
    }

    private static Source openSource(Path p) throws IOException {
        if (Files.isDirectory(p)) return new DirSrc(p);
        if (Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) return new ZipSrc(p);
        throw new IOException("Нужен .zip или папка ресурспака");
    }

    /** Быстрая проверка: похоже ли это на ресурспак (для списка найденных). */
    public static boolean looksLikePack(Path p) {
        try {
            if (Files.isDirectory(p)) return Files.exists(p.resolve("pack.mcmeta"));
            if (!p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) return false;
            try (ZipFile zf = new ZipFile(p.toFile(), StandardCharsets.UTF_8)) {
                var en = zf.entries();
                while (en.hasMoreElements()) {
                    String n = en.nextElement().getName().replace('\\', '/');
                    if (n.equals("pack.mcmeta") || n.matches("[^/]+/pack\\.mcmeta")) return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    /** Формат пака из его pack.mcmeta; -1, если не вышло. */
    public static int detectFormat(Path p) {
        try (Source s = openSource(p)) {
            if (!s.names().contains("pack.mcmeta")) return -1;
            return formatOf(Json.parse(readText(s.open("pack.mcmeta"))));
        } catch (Exception e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ перенос

    private static final class Out {
        final String src;
        String out;
        Out(String src, String out) { this.src = src; this.out = out; }
    }

    public static Result migrate(Path src, Target target, Path outDir, Progress pr) throws IOException {
        pr.update(0.02f, "Читаю пак…");
        String base = Files.isDirectory(src) ? src.getFileName().toString() : stripZip(src.getFileName().toString());
        try (Source s = openSource(src)) {
            List<String> names = s.names();
            if (!names.contains("pack.mcmeta")) throw new IOException("В паке нет pack.mcmeta");

            Object metaObj;
            try {
                metaObj = Json.parse(readText(s.open("pack.mcmeta")));
            } catch (Exception e) {
                throw new IOException("pack.mcmeta не читается: " + e.getMessage());
            }
            int srcFormat = formatOf(metaObj);
            if (srcFormat < 0) throw new IOException("В pack.mcmeta нет pack_format");
            if (srcFormat < 4) throw new IOException("Паки старше 1.13 не поддерживаются (формат " + srcFormat + ")");
            if (srcFormat == target.format()) {
                throw new IOException("Пак уже под эту версию (" + labelOf(srcFormat) + ")");
            }
            // можно и в обратную сторону — на более старую версию
            final boolean down = target.format() < srcFormat;

            List<String> warns = new ArrayList<>();

            // ---- план: какие файлы куда
            pr.update(0.06f, "Составляю план переименований…");
            List<Out> outs = new ArrayList<>(names.size() + 16);
            Map<String, Out> byOut = new LinkedHashMap<>();
            for (String n : names) {
                Out o = new Out(n, n);
                outs.add(o);
                byOut.put(n, o);
            }

            int renamed = 0;
            List<String[]> refs = new ArrayList<>();
            // вверх правила идут по возрастанию версии, вниз — в обратном порядке (цепочки переименований разворачиваются назад)
            List<Rule> ordered = new ArrayList<>(RULES);
            if (down) java.util.Collections.reverse(ordered);
            for (Rule r : ordered) {
                boolean applies = down ? (r.since() > target.format() && r.since() <= srcFormat)
                                       : (r.since() > srcFormat && r.since() <= target.format());
                if (!applies) continue;
                String fromP = down ? r.to() : r.from();
                String toP = down ? r.from() : r.to();
                String from = NS + fromP;
                String to = NS + toP;
                if (!r.keepOld() && !fromP.endsWith(".mcmeta")) {
                    String a = refOf(fromP), b = refOf(toP);
                    if (a != null && b != null) refs.add(new String[]{a, b});
                }
                Out o = byOut.get(from);
                if (o == null) continue;
                if (byOut.containsKey(to)) {
                    warns.add("Пропущено «" + from.substring(NS.length()) + "»: файл «" + to.substring(NS.length()) + "» в паке уже есть");
                    continue;
                }
                if (r.keepOld()) {
                    Out copy = new Out(o.src, to);
                    outs.add(copy);
                    byOut.put(to, copy);
                } else {
                    byOut.remove(from);
                    o.out = to;
                    byOut.put(to, o);
                }
                if (!from.endsWith(".mcmeta")) renamed++;
            }

            // лунный лист при понижении ниже 1.21.11: 8 файлов склеиваются обратно в moon_phases.png
            List<Out> moonParts = null;
            if (down && srcFormat >= 75 && target.format() < 75) {
                List<Out> found = new ArrayList<>();
                for (String ph : MOON) {
                    Out part = byOut.get(NS + "textures/environment/celestial/moon/" + ph + ".png");
                    if (part == null) { found = null; break; }
                    found.add(part);
                }
                if (found != null && !byOut.containsKey(MOON_SHEET)) {
                    moonParts = found;
                    for (Out part : found) { byOut.remove(part.out); outs.remove(part); }
                    for (String ph : MOON) {
                        Out mm = byOut.remove(NS + "textures/environment/celestial/moon/" + ph + ".png.mcmeta");
                        if (mm != null) outs.remove(mm);
                    }
                }
            }

            // лунный лист (1.21.11): 8 отдельных файлов
            Out moon = null;
            if (srcFormat < 75 && target.format() >= 75) {
                moon = byOut.remove(MOON_SHEET);
                if (moon != null) outs.remove(moon);
                Out moonMeta = byOut.remove(MOON_SHEET + ".mcmeta");
                if (moonMeta != null) outs.remove(moonMeta);
            }

            if (down) addDownWarnings(warns, names, srcFormat, target.format());
            else addWarnings(warns, names, byOut, srcFormat, target.format());

            // ---- запись
            Files.createDirectories(outDir);
            String outName = safeFile(base + "-" + target.tag()) + ".zip";
            Path tmp = outDir.resolve(outName + ".tmp");
            Path dst = outDir.resolve(outName);
            int fixedRefs = 0;
            int badJson = 0;
            List<String> blockItemRefs = new ArrayList<>();
            Set<String> written = new HashSet<>();

            try (ZipOutputStream zo = new ZipOutputStream(Files.newOutputStream(tmp))) {
                int total = outs.size() + (moon != null || moonParts != null ? 1 : 0), i = 0;
                for (Out o : outs) {
                    if (++i % 50 == 0) pr.update(0.1f + 0.85f * i / Math.max(1, total), "Переношу файлы… " + i + "/" + total);
                    if (!written.add(o.out)) continue;

                    if (o.out.equals("pack.mcmeta")) {
                        byte[] meta = rewriteMeta(metaObj, target, base, warns).getBytes(StandardCharsets.UTF_8);
                        put(zo, "pack.mcmeta", meta);
                        continue;
                    }
                    boolean json = o.out.startsWith("assets/") && (o.out.endsWith(".json") || o.out.endsWith(".mcmeta"));
                    if (json) {
                        String text;
                        try (InputStream in = s.open(o.src)) { text = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
                        if (target.format() >= 63 && srcFormat < 63 && !Json.valid(text)) {
                            badJson++;
                            if (badJson <= 8) warns.add("Неверный JSON (с 1.21.6 читается строго): " + o.out);
                        }
                        if (target.format() >= 75 && srcFormat < 75 && o.out.contains("/models/block/")
                                && (text.contains("\"item/") || text.contains("\"minecraft:item/"))) {
                            blockItemRefs.add(o.out);
                        }
                        String fixed = text;
                        for (String[] ab : refs) {
                            if (fixed.indexOf(ab[0]) < 0) continue;
                            fixed = fixed.replace("\"minecraft:" + ab[0] + "\"", "\"minecraft:" + ab[1] + "\"")
                                         .replace("\"" + ab[0] + "\"", "\"" + ab[1] + "\"");
                        }
                        if (!fixed.equals(text)) fixedRefs++;
                        put(zo, o.out, fixed.getBytes(StandardCharsets.UTF_8));
                    } else {
                        zo.putNextEntry(new ZipEntry(o.out));
                        try (InputStream in = s.open(o.src)) { in.transferTo(zo); }
                        zo.closeEntry();
                    }
                }
                if (badJson > 8) warns.add("…и ещё неверных JSON: " + (badJson - 8));
                if (!blockItemRefs.isEmpty()) {
                    warns.add("С 1.21.11 блочная модель не может брать текстуры из item/ — скопируй их в block/ (" + blockItemRefs.size()
                            + " шт., например " + blockItemRefs.get(0).substring(NS.length()) + ")");
                }

                if (moon != null) {
                    pr.update(0.96f, "Режу лунный лист на 8 файлов…");
                    byte[] png;
                    try (InputStream in = s.open(moon.src)) { png = in.readAllBytes(); }
                    if (!splitMoon(zo, written, png)) {
                        warns.add("moon_phases.png не удалось разрезать (нужна сетка 4×2) — отредактируй вручную: environment/celestial/moon/");
                        if (written.add(NS + "textures/environment/moon_phases.png")) put(zo, NS + "textures/environment/moon_phases.png", png);
                    } else {
                        renamed++;
                    }
                }
                if (moonParts != null) {
                    pr.update(0.96f, "Склеиваю лунный лист…");
                    if (mergeMoon(zo, written, s, moonParts)) renamed++;
                    else warns.add("Фазы луны не удалось склеить в moon_phases.png (разный размер или не png) — собери лист 4×2 вручную");
                }
            } catch (IOException | RuntimeException e) {
                try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
                throw e;
            }
            Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
            pr.update(1f, "Готово");
            return new Result(dst, outName, srcFormat, target.format(), renamed, fixedRefs, warns);
        }
    }

    // ------------------------------------------------------------------ детали

    private static String refOf(String path) {
        if (path.startsWith("textures/") && path.endsWith(".png")) return path.substring(9, path.length() - 4);
        if (path.startsWith("models/") && path.endsWith(".json")) return path.substring(7, path.length() - 5);
        return null;
    }

    private static void addWarnings(List<String> w, List<String> names, Map<String, Out> byOut, int from, int to) {
        boolean shaders = false, signs = false, effects = false;
        for (String n : names) {
            if (n.startsWith(NS + "shaders/")) shaders = true;
            if (n.startsWith(NS + "textures/entity/bed/") || n.startsWith(NS + "textures/entity/signs/")) signs = true;
            if (n.startsWith(NS + "textures/mob_effect/")) effects = true;
        }
        if (shaders && to >= 55) {
            w.add("В паке есть шейдеры: они ломались в 1.21.5, 1.21.6, 1.21.9 и 26.2 — их надо переписывать вручную, я их не трогал");
        }
        if (to >= 18 && from < 18 && (byOut.containsKey(NS + "textures/gui/icons.png") || byOut.containsKey(NS + "textures/gui/widgets.png"))) {
            w.add("С 1.20.2 элементы интерфейса лежат в gui/sprites/ — icons.png и widgets.png автоматически не разрезаются");
        }
        if (to >= 46 && from < 46) {
            for (String n : names) {
                if (n.startsWith(NS + "models/item/") && n.endsWith(".json")) { w.add("С 1.21.4 переопределения предметов (overrides) заменены на items/*.json — проверь кастомные модели предметов"); break; }
            }
        }
        if (to >= 55 && from < 55 && (names.contains(NS + "textures/entity/cow/cow.png") || names.contains(NS + "textures/entity/pig/pig.png")
                || names.contains(NS + "textures/entity/chicken.png"))) {
            w.add("В 1.21.5 корова, свинья и курица перерисованы (другие размеры/модель) — старые текстуры переименованы, но могут выглядеть криво");
        }
        if (to >= 55 && from < 55) {
            w.add("В 1.21.5 сёдла вырезаны из текстур лошадей/ослов/мулов в отдельные слои — если ты рисовал седло на лошади, оно пропадёт");
        }
        if (effects && to >= 63 && from < 63) {
            w.add("Атлас mob_effects объединён с gui — проверь иконки эффектов");
        }
        if (to >= 69 && from < 69 && byOut.containsKey(NS + "textures/misc/white.png")) {
            w.add("misc/white.png удалён из игры в 1.21.9 — файл больше не используется");
        }
        if (to >= 84 && from < 84) {
            w.add("В 26.1 переехало ~76 текстур мобов: известные я перенёс, остальные проверь по логу игры (F3+T) — там видны missing-текстуры");
            w.add("В 26.1 у всех детёнышей мобов свои текстуры — ресурспак, рисующий только взрослых, оставит детёнышей ванильными");
            if (byOut.containsKey(NS + "textures/gui/demo_background.png")) w.add("gui/demo_background.png удалён в 26.1");
        }
        if (to >= 88 && from < 88 && signs) {
            w.add("В 26.2 кровати и таблички стали блок-моделями: entity/bed и entity/signs игнорируются. Их режет утилита Mojang Slicer — автоматически я это не делаю");
        }
        if (to >= 84 && from < 84) {
            w.add("С 26.1 тип прозрачности выбирается по текстуре: случайные полупрозрачные пиксели в «твёрдых» блоках станут просвечивать");
        }
    }

    private static void addDownWarnings(List<String> w, List<String> names, int from, int to) {
        w.add("Пак переносится на более СТАРУЮ версию: известные переименования развёрнуты назад, а то, чего в старой версии нет (новые блоки, предметы, мобы), останется в паке неиспользованным");
        boolean items = false, equipment = false, sprites = false, shaders = false;
        for (String n : names) {
            if (n.startsWith(NS + "items/") && n.endsWith(".json")) items = true;
            if (n.startsWith(NS + "equipment/")) equipment = true;
            if (n.startsWith(NS + "textures/gui/sprites/")) sprites = true;
            if (n.startsWith(NS + "shaders/")) shaders = true;
        }
        if (from >= 46 && to < 46 && items) {
            w.add("Файлы items/*.json (с 1.21.4) старые версии не читают — кастомные модели предметов нужно вернуть в models/item через overrides вручную");
        }
        if (from >= 42 && to < 42 && equipment) {
            w.add("Описания брони equipment/*.json (с 1.21.2) старые версии не читают — ванильные текстуры брони я вернул в models/armor, свои комплекты настрой вручную");
        }
        if (from >= 18 && to < 18 && sprites) {
            w.add("Спрайты интерфейса gui/sprites появились в 1.20.2 — в более старых версиях интерфейс берётся из gui/icons.png и gui/widgets.png, автоматически я их не собираю");
        }
        if (from >= 55 && to < 55) {
            w.add("В 1.21.5 корова, свинья и курица перерисованы — в старой версии их текстуры могут выглядеть иначе");
        }
        if (shaders) {
            w.add("В паке есть шейдеры: между версиями они менялись — проверь их вручную, я их не трогал");
        }
    }

    private static boolean mergeMoon(ZipOutputStream zo, Set<String> written, Source s, List<Out> parts) {
        try {
            BufferedImage[] im = new BufferedImage[8];
            int tw = 0, th = 0;
            for (int i = 0; i < 8; i++) {
                try (InputStream in = s.open(parts.get(i).src)) { im[i] = ImageIO.read(in); }
                if (im[i] == null) return false;
                if (i == 0) { tw = im[0].getWidth(); th = im[0].getHeight(); }
                else if (im[i].getWidth() != tw || im[i].getHeight() != th) return false;
            }
            BufferedImage sheet = new BufferedImage(tw * 4, th * 2, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < 8; i++) sheet.getGraphics().drawImage(im[i], (i % 4) * tw, (i / 4) * th, null);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            ImageIO.write(sheet, "png", bo);
            if (written.add(MOON_SHEET)) put(zo, MOON_SHEET, bo.toByteArray());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean splitMoon(ZipOutputStream zo, Set<String> written, byte[] png) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            if (img == null) return false;
            int w = img.getWidth(), h = img.getHeight();
            if (w % 4 != 0 || h % 2 != 0 || w / 4 != h / 2) return false;
            int tw = w / 4, th = h / 2;
            for (int i = 0; i < 8; i++) {
                BufferedImage sub = img.getSubimage((i % 4) * tw, (i / 4) * th, tw, th);
                BufferedImage copy = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
                copy.getGraphics().drawImage(sub, 0, 0, null);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                ImageIO.write(copy, "png", bo);
                String name = NS + "textures/environment/celestial/moon/" + MOON[i] + ".png";
                if (written.add(name)) put(zo, name, bo.toByteArray());
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void put(ZipOutputStream zo, String name, byte[] data) throws IOException {
        zo.putNextEntry(new ZipEntry(name));
        zo.write(data);
        zo.closeEntry();
    }

    private static String readText(InputStream in) throws IOException {
        try (in) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    }

    private static String stripZip(String n) {
        return n.toLowerCase(Locale.ROOT).endsWith(".zip") ? n.substring(0, n.length() - 4) : n;
    }

    private static String safeFile(String n) {
        String s = n.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return s.isEmpty() ? "pack" : s;
    }

    @SuppressWarnings("unchecked")
    private static int formatOf(Object meta) {
        if (!(meta instanceof Map<?, ?> m) || !(m.get("pack") instanceof Map<?, ?> p)) return -1;
        Object f = p.get("pack_format");
        if (f instanceof Number n) return n.intValue();
        f = p.get("min_format");
        if (f instanceof Number n) return n.intValue();
        if (f instanceof List<?> l && !l.isEmpty() && l.get(0) instanceof Number n) return n.intValue();
        f = p.get("supported_formats");
        if (f instanceof Number n) return n.intValue();
        if (f instanceof List<?> l && !l.isEmpty() && l.get(0) instanceof Number n) return n.intValue();
        if (f instanceof Map<?, ?> mm && mm.get("min_inclusive") instanceof Number n) return n.intValue();
        return -1;
    }

    @SuppressWarnings("unchecked")
    private static String rewriteMeta(Object metaObj, Target target, String name, List<String> warns) {
        Map<String, Object> meta = new LinkedHashMap<>((Map<String, Object>) metaObj);
        Map<String, Object> old = (Map<String, Object>) meta.get("pack");
        Map<String, Object> pack = new LinkedHashMap<>();
        if (target.format() < 65) pack.put("pack_format", (long) target.format());
        Object desc = old.get("description");
        pack.put("description", desc == null ? name : desc);
        if (target.format() >= 65) {
            // с 1.21.9 вместо pack_format/supported_formats — диапазон min_format/max_format
            pack.put("min_format", (long) target.format());
            pack.put("max_format", (long) target.format());
        }
        meta.put("pack", pack);
        if (meta.containsKey("overlays")) {
            warns.add("В pack.mcmeta есть overlays — я их не менял; проверь, что они подходят новой версии");
        }
        return Json.write(meta);
    }

    // ------------------------------------------------------------------ маленький строгий JSON

    /** Строгий разбор: без комментариев, без запятых в конце — как с 1.21.6 читает игра. */
    static final class Json {
        private final String s;
        private int i;

        private Json(String s) { this.s = s; }

        static Object parse(String text) {
            if (text.startsWith("\uFEFF")) text = text.substring(1);
            Json j = new Json(text);
            j.ws();
            Object v = j.value();
            j.ws();
            if (j.i != j.s.length()) throw j.err("лишний текст после JSON");
            return v;
        }

        static boolean valid(String text) {
            try { parse(text); return true; } catch (RuntimeException e) { return false; }
        }

        private RuntimeException err(String m) { return new IllegalArgumentException(m + " (позиция " + i + ")"); }

        private void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++; else break;
            }
        }

        private Object value() {
            if (i >= s.length()) throw err("неожиданный конец");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            return number();
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (true) {
                ws();
                if (i >= s.length() || s.charAt(i) != '"') throw err("ожидалась строка-ключ");
                String k = string();
                ws();
                if (i >= s.length() || s.charAt(i) != ':') throw err("ожидалось ':'");
                i++;
                ws();
                m.put(k, value());
                ws();
                if (i >= s.length()) throw err("неожиданный конец");
                char c = s.charAt(i++);
                if (c == '}') return m;
                if (c != ',') throw err("ожидалась ',' или '}'");
            }
        }

        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (true) {
                ws();
                l.add(value());
                ws();
                if (i >= s.length()) throw err("неожиданный конец");
                char c = s.charAt(i++);
                if (c == ']') return l;
                if (c != ',') throw err("ожидалась ',' или ']'");
            }
        }

        private String string() {
            StringBuilder sb = new StringBuilder();
            i++;
            while (true) {
                if (i >= s.length()) throw err("строка не закрыта");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw err("управляющий символ в строке");
                if (c != '\\') { sb.append(c); continue; }
                if (i >= s.length()) throw err("неожиданный конец");
                char e = s.charAt(i++);
                switch (e) {
                    case '"', '\\', '/' -> sb.append(e);
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 > s.length()) throw err("плохой \\u");
                        try { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                        catch (NumberFormatException ex) { throw err("плохой \\u"); }
                        i += 4;
                    }
                    default -> throw err("неизвестный escape");
                }
            }
        }

        private Object number() {
            int st = i;
            if (i < s.length() && s.charAt(i) == '-') i++;
            boolean digits = false, frac = false;
            while (i < s.length() && Character.isDigit(s.charAt(i))) { i++; digits = true; }
            if (i < s.length() && s.charAt(i) == '.') {
                frac = true;
                i++;
                boolean fd = false;
                while (i < s.length() && Character.isDigit(s.charAt(i))) { i++; fd = true; }
                if (!fd) throw err("плохое число");
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                frac = true;
                i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                boolean ed = false;
                while (i < s.length() && Character.isDigit(s.charAt(i))) { i++; ed = true; }
                if (!ed) throw err("плохое число");
            }
            if (!digits) throw err("неожиданный символ");
            String t = s.substring(st, i);
            try {
                return frac ? (Object) Double.valueOf(t) : (Object) Long.valueOf(t);
            } catch (NumberFormatException e) {
                throw err("плохое число");
            }
        }

        // ---- запись

        static String write(Object o) {
            StringBuilder sb = new StringBuilder();
            write(sb, o, 0);
            return sb.append('\n').toString();
        }

        private static void indent(StringBuilder sb, int n) { sb.append("  ".repeat(n)); }

        private static void write(StringBuilder sb, Object o, int lvl) {
            if (o == null) { sb.append("null"); return; }
            if (o instanceof String str) { quote(sb, str); return; }
            if (o instanceof Boolean || o instanceof Long || o instanceof Integer) { sb.append(o); return; }
            if (o instanceof Double d) {
                if (d == Math.rint(d) && Math.abs(d) < 1e15) sb.append(d.longValue()); else sb.append(d);
                return;
            }
            if (o instanceof Map<?, ?> m) {
                if (m.isEmpty()) { sb.append("{}"); return; }
                sb.append("{\n");
                int n = 0;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    indent(sb, lvl + 1);
                    quote(sb, String.valueOf(e.getKey()));
                    sb.append(": ");
                    write(sb, e.getValue(), lvl + 1);
                    sb.append(++n < m.size() ? ",\n" : "\n");
                }
                indent(sb, lvl);
                sb.append('}');
                return;
            }
            if (o instanceof List<?> l) {
                if (l.isEmpty()) { sb.append("[]"); return; }
                sb.append("[\n");
                for (int k = 0; k < l.size(); k++) {
                    indent(sb, lvl + 1);
                    write(sb, l.get(k), lvl + 1);
                    sb.append(k + 1 < l.size() ? ",\n" : "\n");
                }
                indent(sb, lvl);
                sb.append(']');
                return;
            }
            quote(sb, String.valueOf(o));
        }

        private static void quote(StringBuilder sb, String s) {
            sb.append('"');
            for (int k = 0; k < s.length(); k++) {
                char c = s.charAt(k);
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
                    }
                }
            }
            sb.append('"');
        }
    }
}
