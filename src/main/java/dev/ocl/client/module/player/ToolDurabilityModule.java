package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.Toasts;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;

/** Предупреждение о прочности инструмента в руке и (опционально) защита от добивания последних единиц. */
public class ToolDurabilityModule extends Module {
    private final NumberSetting percent = add(new NumberSetting("Предупреждать при (%)", 10, 1, 50, 1));
    private final NumberSetting minLeft = add(new NumberSetting("Блокировать ломание при ≤ (ед.)", 5, 1, 50, 1));
    private final BoolSetting block = add(new BoolSetting("Блокировать ломание блоков", false));
    private final BoolSetting sound = add(new BoolSetting("Звук", true));

    private int t;

    public ToolDurabilityModule() {
        super("Прочность инструмента", "Предупреждение о почти сломанном инструменте", Category.PLAYER);
        setEnabled(true);
        AttackBlockCallback.EVENT.register((player, world, hand, pos, dir) -> {
            if (!world.isClient() || !isEnabled() || !block.get() || player.isCreative() || player.isSneaking()) {
                return ActionResult.PASS;
            }
            ItemStack s = player.getMainHandStack();
            if (s.isDamageable() && s.getMaxDamage() - s.getDamage() <= minLeft.getInt()) {
                Toasts.push("Инструмент почти сломан (Shift — обойти)");
                return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });
    }

    @Override
    public void onTick() {
        if (mc.player == null || ++t % 10 != 0) return;
        ItemStack s = mc.player.getMainHandStack();
        if (s.isEmpty() || !s.isDamageable()) return;
        int max = s.getMaxDamage();
        if (max <= 0) return;
        int left = max - s.getDamage();
        float pct = 100f * left / max;
        if (pct <= percent.get() || left <= minLeft.getInt()) {
            Alerts.raise("tool", s.getName().getString() + ": осталось " + left, 0xFFFFAA00, sound.get(), 12000);
        }
    }
}
