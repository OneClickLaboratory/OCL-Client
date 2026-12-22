package dev.ocl.client.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.resource.InputSupplier;
import net.minecraft.resource.ResourcePack;
import net.minecraft.resource.ResourcePackProfile;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Данные для Asset Editor: коллекции текстур, стили (Default / Vanilla / ресурспаки),
 * кэш превью и сборка нового ресурспака из выбранных стилей.
 */
public final class AssetLib {
    public static final String TEX = "assets/minecraft/textures/";
    /** pack_format ресурспаков для Minecraft 1.21.4. */
    private static final int PACK_FORMAT = 46;
    /** Служебный пак, который пересобирается кнопкой «Применить». */
    public static final String LIVE_NAME = "OCL Asset Editor";

    private AssetLib() {}

    // ---------------------------------------------------------------- коллекции

    /** Коллекция = группа текстур одного типа. match получает путь относительно textures/, например item/bow.png. */
    public record Collection(String id, String title, String preview, Predicate<String> match) {}

    public static final List<Collection> COLLECTIONS = new ArrayList<>();

    private static Predicate<String> re(String regex) { return Pattern.compile(regex).asMatchPredicate(); }

    private static Predicate<String> pre(String... prefixes) {
        return s -> {
            for (String p : prefixes) if (s.startsWith(p)) return true;
            return false;
        };
    }

    private static void col(String id, String title, String preview, Predicate<String> match) {
        COLLECTIONS.add(new Collection(id, title, preview, match));
    }

