package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import dev.ocl.client.util.GLFW;

/** HitShift: после каждого удара на мгновение нажимает приседание (шифт). */
public class HitShiftModule extends Module {
    public static HitShiftModule INSTANCE;

    private final BoolSetting critsOnly = add(new BoolSetting("Только криты (присесть только после критического удара)", true));
    private final BoolSetting playersOnly = add(new BoolSetting("Только игроки (присесть только при ударе по игроку)", false));
    private final NumberSetting holdTicks = add(new NumberSetting("Держать тиков", 1, 1, 5, 1));

    private boolean active;
    private int holdLeft;

    public HitShiftModule() {
        super("HitShift", "Приседает на мгновение после каждого удара", Category.PVP);
        INSTANCE = this;
    }

    @Override
    public void onDisable() { release(); }

    /** Вызывается перед самим ударом (миксин на attackEntity). */
    public static void onAttack(Player player, Entity target) {
        HitShiftModule m = INSTANCE;
        if (m == null || !m.isEnabled() || player != m.mc.player || Mc26.screen() != null) return;
        if (m.playersOnly.get() && !(target instanceof Player)) return;
        if (m.critsOnly.get() && !isCrit(player, target)) return;
        KeyMapping sneak = m.mc.options.keyShift;
        if (sneak.isDown() || m.active) return; // уже присели — нажимать нечего
        m.active = true;
        m.holdLeft = m.holdTicks.getInt();
    }

    /** Условия критического удара из ванильной PlayerEntity.attack (кроме кулдауна). */
    private static boolean isCrit(Player p, Entity target) {
        return target instanceof net.minecraft.world.entity.LivingEntity
                && p.getAttackStrengthScale(0.5f) > 0.9f
                && p.fallDistance > 0.0
                && !p.onGround() && !p.onClimbable() && !p.isInWater()
                && !p.hasEffect(MobEffects.BLINDNESS) && !p.isPassenger() && !p.isSprinting();
    }

    @Override
    public void onPreTick() {
        if (!active) return;
        if (Mc26.screen() != null || mc.player == null) { release(); return; }
        if (holdLeft > 0) {
            holdLeft--;
            press();
        } else {
            release();
        }
    }

    private boolean toggleMode() { return mc.options.toggleCrouch().get(); }

    private boolean pressedByUs;

    private void press() {
        if (pressedByUs) return;
        pressedByUs = true;
        mc.options.keyShift.setDown(true); // в режиме «переключать» это включает приседание
    }

    private void release() {
        boolean was = pressedByUs;
        active = false;
        holdLeft = 0;
        pressedByUs = false;
        if (!was) return;
        KeyMapping sneak = mc.options.keyShift;
        if (toggleMode()) sneak.setDown(true); // второе нажатие выключает приседание обратно
        else sneak.setDown(physicallyDown(sneak));
    }

    /** Зажата ли сама клавиша приседания на клавиатуре/мыши (чтобы не отпустить то, что держит игрок). */
    private boolean physicallyDown(KeyMapping kb) {
        try {
            InputConstants.Key key = InputConstants.getKey(kb.saveString());
            long w = mc.getWindow().handle();
            if (key.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(w, key.getValue()) == GLFW.GLFW_PRESS;
            if (key.getType() == InputConstants.Type.KEYSYM) return GLFW.glfwGetKey(w, key.getValue()) == GLFW.GLFW_PRESS;
        } catch (Throwable ignored) {}
        return false;
    }
}
