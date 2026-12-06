package dev.ocl.client.util;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Классификация предметов по идентификатору (не зависит от классов Minecraft, поэтому стабильна между версиями). */
public final class ItemClass {
    private ItemClass() {}

    public static String id(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).toString(); }
    public static String id(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }
    public static String path(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(); }

    public static boolean isSword(ItemStack s) { return path(s).endsWith("_sword"); }
    public static boolean isAxe(ItemStack s) { return path(s).endsWith("_axe"); }
    public static boolean isPickaxe(ItemStack s) { return path(s).endsWith("_pickaxe"); }
    public static boolean isShovelOrHoe(ItemStack s) { String p = path(s); return p.endsWith("_shovel") || p.endsWith("_hoe"); }
    public static boolean isTool(ItemStack s) { return isAxe(s) || isPickaxe(s) || isShovelOrHoe(s) || s.is(Items.SHEARS) || s.is(Items.FISHING_ROD) || s.is(Items.FLINT_AND_STEEL); }
    public static boolean isRanged(ItemStack s) { return s.is(Items.BOW) || s.is(Items.CROSSBOW) || s.is(Items.TRIDENT) || s.is(Items.MACE); }
    public static boolean isWeapon(ItemStack s) { return isSword(s) || isAxe(s) || isRanged(s); }

    public static boolean isArmor(ItemStack s) {
        String p = path(s);
        return p.endsWith("_helmet") || p.endsWith("_chestplate") || p.endsWith("_leggings") || p.endsWith("_boots")
                || s.is(Items.ELYTRA) || s.is(Items.TURTLE_HELMET) || s.is(Items.SHIELD);
    }

    public static boolean isFood(ItemStack s) { return s.has(DataComponents.FOOD); }
    public static boolean isShulker(ItemStack s) { return path(s).endsWith("shulker_box"); }
    public static boolean isBlock(ItemStack s) { return s.getItem() instanceof BlockItem; }

    public static boolean isPotion(ItemStack s) {
        return s.is(Items.POTION) || s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION) || s.is(Items.TIPPED_ARROW)
                || s.is(Items.EXPERIENCE_BOTTLE);
    }

    public static boolean isValuable(ItemStack s) {
        String p = path(s);
        return p.contains("diamond") || p.contains("netherite") || p.contains("ancient_debris") || p.contains("emerald")
                || s.is(Items.NETHER_STAR) || s.is(Items.DRAGON_EGG) || s.is(Items.BEACON);
    }

    public static boolean isEnchanted(ItemStack s) {
        return !s.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty();
    }
}
