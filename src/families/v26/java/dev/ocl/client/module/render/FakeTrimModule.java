package dev.ocl.client.module.render;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.FakeTrimScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;

/**
 * Fake Trim: отделка на твою броню, видна только тебе (локально). Узор и материал отдельно для шлема, нагрудника, поножей и ботинок.
 * Настраивается в окне с превью (кнопка в настройках функции). Подмена идёт в EquipmentRendererMixin (стек брони копируется с компонентом trim).
 */
public class FakeTrimModule extends Module {
    public static FakeTrimModule INSTANCE;

    public static final String NONE = "Нет";
    public static final String[] PATTERNS = {"sentry", "dune", "coast", "wild", "ward", "eye", "vex", "tide", "snout", "rib",
            "spire", "wayfinder", "shaper", "silence", "raiser", "host", "flow", "bolt"};
    public static final String[] PATTERN_RU = {"Страж", "Дюна", "Берег", "Дикость", "Хранитель", "Око", "Досаждатель", "Прилив", "Рыло", "Ребро",
            "Шпиль", "Путеводитель", "Творец", "Тишина", "Воспитатель", "Хозяин", "Поток", "Болт"};
    public static final String[] MATERIALS = {"quartz", "iron", "netherite", "redstone", "copper", "gold", "emerald", "diamond", "lapis", "amethyst", "resin"};
    public static final String[] MATERIAL_RU = {"Кварц", "Железо", "Незерит", "Редстоун", "Медь", "Золото", "Изумруд", "Алмаз", "Лазурит", "Аметист", "Смола"};
    public static final int[] MATERIAL_COLOR = {0xE3D4C4, 0xD8D8D8, 0x625859, 0x971607, 0xB4684D, 0xDEB12D, 0x11A036, 0x6EECD2, 0x416E97, 0x9A5CC6, 0xFC7812};
    /** Предметы-иконки материалов (как в игре: слиток, самоцвет…). */
    public static final String[] MATERIAL_ITEM = {"quartz", "iron_ingot", "netherite_ingot", "redstone", "copper_ingot", "gold_ingot", "emerald", "diamond", "lapis_lazuli", "amethyst_shard", "resin_brick"};
    public static final String[] SLOTS_RU = {"Шлем", "Нагрудник", "Поножи", "Ботинки"};

    /** true, пока рисуется броня своего игрока (ставит ArmorFeatureRendererMixin). */
    public static boolean local;

    private final ModeSetting[] pattern = new ModeSetting[4];
    private final ModeSetting[] material = new ModeSetting[4];

    private Object cacheWorld;
    private final Map<String, Holder<TrimPattern>> patCache = new HashMap<>();
    private final Map<String, Holder<TrimMaterial>> matCache = new HashMap<>();

    public FakeTrimModule() {
        super("Fake Trim", "Локальная отделка на твою броню (видна только тебе): узор и материал для каждой детали, с превью", Category.RENDER);
        INSTANCE = this;
        String[] pats = new String[PATTERNS.length + 1];
        pats[0] = NONE;
        System.arraycopy(PATTERNS, 0, pats, 1, PATTERNS.length);
        for (int i = 0; i < 4; i++) {
            pattern[i] = add(new ModeSetting(SLOTS_RU[i] + ": узор", NONE, pats));
            material[i] = add(new ModeSetting(SLOTS_RU[i] + ": материал", "diamond", MATERIALS));
        }
        add(new ButtonSetting("Открыть редактор тримов (с превью)", () -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            Mc26.setScreen(new FakeTrimScreen(Mc26.screen()));
        }));
    }

    // ---- иконки для окна: шаблон кузнечного дела узора и предмет-материал ----
    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    private static ItemStack icon(String itemId) {
        return ICONS.computeIfAbsent(itemId, k -> {
            Identifier id = Identifier.fromNamespaceAndPath("minecraft", k);
            return BuiltInRegistries.ITEM.containsKey(id) ? new ItemStack(BuiltInRegistries.ITEM.getValue(id)) : ItemStack.EMPTY;
        });
    }

    /** Иконка узора — его шаблон кузнечного дела; для «Нет» — барьер. */
    public static ItemStack patternIcon(String patternId) {
        return NONE.equals(patternId) ? icon("barrier") : icon(patternId + "_armor_trim_smithing_template");
    }

    public static ItemStack materialIcon(int index) { return icon(MATERIAL_ITEM[index]); }

    // ---- API для окна ----
    public String getPattern(int slot) { return pattern[slot].get(); }
    public String getMaterial(int slot) { return material[slot].get(); }
    public void set(int slot, String patternId, String materialId) {
        if (patternId != null) pattern[slot].set(patternId);
        if (materialId != null) material[slot].set(materialId);
    }
    public void clearAll() { for (int i = 0; i < 4; i++) pattern[i].set(NONE); }

    private static int slotIndex(net.minecraft.world.entity.EquipmentSlot s) {
        return switch (s) {
            case HEAD -> 0;
            case CHEST -> 1;
            case LEGS -> 2;
            case FEET -> 3;
            default -> -1;
        };
    }

    private void refreshCaches() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != cacheWorld) {
            cacheWorld = mc.level;
            patCache.clear();
            matCache.clear();
        }
    }

    private Holder<TrimPattern> pat(String id) {
        refreshCaches();
        Holder<TrimPattern> e = patCache.get(id);
        if (e == null) {
            Registry<TrimPattern> reg = net.minecraft.client.Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.TRIM_PATTERN);
            e = reg.get(ResourceKey.create(Registries.TRIM_PATTERN, Identifier.fromNamespaceAndPath("minecraft", id))).orElse(null);
            if (e != null) patCache.put(id, e);
        }
        return e;
    }

    private Holder<TrimMaterial> mat(String id) {
        refreshCaches();
        Holder<TrimMaterial> e = matCache.get(id);
        if (e == null) {
            Registry<TrimMaterial> reg = net.minecraft.client.Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL);
            e = reg.get(ResourceKey.create(Registries.TRIM_MATERIAL, Identifier.fromNamespaceAndPath("minecraft", id))).orElse(null);
            if (e != null) matCache.put(id, e);
        }
        return e;
    }

    /** Из EquipmentRendererMixin: подменяет стек брони своего игрока на копию с нужной отделкой. */
    public static ItemStack apply(ItemStack stack) {
        FakeTrimModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !local || stack == null || stack.isEmpty()) return stack;
        try {
            Equippable eq = stack.get(DataComponents.EQUIPPABLE);
            if (eq == null) return stack;
            int i = slotIndex(eq.slot());
            if (i < 0) return stack;
            String p = m.pattern[i].get();
            if (p.equals(NONE) || net.minecraft.client.Minecraft.getInstance().level == null) return stack;
            Holder<TrimPattern> pe = m.pat(p);
            Holder<TrimMaterial> me = m.mat(m.material[i].get());
            if (pe == null || me == null) return stack;
            ItemStack c = stack.copy();
            c.set(DataComponents.TRIM, new ArmorTrim(me, pe));
            return c;
        } catch (Throwable t) {
            return stack;
        }
    }
}
