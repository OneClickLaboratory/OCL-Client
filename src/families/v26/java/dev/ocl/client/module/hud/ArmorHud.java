package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.setting.BoolSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public class ArmorHud extends HudModule {
    private final BoolSetting percent = add(new BoolSetting("Прочность в %", true));

    public ArmorHud() { super("Броня", "Надетая броня и её прочность"); }

    @Override
    public int[] hudBounds() {
        return new int[]{mc.getWindow().getGuiScaledWidth() - 64, mc.getWindow().getGuiScaledHeight() / 2 - 36, 62, 72};
    }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        if (mc.player == null) return;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        int x = mc.getWindow().getGuiScaledWidth() - 22;
        int y = mc.getWindow().getGuiScaledHeight() / 2 - 36;
        for (EquipmentSlot slot : slots) {
            ItemStack s = mc.player.getItemBySlot(slot);
            if (s.isEmpty()) continue;
            ArmorDamageModule.drawHudPlate(ctx, s, x, y);
            ctx.item(s, x, y);
            ctx.itemDecorations(mc.font, s, x, y);
            if (percent.get() && s.isDamageableItem()) {
                int p = (s.getMaxDamage() - s.getDamageValue()) * 100 / s.getMaxDamage();
                String t = p + "%";
                int col = ArmorDamageModule.INSTANCE != null && ArmorDamageModule.INSTANCE.isEnabled()
                        ? ArmorDamageModule.colorOf(s)
                        : (p > 50 ? Theme.TEXT : (p > 20 ? 0xFFFFC04C : 0xFFFF5555));
                ctx.text(mc.font, t, x - 4 - mc.font.width(t), y + 5, col, true);
            }
            y += 18;
        }
    }
}
