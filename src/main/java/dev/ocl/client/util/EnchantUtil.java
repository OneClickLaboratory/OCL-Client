package dev.ocl.client.util;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.entry.RegistryEntry;

/** Уровень зачарования по идентификатору без пространства имён, например "unbreaking" или "blast_protection". */
public final class EnchantUtil {
    private EnchantUtil() {}

    public static int level(ItemStack s, String path) {
        if (s == null || s.isEmpty()) return 0;
        ItemEnchantmentsComponent c = s.getOrDefault(DataComponentTypes.ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT);
        for (RegistryEntry<Enchantment> e : c.getEnchantments()) {
            if (e.getKey().map(k -> k.getValue().getPath().equals(path)).orElse(false)) return c.getLevel(e);
        }
        return 0;
    }
}