    static {
        col("swords", "Мечи", "item/diamond_sword.png", re("item/([a-z]+_sword|mace|trident)\\.png"));
        col("bow", "Лук", "item/bow.png",
                pre("item/bow", "item/crossbow", "item/arrow", "item/tipped_arrow", "item/spectral_arrow", "entity/projectiles/arrow"));
        col("rod", "Удочка", "item/fishing_rod.png", pre("item/fishing_rod", "item/carrot_on_a_stick", "entity/fishing_hook"));
        col("armor", "Броня", "item/diamond_chestplate.png",
                re("item/[a-z]+_(helmet|chestplate|leggings|boots)\\.png")
                        .or(pre("entity/equipment/humanoid", "entity/equipment/wings", "models/armor/"))
                        .or(re("item/elytra\\.png")));
        col("tools", "Инструменты", "item/diamond_pickaxe.png",
                re("item/([a-z]+_(pickaxe|axe|shovel|hoe)|shears|flint_and_steel|brush)\\.png"));
        col("gaps", "Яблоки и перлы", "item/golden_apple.png",
                re("item/(golden_apple|enchanted_golden_apple|ender_pearl|ender_eye)\\.png"));
        col("potions", "Зелья", "item/potion.png",
                pre("item/potion", "item/splash_potion", "item/lingering_potion", "item/glass_bottle",
                        "item/experience_bottle", "item/dragon_breath", "mob_effect/"));
        col("food", "Еда", "item/cooked_beef.png",
                re("item/(apple|bread|baked_potato|beef|porkchop|mutton|chicken|rabbit|cod|salmon|tropical_fish|pufferfish|carrot"
                        + "|golden_carrot|potato|poisonous_potato|beetroot|melon_slice|glistering_melon_slice|cookie|pumpkin_pie|cake"
                        + "|mushroom_stew|rabbit_stew|beetroot_soup|suspicious_stew|honey_bottle|sweet_berries|glow_berries|dried_kelp"
                        + "|chorus_fruit|rotten_flesh|spider_eye|cooked_[a-z_]+)\\.png"));
        col("crosshair", "Прицел", "gui/sprites/hud/crosshair.png", pre("gui/sprites/hud/crosshair"));
        col("hud", "HUD", "gui/sprites/hud/heart/full.png", pre("gui/sprites/hud/", "gui/icons", "gui/widgets"));
        col("inventory", "Инвентарь", "gui/container/inventory.png", pre("gui/container/", "gui/sprites/container/"));
        col("font", "Шрифт", "font/ascii.png", pre("font/"));
        col("particles", "Частицы", "particle/flame.png", pre("particle/"));
        col("fire", "Огонь", "block/fire_0.png",
                re("block/(fire_[01]|soul_fire_[01]|campfire_fire|soul_campfire_fire)\\.png"));
        col("sky", "Небо", "environment/sun.png", pre("environment/"));
        col("water", "Вода и лава", "block/water_still.png",
                re("block/(water_(still|flow|overlay)|lava_(still|flow))\\.png|misc/underwater\\.png"));
        col("wool", "Шерсть", "block/white_wool.png", re("block/[a-z_]+_wool\\.png"));
        col("clay", "Глина", "block/terracotta.png", re("block/(clay|[a-z_]*terracotta[a-z_]*)\\.png"));
        col("glass", "Стекло", "block/glass.png", re("block/[a-z_]*glass[a-z_]*\\.png"));
        col("wood", "Дерево", "block/oak_planks.png",
                re("block/([a-z_]+_planks|[a-z_]+_log|[a-z_]+_log_top|stripped_[a-z_]+)\\.png"));
        col("stone", "Камень", "block/stone.png",
                re("block/(stone|cobblestone|mossy_cobblestone|andesite|diorite|granite|polished_[a-z_]+|deepslate[a-z_]*|stone_bricks"
                        + "|cracked_stone_bricks|mossy_stone_bricks|chiseled_stone_bricks|smooth_stone[a-z_]*|tuff[a-z_]*|blackstone[a-z_]*"
                        + "|bedrock|netherrack|end_stone[a-z_]*|basalt[a-z_]*|sandstone[a-z_]*)\\.png")
                        .and(s -> !s.contains("_ore")));
        col("obsidian", "Обсидиан", "block/obsidian.png", re("block/(obsidian|crying_obsidian)\\.png"));
        col("ores", "Руды", "block/diamond_ore.png", re("block/[a-z_]+_ore\\.png"));
        col("grass", "Трава и земля", "block/grass_block_side.png",
                re("block/(grass_block_[a-z_]+|dirt|coarse_dirt|podzol_[a-z]+|mycelium_[a-z]+|dirt_path_[a-z]+|rooted_dirt"
                        + "|farmland[a-z_]*|short_grass|tall_grass_[a-z]+)\\.png"));
        col("snow", "Снег и лёд", "block/snow.png",
                re("block/(snow|powder_snow|ice|packed_ice|blue_ice|frosted_ice_[0-3])\\.png"));
        col("bed", "Кровати", "entity/bed/red.png", pre("entity/bed/"));
        col("tnt", "TNT", "block/tnt_side.png", re("block/tnt_[a-z]+\\.png"));
        col("cobweb", "Паутина", "block/cobweb.png", s -> s.contains("cobweb"));
        col("shield", "Щит", "entity/shield_base_nopattern.png", pre("entity/shield"));
        col("crystal", "Кристаллы и тотемы", "item/totem_of_undying.png",
                pre("entity/end_crystal/", "item/end_crystal", "item/totem_of_undying"));
        col("skins", "Скины", "entity/player/wide/steve.png", re("entity/(player/(wide|slim)/[a-z_]+|steve|alex)\\.png"));
        // текстуры из Maker, которые не подошли ни в одну коллекцию выше (берутся из манифеста ocl_maker.json пака)
        col("maker", "Maker", "item/nether_star.png", s -> false);
    }

    public static Collection byId(String id) {
        for (Collection c : COLLECTIONS) if (c.id().equals(id)) return c;
        return null;
    }

    /** Ключ выбора для отдельного предмета: ITEM_PREFIX + путь текстуры (например item:item/diamond_sword.png). */
    public static final String ITEM_PREFIX = "item:";

