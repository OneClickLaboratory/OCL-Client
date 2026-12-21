package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.setting.BoolSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

public class ArmorHud extends HudModule {
    private final BoolSetting percent = add(new BoolSetting("Прочность в %", true));

    public ArmorHud() { super("Броня", "Надетая броня и её прочность"); }

    @Override
    public int[] hudBounds() {
        return new int[]{mc.getWindow().getScaledWidth() - 64, mc.getWindow().getScaledHeight() / 2 - 36, 62, 72};
    }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            renderPreview(ctx);
            return;
        }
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
            ArmorDamageModule.drawItemDurability(ctx, s, x, y);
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

    private void renderPreview(DrawContext ctx) {
        ItemStack[] samples = {new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
                new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS)};
        int[] percents = {92, 76, 54, 31};
        int x = mc.getWindow().getScaledWidth() - 22;
        int y = mc.getWindow().getScaledHeight() / 2 - 36;
        for (int i = 0; i < samples.length; i++) {
            ItemStack s = samples[i].copy();
            s.setDamage(s.getMaxDamage() * (100 - percents[i]) / 100);
            ArmorDamageModule.drawHudPlate(ctx, s, x, y);
            ctx.drawItem(s, x, y);
            ctx.drawStackOverlay(mc.textRenderer, s, x, y);
            ArmorDamageModule.drawItemDurability(ctx, s, x, y);
            if (percent.get()) {
                int p = percents[i];
                String t = p + "%";
                int col = p > 50 ? Theme.TEXT : (p > 20 ? 0xFFFFC04C : 0xFFFF5555);
                ctx.drawText(mc.textRenderer, t, x - 4 - mc.textRenderer.getWidth(t), y + 5, col, true);
            }
            y += 18;
        }
    }
}
