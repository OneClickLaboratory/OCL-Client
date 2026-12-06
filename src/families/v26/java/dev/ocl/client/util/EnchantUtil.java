package dev.ocl.client.util;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Уровень зачарования по идентификатору без пространства имён, например "unbreaking" или "blast_protection". */
public final class EnchantUtil {
    private EnchantUtil() {}

    public static int level(ItemStack s, String path) {
        if (s == null || s.isEmpty()) return 0;
        ItemEnchantments c = s.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> e : c.keySet()) {
            if (e.unwrapKey().map(k -> k.identifier().getPath().equals(path)).orElse(false)) return c.getLevel(e);
        }
        return 0;
    }
}