    /** Id коллекции, к которой относится текстура, или null. */
    public static String collectionOf(String rel) { return classify(rel); }

    private static String classify(String rel) {
        for (Collection c : COLLECTIONS) if (c.match().test(rel)) return c.id();
        return null;
    }

    // ---------------------------------------------------------------- источники (стили)

    public enum Kind { DEFAULT, VANILLA, ZIP, DIR }

    /** Один «стиль»: что-то, откуда можно взять текстуры. После создания не меняется. */
    public static final class Source {
        public static final String KEY_DEFAULT = "default";
        public static final String KEY_VANILLA = "vanilla";

        public final String key;
        public final String name;
        public final Kind kind;
        private final Path path;
        private final ResourcePack vanilla;
        private final Map<String, List<String>> files;

        Source(String key, String name, Kind kind, Path path, ResourcePack vanilla, Map<String, List<String>> files) {
            this.key = key;
            this.name = name;
            this.kind = kind;
            this.path = path;
            this.vanilla = vanilla;
            this.files = files;
        }

        public List<String> files(String collectionId) { return files.getOrDefault(collectionId, List.of()); }

        private final Map<String, Set<String>> fileSets = new HashMap<>();

        /** Есть ли у стиля эта текстура. Default и Vanilla могут отдать любую текстуру игры. */
        public boolean hasFile(String collectionId, String rel) {
            if (kind == Kind.DEFAULT || kind == Kind.VANILLA) return true;
            Set<String> set;
            synchronized (fileSets) {
                set = fileSets.computeIfAbsent(collectionId, k -> new HashSet<>(files(k)));
            }
            return set.contains(rel);
        }
        public boolean has(String collectionId) { return !files(collectionId).isEmpty(); }

        public int collections() {
            int n = 0;
            for (List<String> l : files.values()) if (!l.isEmpty()) n++;
            return n;
        }

