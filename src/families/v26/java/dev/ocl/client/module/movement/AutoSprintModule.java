package dev.ocl.client.module.movement;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import net.minecraft.world.effect.MobEffects;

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
        if (mc.player == null || Mc26.screen() != null) return;
        var p = mc.player;
        if (!mc.options.keyUp.isDown()) return;
        if (p.isShiftKeyDown() || p.isSprinting()) return;
        if (p.hasEffect(MobEffects.BLINDNESS)) return;
        if (!whileUsing.get() && p.isUsingItem()) return;
        if (!inWater.get() && p.isInWater()) return;
        if (wallStop.get() && p.horizontalCollision) return;
        if (p.getFoodData().getFoodLevel() <= 6 && !p.getAbilities().mayfly) return;
        p.setSprinting(true);
    }
}
