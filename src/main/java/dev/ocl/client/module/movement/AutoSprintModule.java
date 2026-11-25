package dev.ocl.client.module.movement;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import net.minecraft.entity.effect.StatusEffects;

/** Автоспринт: бежишь, пока зажато «вперёд», не нужно жать Ctrl. */
public class AutoSprintModule extends Module {
    private final BoolSetting whileUsing = add(new BoolSetting("Бежать при использовании предмета", false));
    private final BoolSetting inWater = add(new BoolSetting("Бежать в воде", true));
    private final BoolSetting wallStop = add(new BoolSetting("Не бежать в стену", true));

    public AutoSprintModule() {
        super("AutoSprint", "Автоматический бег при движении вперёд", Category.MOVEMENT);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.currentScreen != null) return;
        var p = mc.player;
        if (!mc.options.forwardKey.isPressed()) return;
        if (p.isSneaking() || p.isSprinting()) return;
        if (p.hasStatusEffect(StatusEffects.BLINDNESS)) return;
        if (!whileUsing.get() && p.isUsingItem()) return;
        if (!inWater.get() && p.isTouchingWater()) return;
        if (wallStop.get() && p.horizontalCollision) return;
        if (p.getHungerManager().getFoodLevel() <= 6 && !p.getAbilities().allowFlying) return;
        p.setSprinting(true);
    }
}
