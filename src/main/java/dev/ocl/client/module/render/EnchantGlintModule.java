package dev.ocl.client.module.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Цвет блеска зачарований. Для каждого зачарования свой цвет; предмет красится:
 * одним цветом, цветом главного зачарования, переливается цветами всех его зачарований или идёт полосами (частями) разных цветов.
 *
 * Как это работает: блеск рисуется отдельными слоями (RenderLayer с "glint" в названии). Перед их отрисовкой (GlintDrawMixin)
 * подставляется своя текстура блеска и цвет (ColorModulator). Какой предмет сейчас рисуется, известно из {@link #current}:
 * его выставляют миксины DrawContext (предметы в интерфейсе) и HeldItemRenderer (предмет в руке от первого лица).
 */
public class EnchantGlintModule extends Module {
    public static EnchantGlintModule INSTANCE;

    /** Зачарование на предмете. */
    public record Ench(String id, int level, RegistryEntry<Enchantment> entry) {}

    private record Row(String id, String ru, int rgb) {}

    private static final Row[] TABLE = {
            new Row("protection", "Защита", 0x4C8DFF),
            new Row("fire_protection", "Огнеупорность", 0xFF7A1A),
            new Row("feather_falling", "Невесомость", 0xBFEFFF),
            new Row("blast_protection", "Взрывоустойчивость", 0xFF4040),
            new Row("projectile_protection", "Защита от снарядов", 0xC0C0C0),
            new Row("respiration", "Подводное дыхание", 0x30D5FF),
            new Row("aqua_affinity", "Подводник", 0x2A7BFF),
            new Row("thorns", "Шипы", 0x2BA84A),
            new Row("depth_strider", "Покоритель глубин", 0x2FD0B8),
            new Row("frost_walker", "Ледоход", 0x9FE8FF),
            new Row("binding_curse", "Проклятие несъёмности", 0x7A1E3A),
            new Row("soul_speed", "Скорость души", 0x00E5FF),
            new Row("swift_sneak", "Проворство", 0x6B5BFF),
            new Row("sharpness", "Острота", 0xFF3B3B),
            new Row("smite", "Небесная кара", 0xFFE066),
            new Row("bane_of_arthropods", "Бич членистоногих", 0x7CB518),
            new Row("knockback", "Отдача", 0xFF9F1C),
            new Row("fire_aspect", "Заговор огня", 0xFF5A00),
            new Row("looting", "Добыча", 0xFFC400),
            new Row("sweeping_edge", "Разящий клинок", 0xFF66C4),
            new Row("efficiency", "Эффективность", 0xFFF04D),
            new Row("silk_touch", "Шёлковое касание", 0xF2F2F2),
            new Row("unbreaking", "Прочность", 0x8E8EA8),
            new Row("fortune", "Удача", 0x4DFF88),
            new Row("power", "Сила", 0xFF4D4D),
            new Row("punch", "Отбрасывание", 0xFFA040),
            new Row("flame", "Огненная стрела", 0xFF6A00),
            new Row("infinity", "Бесконечность", 0xB347FF),
            new Row("luck_of_the_sea", "Везучий рыбак", 0x3DD6A0),
            new Row("lure", "Приманка", 0x5AB0FF),
            new Row("loyalty", "Верность", 0x4DA6FF),
            new Row("impaling", "Пронзатель", 0x2D8CFF),
            new Row("riptide", "Тягун", 0x00BFFF),
            new Row("channeling", "Громовержец", 0xFFF27A),
            new Row("multishot", "Тройной выстрел", 0xFF8AD8),
            new Row("quick_charge", "Быстрая перезарядка", 0xFFD84D),
            new Row("piercing", "Пронзающая стрела", 0xE0E0FF),
            new Row("density", "Плотность", 0x9A6B3F),
            new Row("breach", "Брешь", 0xC86A2E),
            new Row("wind_burst", "Порыв ветра", 0xA8F0FF),
            new Row("mending", "Починка", 0x55FF55),
            new Row("vanishing_curse", "Проклятие утраты", 0x6A2C91),
    };

    private final ModeSetting mode = add(new ModeSetting("Режим", "По зачарованиям",
            "Единый цвет", "По зачарованиям", "Переливание", "Полосами"));
    private final ModeSetting scope = add(new ModeSetting("Где красить", "Инвентарь и рука", "Инвентарь и рука", "Везде"));
    private final NumberSetting speed = add(new NumberSetting("Скорость переливания", 5, 1, 20, 1));
    private final NumberSetting strength = add(new NumberSetting("Яркость блеска (%)", 100, 30, 200, 5));
    private final ColorSetting base = add(new ColorSetting("Единый цвет / цвет по умолчанию", 0xB45AFF));
    private final Map<String, ColorSetting> colors = new LinkedHashMap<>();

    /** Стек, чей блеск рисуется прямо сейчас (null — неизвестно). */
    public static ItemStack current;
    private static boolean tinted;

    public EnchantGlintModule() {
        super("Цвет блеска зачарований",
                "Красит блеск зачарованных предметов: свой цвет на каждое зачарование, переливание или полосы. "
                        + "Режим «Полосами» — части блеска разных цветов; «Переливание» — плавная смена цветов зачарований",
                Category.RENDER);
        INSTANCE = this;
        for (Row r : TABLE) colors.put(r.id, add(new ColorSetting("Цвет: " + r.ru, r.rgb)));
    }

    // ------------------------------------------------------------------ зачарования предмета

    public static List<Ench> enchants(ItemStack s) {
        List<Ench> r = new ArrayList<>();
        if (s == null || s.isEmpty()) return r;
        collect(s.get(DataComponentTypes.ENCHANTMENTS), r);
        collect(s.get(DataComponentTypes.STORED_ENCHANTMENTS), r);
        r.sort((a, b) -> {
            if (a.level != b.level) return Integer.compare(b.level, a.level);
            return Integer.compare(index(a.id), index(b.id));
        });
        return r;
    }

    private static void collect(ItemEnchantmentsComponent c, List<Ench> out) {
        if (c == null) return;
        for (RegistryEntry<Enchantment> e : c.getEnchantments()) {
            String path = e.getKey().map(k -> k.getValue().getPath()).orElse(null);
            if (path != null) out.add(new Ench(path, c.getLevel(e), e));
        }
    }

    private static int index(String id) {
        for (int i = 0; i < TABLE.length; i++) if (TABLE[i].id.equals(id)) return i;
        return TABLE.length;
    }

    /** Цвет зачарования по идентификатору (для модов без записи в таблице — цвет из хэша имени). */
    public static int colorOf(String id) {
        EnchantGlintModule m = INSTANCE;
        ColorSetting c = m == null ? null : m.colors.get(id);
        if (c != null) return c.get();
        float hue = (Math.abs(id.hashCode()) % 360) / 360f;
        return java.awt.Color.HSBtoRGB(hue, 0.75f, 1f) & 0xFFFFFF;
    }

    private static int[] colorsFor(ItemStack s) {
        List<Ench> l = enchants(s);
        int[] r = new int[l.size()];
        for (int i = 0; i < r.length; i++) r[i] = colorOf(l.get(i).id);
        return r;
    }

    // ------------------------------------------------------------------ какой предмет рисуется

    @Override
    public void onFrame() { current = null; }

    @Override
    public void onDisable() { current = null; tinted = false; }

    public static void beginHeld(ItemStack s) {
        EnchantGlintModule m = INSTANCE;
        if (m != null && m.isEnabled()) current = s;
    }

    /** Предмет в руке: блеск дорисовывается сразу, пока известен цвет (иначе он смешался бы с блеском другой руки). */
    public static void endHeld(Object vcp) {
        ItemStack s = current;
        if (s == null) return;
        try {
            Object v = vcp;
            while (v instanceof dev.ocl.client.util.Wrapped w) v = w.inner();
            if (!s.isEmpty() && s.hasGlint() && v instanceof VertexConsumerProvider.Immediate imm) imm.draw();
        } catch (Throwable ignored) {}
        current = null;
    }

    public static void beginGui(ItemStack s) {
        EnchantGlintModule m = INSTANCE;
        if (m != null && m.isEnabled()) current = s;
    }

    // ------------------------------------------------------------------ подмена цвета и текстуры блеска

    private static final Map<RenderLayer, Boolean> GLINT = new IdentityHashMap<>();

    private static boolean isGlint(RenderLayer layer) {
        Boolean b = GLINT.get(layer);
        if (b == null) {
            boolean g = false;
            try { g = layer.toString().toLowerCase(Locale.ROOT).contains("glint"); } catch (Throwable ignored) {}
            GLINT.put(layer, g);
            return g;
        }
        return b;
    }

    /** Вызывается миксином после RenderLayer.startDrawing(). */
    public static void onStart(Object phase) {
        EnchantGlintModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !(phase instanceof RenderLayer layer) || !isGlint(layer)) return;
        ItemStack s = current;
        if (s == null && !m.scope.is("Везде")) return;
        try {
            int[] cols = s == null ? new int[0] : colorsFor(s);
            String md = m.mode.get();
            float k = (float) (m.strength.get() / 100.0);
            Identifier tex;
            float r, g, b;
            if (md.equals("Полосами") && cols.length > 0) {
                tex = bandTexture(cols, k);
                r = g = b = 1f;
            } else {
                int rgb;
                if (cols.length == 0 || md.equals("Единый цвет")) rgb = m.base.get();
                else if (md.equals("По зачарованиям")) rgb = cols[0];
                else rgb = cycle(cols, m.speed.get());
                tex = whiteTexture();
                // блеск смешивается как src*src: берём корень, чтобы на экране получился именно выбранный цвет
                r = (float) Math.sqrt(Math.min(1.0, ((rgb >> 16) & 255) / 255.0 * k));
                g = (float) Math.sqrt(Math.min(1.0, ((rgb >> 8) & 255) / 255.0 * k));
                b = (float) Math.sqrt(Math.min(1.0, (rgb & 255) / 255.0 * k));
            }
            if (tex == null) return;
            RenderSystem.setShaderTexture(0, tex);
            RenderSystem.setShaderColor(r, g, b, 1f);
            tinted = true;
        } catch (Throwable ignored) {
            // блеск остаётся ванильным
        }
    }

    /** Вызывается миксином после RenderLayer.endDrawing(). */
    public static void onEnd(Object phase) {
        if (!tinted || !(phase instanceof RenderLayer)) return;
        tinted = false;
        try { RenderSystem.setShaderColor(1f, 1f, 1f, 1f); } catch (Throwable ignored) {}
    }

    private static int cycle(int[] cols, double speed) {
        if (cols.length == 1) return cols[0];
        double t = System.nanoTime() / 1e9 * speed * 0.12;
        double pos = t % cols.length;
        int i = (int) pos;
        double f = pos - i;
        f = f * f * (3 - 2 * f);
        return lerp(cols[i], cols[(i + 1) % cols.length], f);
    }

    private static int lerp(int a, int b, double f) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
        int bl = (int) Math.round((a & 255) * (1 - f) + (b & 255) * f);
        return (r << 16) | (g << 8) | bl;
    }

    // ------------------------------------------------------------------ свои текстуры блеска

    private static final int SIZE = 64;
    private static Identifier white;
    private static final Map<String, Identifier> BANDS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Identifier> e) {
            if (size() <= 48) return false;
            try { MinecraftClient.getInstance().getTextureManager().destroyTexture(e.getValue()); } catch (Throwable ignored) {}
            return true;
        }
    };
    private static int counter;

    private static Identifier whiteTexture() {
        if (white == null) white = makeTexture("glint/white", null, 1f);
        return white;
    }

    private static Identifier bandTexture(int[] cols, float k) {
        StringBuilder key = new StringBuilder().append(Math.round(k * 100));
        for (int c : cols) key.append('_').append(Integer.toHexString(c));
        String ks = key.toString();
        Identifier id = BANDS.get(ks);
        if (id == null) {
            id = makeTexture("glint/band" + (counter++), cols, k);
            if (id != null) BANDS.put(ks, id);
        }
        return id;
    }

    /** Диагональные полосы блеска. Яркость задаёт рисунок, цвет — полосы вдоль них (если cols != null) или белый. */
    private static Identifier makeTexture(String path, int[] cols, float k) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, SIZE, SIZE, false);
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    double a = 0.5 + 0.5 * Math.sin((x + y) * (Math.PI * 2 * 2 / SIZE));
                    a *= a;
                    double b = 0.7 + 0.3 * Math.sin((x - y) * (Math.PI * 2 * 3 / SIZE) + 1.3);
                    double c = 0.8 + 0.2 * Math.sin((5 * x + y) * (Math.PI * 2 / SIZE));
                    double v = Math.max(0, Math.min(1, a * b * c * 1.15));
                    int rgb = 0xFFFFFF;
                    if (cols != null) {
                        int n = cols.length;
                        double t = (((x - y) % SIZE) + SIZE) % SIZE / (double) SIZE * n;
                        int i = (int) t;
                        double f = t - i;
                        double s = f < 0.75 ? 0 : (f - 0.75) / 0.25;
                        s = s * s * (3 - 2 * s);
                        rgb = lerp(cols[i % n], cols[(i + 1) % n], s);
                    }
                    double kk = cols != null ? k : 1.0;
                    int r = (int) Math.round(255 * v * Math.sqrt(Math.min(1.0, ((rgb >> 16) & 255) / 255.0 * kk)));
                    int g = (int) Math.round(255 * v * Math.sqrt(Math.min(1.0, ((rgb >> 8) & 255) / 255.0 * kk)));
                    int bl = (int) Math.round(255 * v * Math.sqrt(Math.min(1.0, (rgb & 255) / 255.0 * kk)));
                    if (cols == null) r = g = bl = (int) Math.round(255 * v);
                    img.setColorArgb(x, y, 0xFF000000 | (r << 16) | (g << 8) | bl);
                }
            }
            NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
            tex.setFilter(true, false);
            Identifier id = Identifier.of("oclclient", path);
            mc.getTextureManager().registerTexture(id, tex);
            tex.upload();
            return id;
        } catch (Throwable t) {
            return null;
        }
    }
}
