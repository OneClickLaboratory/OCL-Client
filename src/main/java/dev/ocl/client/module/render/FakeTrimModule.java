package dev.ocl.client.module.render;

import dev.ocl.client.gui.FakeTrimScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.equipment.trim.ArmorTrim;
import net.minecraft.item.equipment.trim.ArmorTrimMaterial;
import net.minecraft.item.equipment.trim.ArmorTrimPattern;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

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
    private final Map<String, RegistryEntry<ArmorTrimPattern>> patCache = new HashMap<>();
    private final Map<String, RegistryEntry<ArmorTrimMaterial>> matCache = new HashMap<>();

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
            net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
            mc.setScreen(new FakeTrimScreen(mc.currentScreen));
        }));
    }

    // ---- иконки для окна: шаблон кузнечного дела узора и предмет-материал ----
    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    private static ItemStack icon(String itemId) {
        return ICONS.computeIfAbsent(itemId, k -> {
            Identifier id = Identifier.of("minecraft", k);
            return Registries.ITEM.containsId(id) ? new ItemStack(Registries.ITEM.get(id)) : ItemStack.EMPTY;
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

    private static int slotIndex(net.minecraft.entity.EquipmentSlot s) {
        return switch (s) {
            case HEAD -> 0;
            case CHEST -> 1;
            case LEGS -> 2;
            case FEET -> 3;
            default -> -1;
        };
    }

    private void refreshCaches() {
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
        if (mc.world != cacheWorld) {
            cacheWorld = mc.world;
            patCache.clear();
            matCache.clear();
        }
    }

    private RegistryEntry<ArmorTrimPattern> pat(String id) {
        refreshCaches();
        RegistryEntry<ArmorTrimPattern> e = patCache.get(id);
        if (e == null) {
            Registry<ArmorTrimPattern> reg = net.minecraft.client.MinecraftClient.getInstance().world.getRegistryManager().getOrThrow(RegistryKeys.TRIM_PATTERN);
            e = reg.getOptional(RegistryKey.of(RegistryKeys.TRIM_PATTERN, Identifier.of("minecraft", id))).orElse(null);
            if (e != null) patCache.put(id, e);
        }
        return e;
    }

    private RegistryEntry<ArmorTrimMaterial> mat(String id) {
        refreshCaches();
        RegistryEntry<ArmorTrimMaterial> e = matCache.get(id);
        if (e == null) {
            Registry<ArmorTrimMaterial> reg = net.minecraft.client.MinecraftClient.getInstance().world.getRegistryManager().getOrThrow(RegistryKeys.TRIM_MATERIAL);
            e = reg.getOptional(RegistryKey.of(RegistryKeys.TRIM_MATERIAL, Identifier.of("minecraft", id))).orElse(null);
            if (e != null) matCache.put(id, e);
        }
        return e;
    }

    /** Из EquipmentRendererMixin: подменяет стек брони своего игрока на копию с нужной отделкой. */
    public static ItemStack apply(ItemStack stack) {
        FakeTrimModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !local || stack == null || stack.isEmpty()) return stack;
        try {
            EquippableComponent eq = stack.get(DataComponentTypes.EQUIPPABLE);
            if (eq == null) return stack;
            int i = slotIndex(eq.slot());
            if (i < 0) return stack;
            String p = m.pattern[i].get();
            if (p.equals(NONE) || net.minecraft.client.MinecraftClient.getInstance().world == null) return stack;
            RegistryEntry<ArmorTrimPattern> pe = m.pat(p);
            RegistryEntry<ArmorTrimMaterial> me = m.mat(m.material[i].get());
            if (pe == null || me == null) return stack;
            ItemStack c = stack.copy();
            c.set(DataComponentTypes.TRIM, new ArmorTrim(me, pe));
            return c;
        } catch (Throwable t) {
            return stack;
        }
    }
}
