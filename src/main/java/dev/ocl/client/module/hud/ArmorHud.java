package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.setting.BoolSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;

public class ArmorHud extends HudModule {
    private final BoolSetting percent = add(new BoolSetting("Прочность в %", true));

    public ArmorHud() { super("Броня", "Надетая броня и её прочность"); }

    @Override
    public int[] hudBounds() {
        return new int[]{mc.getWindow().getScaledWidth() - 64, mc.getWindow().getScaledHeight() / 2 - 36, 62, 72};
    }

    @Override
    public void render(DrawContext ctx) {
        if (mc.player == null) return;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        int x = mc.getWindow().getScaledWidth() - 22;
        int y = mc.getWindow().getScaledHeight() / 2 - 36;
        for (EquipmentSlot slot : slots) {
            ItemStack s = mc.player.getEquippedStack(slot);
            if (s.isEmpty()) continue;
            ArmorDamageModule.drawHudPlate(ctx, s, x, y);
            ctx.drawItem(s, x, y);
            ctx.drawStackOverlay(mc.textRenderer, s, x, y);
            if (percent.get() && s.isDamageable()) {
                int p = (s.getMaxDamage() - s.getDamage()) * 100 / s.getMaxDamage();
                String t = p + "%";
                int col = ArmorDamageModule.INSTANCE != null && ArmorDamageModule.INSTANCE.isEnabled()
                        ? ArmorDamageModule.colorOf(s)
                        : (p > 50 ? Theme.TEXT : (p > 20 ? 0xFFFFC04C : 0xFFFF5555));
                ctx.drawText(mc.textRenderer, t, x - 4 - mc.textRenderer.getWidth(t), y + 5, col, true);
            }
            y += 18;
        }
    }
}