        /** Байты файла по пути относительно textures/ (или null, если файла нет). */
        public byte[] read(String rel) {
            try {
                switch (kind) {
                    case DEFAULT: {
                        MinecraftClient mc = MinecraftClient.getInstance();
                        var res = mc.getResourceManager().getResource(Identifier.of("minecraft", "textures/" + rel));
                        if (res.isEmpty()) return null;
                        try (InputStream in = res.get().getInputStream()) { return in.readAllBytes(); }
                    }
                    case VANILLA: {
                        if (vanilla == null) return null;
                        InputSupplier<InputStream> sup = vanilla.open(ResourceType.CLIENT_RESOURCES,
                                Identifier.of("minecraft", "textures/" + rel));
                        if (sup == null) return null;
                        try (InputStream in = sup.get()) { return in.readAllBytes(); }
                    }
                    case ZIP: {
                        try (ZipFile zf = new ZipFile(path.toFile())) {
                            ZipEntry e = zf.getEntry(TEX + rel);
                            if (e == null) return null;
                            try (InputStream in = zf.getInputStream(e)) { return in.readAllBytes(); }
                        }
                    }
                    case DIR: {
                        Path f = path.resolve(TEX + rel);
                        return Files.isRegularFile(f) ? Files.readAllBytes(f) : null;
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }
    }

    /** Результат сканирования: Default и Vanilla показываются в каждой коллекции, где есть хотя бы один пак. */
    public record Snapshot(Source dflt, Source vanilla, List<Source> packs, Map<String, List<String>> items) {
        public static final Snapshot EMPTY = new Snapshot(null, null, List.of(), Map.of());

        /** Все предметы (текстуры) коллекции: ванильные и из паков. */
        public List<String> items(String collectionId) { return items.getOrDefault(collectionId, List.of()); }

        public List<Source> styles(String collectionId) {
            List<Source> withPacks = new ArrayList<>();
            for (Source p : packs) if (p.has(collectionId)) withPacks.add(p);
            if (withPacks.isEmpty()) return List.of();
            List<Source> r = new ArrayList<>();
            if (dflt != null) r.add(dflt);
            if (vanilla != null) r.add(vanilla);
            r.addAll(withPacks);
            return r;
        }

        public Source find(String key) {
            if (dflt != null && dflt.key.equals(key)) return dflt;
            if (vanilla != null && vanilla.key.equals(key)) return vanilla;
            for (Source p : packs) if (p.key.equals(key)) return p;
            return null;
        }
    }

    private static volatile Snapshot snapshot = Snapshot.EMPTY;
    private static volatile boolean scanning;
    private static volatile boolean scannedOnce;

    public static Snapshot snapshot() { return snapshot; }
    public static boolean isScanning() { return scanning; }
    public static boolean scannedOnce() { return scannedOnce; }

    /** Запускает сканирование resourcepacks/ в фоне. Вызывать из основного потока. */
    public static void rescan() {
        if (scanning) return;
        scanning = true;
        ResourcePack vanillaPack = null;
        try {
            ResourcePackProfile prof = MinecraftClient.getInstance().getResourcePackManager().getProfile("vanilla");
            if (prof != null) vanillaPack = prof.createResourcePack();
        } catch (Throwable t) {
            t.printStackTrace();
        }
        final ResourcePack vp = vanillaPack;
        final Set<String> baseRels = new HashSet<>();
        try {
            var found = MinecraftClient.getInstance().getResourceManager().findResources("textures",
                    id -> id.getNamespace().equals("minecraft") && id.getPath().endsWith(".png"));
            for (Identifier id : found.keySet()) baseRels.add(id.getPath().substring("textures/".length()));
        } catch (Throwable t) {
            t.printStackTrace();
        }
        Thread th = new Thread(() -> {
            try {
                snapshot = doScan(vp, baseRels);
            } catch (Throwable t) {
                t.printStackTrace();
            } finally {
                scannedOnce = true;
                scanning = false;
            }
        }, "OCL-AssetScan");
        th.setDaemon(true);
        th.start();
    }

    private static Snapshot doScan(ResourcePack vanillaPack, Set<String> baseRels) throws IOException {
        Path root = PackFolders.root();
        Files.createDirectories(root);
        List<Path> found = new ArrayList<>();
        try (Stream<Path> s = Files.list(root)) {
            for (Path p : s.toList()) {
                if (isPack(p)) found.add(p);
                else if (Files.isDirectory(p)) found.addAll(PackFolders.packsIn(p));
            }
        }
        found.removeIf(p -> p.getFileName().toString().equals(LIVE_NAME));
        found.sort((a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString()));

        Map<String, TreeSet<String>> union = new HashMap<>();
        List<Source> packs = new ArrayList<>();
        for (Path p : found) {
            Map<String, List<String>> m = scanPack(p);
            if (m.isEmpty()) continue;
            boolean zip = !Files.isDirectory(p);
            String fn = p.getFileName().toString();
            String shown = zip && fn.toLowerCase(Locale.ROOT).endsWith(".zip") ? fn.substring(0, fn.length() - 4) : fn;
            String key = "pack:" + root.relativize(p).toString().replace('\\', '/');
            packs.add(new Source(key, cleanName(shown), zip ? Kind.ZIP : Kind.DIR, p, null, m));
            m.forEach((cid, list) -> union.computeIfAbsent(cid, k -> new TreeSet<>()).addAll(list));
        }

        Map<String, List<String>> all = new LinkedHashMap<>();
        for (Collection c : COLLECTIONS) {
            TreeSet<String> t = union.get(c.id());
            if (t != null) all.put(c.id(), new ArrayList<>(t));
        }
        Source dflt = new Source(Source.KEY_DEFAULT, "Default", Kind.DEFAULT, null, null, all);
        Source van = vanillaPack == null ? null : new Source(Source.KEY_VANILLA, "Vanilla", Kind.VANILLA, null, vanillaPack, all);
        Map<String, TreeSet<String>> itemSets = new HashMap<>();
        for (String rel : baseRels) {
            String cid = classify(rel);
            if (cid != null) itemSets.computeIfAbsent(cid, k -> new TreeSet<>()).add(rel);
        }
        union.forEach((cid, set) -> itemSets.computeIfAbsent(cid, k -> new TreeSet<>()).addAll(set));
        Map<String, List<String>> items = new LinkedHashMap<>();
        for (Collection c : COLLECTIONS) {
            TreeSet<String> t = itemSets.get(c.id());
            if (t != null) items.put(c.id(), new ArrayList<>(t));
        }
        return new Snapshot(dflt, van, List.copyOf(packs), items);
    }

    private static boolean isPack(Path p) {
        if (Files.isDirectory(p)) return Files.exists(p.resolve("pack.mcmeta"));
        return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    /** Убирает цветовые коды §x из имени. */
    private static String cleanName(String s) {
        return s.replaceAll("§.", "").trim();
    }

    private static Map<String, List<String>> scanPack(Path p) {
        Map<String, List<String>> m = new LinkedHashMap<>();
        Set<String> extra = new HashSet<>();
        if (Files.isDirectory(p)) extra.addAll(dev.ocl.client.maker.MakerPack.manifest(p));
        try {
            if (Files.isDirectory(p)) {
                Path tex = p.resolve("assets/minecraft/textures");
                if (Files.isDirectory(tex)) {
                    try (Stream<Path> s = Files.walk(tex)) {
                        for (Path f : s.filter(Files::isRegularFile).toList()) {
                            addFile(m, tex.relativize(f).toString().replace('\\', '/'), extra);
                        }
                    }
                }
            } else {
                try (ZipFile zf = new ZipFile(p.toFile())) {
                    for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                        ZipEntry e = en.nextElement();
                        if (e.isDirectory()) continue;
                        String n = e.getName();
                        if (n.startsWith(TEX)) addFile(m, n.substring(TEX.length()), extra);
                    }
                }
            }
        } catch (Throwable t) {
            // битый или нечитаемый пак просто пропускаем
        }
        for (List<String> l : m.values()) l.sort(String::compareTo);
        return m;
    }

    private static void addFile(Map<String, List<String>> m, String rel, Set<String> extra) {
        if (!rel.endsWith(".png")) return;
        String cid = classify(rel);
        if (cid == null && extra.contains(rel)) cid = "maker";
        if (cid != null) m.computeIfAbsent(cid, k -> new ArrayList<>()).add(rel);
    }

    /** Путь превью для стиля в коллекции: «эталонная» текстура, а если её нет — первая попавшаяся. */
    public static String previewRel(Collection c, Source s) {
        List<String> l = s.files(c.id());
        if (l.isEmpty()) return null;
        return l.contains(c.preview()) ? c.preview() : l.get(0);
    }

    // ---------------------------------------------------------------- превью-текстуры

    public record Tex(Identifier id, int w, int h) {}

    private static final Tex NONE = new Tex(null, 0, 0);
    private static final int CACHE_MAX = 400;
    private static final int LOADS_PER_FRAME = 8;
    private static final LinkedHashMap<String, Tex> CACHE = new LinkedHashMap<>(256, 0.75f, true);
    private static int counter;
    private static int loadsThisFrame;

    public static void beginFrame() { loadsThisFrame = 0; }

    /** Текстура для превью. Грузится лениво, по несколько штук за кадр; пока не загружена — null. */
    public static Tex tex(Source s, String rel) {
        String k = s.key + "|" + rel;
        Tex t = CACHE.get(k);
        if (t != null) return t == NONE ? null : t;
        if (loadsThisFrame >= LOADS_PER_FRAME) return null;
        loadsThisFrame++;

        Tex made = NONE;
        try {
            byte[] data = s.read(rel);
            if (data != null) {
                NativeImage img = NativeImage.read(new ByteArrayInputStream(data));
                NativeImageBackedTexture nt = Compat.nativeTex(img, false);
                Identifier id = Identifier.of("oclclient", "asset_editor/t" + (counter++));
                MinecraftClient mc = MinecraftClient.getInstance();
                mc.getTextureManager().registerTexture(id, nt);
                made = new Tex(id, img.getWidth(), img.getHeight());
            }
        } catch (Throwable ignored) {}
        CACHE.put(k, made);

        while (CACHE.size() > CACHE_MAX) {
            Iterator<Map.Entry<String, Tex>> it = CACHE.entrySet().iterator();
            Map.Entry<String, Tex> first = it.next();
            it.remove();
            destroy(first.getValue());
        }
        return made == NONE ? null : made;
    }

    private static void destroy(Tex t) {
        if (t == null || t == NONE || t.id() == null) return;
        MinecraftClient.getInstance().getTextureManager().destroyTexture(t.id());
    }

    public static void clearCache() {
        for (Tex t : CACHE.values()) destroy(t);
        CACHE.clear();
    }

    // ---------------------------------------------------------------- сборка пака

    /**
     * Что и откуда писать в пак: путь текстуры -> источник. Сначала идут стили коллекций,
     * потом замены отдельных предметов (ключи ITEM_PREFIX + путь); предмет со стилем Default просто не пишется.
     */
    private static Map<String, Source> plan(Map<String, String> selection, Snapshot snap) {
        Map<String, Source> plan = new LinkedHashMap<>();
        for (Map.Entry<String, String> en : selection.entrySet()) {
            if (en.getKey().startsWith(ITEM_PREFIX)) continue;
            Collection c = byId(en.getKey());
            Source s = snap.find(en.getValue());
            if (c == null || s == null || s.kind == Kind.DEFAULT) continue;
            for (String rel : s.files(c.id())) plan.put(rel, s);
        }
        for (Map.Entry<String, String> en : selection.entrySet()) {
            if (!en.getKey().startsWith(ITEM_PREFIX)) continue;
            String rel = en.getKey().substring(ITEM_PREFIX.length());
            Source s = snap.find(en.getValue());
            if (s == null) continue;
            if (s.kind == Kind.DEFAULT) plan.remove(rel);
            else plan.put(rel, s);
        }
        return plan;
    }

    /**
     * Предметы, у которых ванильная модель в 1.21.4+ ссылается не на одноимённую текстуру:
     * enchanted_golden_apple использует item/golden_apple. Чтобы выбранная текстура
     * зачарованного яблока применилась, кладём в пак переопределение модели и item-определения.
     */
    private static final Set<String> OWN_TEXTURE_ITEMS = Set.of("enchanted_golden_apple");
    private static final String ITEM_MODELS = "assets/minecraft/models/item/";
    private static final String ITEM_DEFS = "assets/minecraft/items/";

    private static Map<String, byte[]> itemModelExtras(String rel) {
        if (!rel.startsWith("item/") || !rel.endsWith(".png")) return Map.of();
        String id = rel.substring("item/".length(), rel.length() - ".png".length());
        if (!OWN_TEXTURE_ITEMS.contains(id)) return Map.of();
        String tex = "minecraft:item/" + id;
        String model = "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"" + tex + "\"}}";
        String def = "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + tex + "\"}}";
        Map<String, byte[]> out = new LinkedHashMap<>();
        out.put(ITEM_MODELS + id + ".json", model.getBytes(StandardCharsets.UTF_8));
        out.put(ITEM_DEFS + id + ".json", def.getBytes(StandardCharsets.UTF_8));
        return out;
    }

    private static String sanitize(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (s.length() > 48) s = s.substring(0, 48).trim();
        return s.isEmpty() ? "OCL Mix" : s;
    }

    private static void put(ZipOutputStream zo, Set<String> written, String name, byte[] data) throws IOException {
        if (!written.add(name)) return;
        zo.putNextEntry(new ZipEntry(name));
        zo.write(data);
        zo.closeEntry();
    }

    /**
     * Собирает zip-пак в resourcepacks/ из выбранных стилей (коллекция -> ключ стиля).
     * Стиль Default ничего не пишет (там остаётся то, что и так включено в игре).
     * Вызывается из фонового потока.
     * @return путь к созданному файлу
     */
    public static Path build(String name, Map<String, String> selection, Snapshot snap) throws IOException {
        Path root = PackFolders.root();
        Files.createDirectories(root);
        String base = sanitize(name);
        Path out = root.resolve(base + ".zip");
        for (int i = 2; Files.exists(out); i++) out = root.resolve(base + " (" + i + ").zip");

        Set<String> written = new HashSet<>();
        int copied = 0;
        try (ZipOutputStream zo = new ZipOutputStream(Files.newOutputStream(out), StandardCharsets.UTF_8)) {
            String meta = "{\"pack\":{\"pack_format\":" + PACK_FORMAT + ",\"description\":\"OCL Asset Editor mix\"}}";
            put(zo, written, "pack.mcmeta", meta.getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, Source> en : plan(selection, snap).entrySet()) {
                String rel = en.getKey();
                Source s = en.getValue();
                byte[] data = s.read(rel);
                if (data == null) continue;
                put(zo, written, TEX + rel, data);
                copied++;
                byte[] anim = s.read(rel + ".mcmeta");
                if (anim != null) put(zo, written, TEX + rel + ".mcmeta", anim);
                for (Map.Entry<String, byte[]> extra : itemModelExtras(rel).entrySet()) {
                    put(zo, written, extra.getKey(), extra.getValue());
                }
            }
        }
        if (copied == 0) {
            Files.deleteIfExists(out);
            throw new IOException("нет текстур для записи");
        }
        return out;
    }

    private static void deleteTree(Path p) throws IOException {
        if (!Files.exists(p)) return;
        try (Stream<Path> s = Files.walk(p)) {
            for (Path x : s.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(x);
        }
    }

    private static void writeFile(Path f, byte[] data) throws IOException {
        Files.createDirectories(f.getParent());
        Files.write(f, data);
    }

    /**
     * «Применить»: пересобирает служебный пак-папку resourcepacks/OCL Asset Editor из выбранных стилей.
     * Пустой выбор удаляет пак. Вызывается из фонового потока.
     * @return папка пака или null, если писать нечего
     */
    public static Path buildLive(Map<String, String> selection, Snapshot snap) throws IOException {
        Path dir = PackFolders.root().resolve(LIVE_NAME);
        deleteTree(dir);
        int copied = 0;
        Files.createDirectories(dir);
        String meta = "{\"pack\":{\"pack_format\":" + PACK_FORMAT + ",\"description\":\"OCL Asset Editor\"}}";
        writeFile(dir.resolve("pack.mcmeta"), meta.getBytes(StandardCharsets.UTF_8));
        for (Map.Entry<String, Source> en : plan(selection, snap).entrySet()) {
            String rel = en.getKey();
            Source s = en.getValue();
            byte[] data = s.read(rel);
            if (data == null) continue;
            writeFile(dir.resolve(TEX + rel), data);
            copied++;
            byte[] anim = s.read(rel + ".mcmeta");
            if (anim != null) writeFile(dir.resolve(TEX + rel + ".mcmeta"), anim);
            for (Map.Entry<String, byte[]> extra : itemModelExtras(rel).entrySet()) {
                writeFile(dir.resolve(extra.getKey()), extra.getValue());
            }
        }
        if (copied == 0) {
            deleteTree(dir);
            return null;
        }
        return dir;
    }
}
