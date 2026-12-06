package dev.ocl.client.module.pvp;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Alerts;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Предупреждение, когда броня (и элитры) почти сломаны. */
public class ArmorWarningModule extends Module {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final NumberSetting threshold = add(new NumberSetting("Порог прочности (%)", 15, 1, 60, 1));
    private final BoolSetting sound = add(new BoolSetting("Звук", true));
    private final NumberSetting repeat = add(new NumberSetting("Повтор (с)", 15, 3, 120, 1));
    private int t;

    public ArmorWarningModule() {
        super("Броня: предупреждение", "Предупреждение о низкой прочности брони", Category.PVP);
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null || ++t % 10 != 0) return;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack s = mc.player.getItemBySlot(slot);
            if (s.isEmpty() || !s.isDamageableItem()) continue;
            int max = s.getMaxDamage();
            if (max <= 0) continue;
            float pct = 100f * (max - s.getDamageValue()) / max;
            if (pct <= threshold.get()) {
                Alerts.raise("armor_" + slot.getName(), s.getHoverName().getString() + ": " + (int) pct + "%",
                        0xFFFF5555, sound.get(), (long) (repeat.get() * 1000));
            }
        }
    }
}
