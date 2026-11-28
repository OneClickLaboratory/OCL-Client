package dev.ocl.client.util;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;

/** Классификация предметов по идентификатору (не зависит от классов Minecraft, поэтому стабильна между версиями). */
public final class ItemClass {
    private ItemClass() {}

    public static String id(ItemStack s) { return Registries.ITEM.getId(s.getItem()).toString(); }
    public static String id(Item i) { return Registries.ITEM.getId(i).toString(); }
    public static String path(ItemStack s) { return Registries.ITEM.getId(s.getItem()).getPath(); }

    public static boolean isSword(ItemStack s) { return path(s).endsWith("_sword"); }
    public static boolean isAxe(ItemStack s) { return path(s).endsWith("_axe"); }
    public static boolean isPickaxe(ItemStack s) { return path(s).endsWith("_pickaxe"); }
    public static boolean isShovelOrHoe(ItemStack s) { String p = path(s); return p.endsWith("_shovel") || p.endsWith("_hoe"); }
    public static boolean isTool(ItemStack s) { return isAxe(s) || isPickaxe(s) || isShovelOrHoe(s) || s.isOf(Items.SHEARS) || s.isOf(Items.FISHING_ROD) || s.isOf(Items.FLINT_AND_STEEL); }
    public static boolean isRanged(ItemStack s) { return s.isOf(Items.BOW) || s.isOf(Items.CROSSBOW) || s.isOf(Items.TRIDENT) || s.isOf(Items.MACE); }
    public static boolean isWeapon(ItemStack s) { return isSword(s) || isAxe(s) || isRanged(s); }

    public static boolean isArmor(ItemStack s) {
        String p = path(s);
        return p.endsWith("_helmet") || p.endsWith("_chestplate") || p.endsWith("_leggings") || p.endsWith("_boots")
                || s.isOf(Items.ELYTRA) || s.isOf(Items.TURTLE_HELMET) || s.isOf(Items.SHIELD);
    }

    public static boolean isFood(ItemStack s) { return s.contains(DataComponentTypes.FOOD); }
    public static boolean isShulker(ItemStack s) { return path(s).endsWith("shulker_box"); }
    public static boolean isBlock(ItemStack s) { return s.getItem() instanceof BlockItem; }

    public static boolean isPotion(ItemStack s) {
        return s.isOf(Items.POTION) || s.isOf(Items.SPLASH_POTION) || s.isOf(Items.LINGERING_POTION) || s.isOf(Items.TIPPED_ARROW)
                || s.isOf(Items.EXPERIENCE_BOTTLE);
    }

    public static boolean isValuable(ItemStack s) {
        String p = path(s);
        return p.contains("diamond") || p.contains("netherite") || p.contains("ancient_debris") || p.contains("emerald")
                || s.isOf(Items.NETHER_STAR) || s.isOf(Items.DRAGON_EGG) || s.isOf(Items.BEACON);
    }

    public static boolean isEnchanted(ItemStack s) {
        return !s.getOrDefault(DataComponentTypes.ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT).isEmpty();
    }
}
