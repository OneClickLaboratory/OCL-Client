package dev.ocl.client.module.pvp;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import org.lwjgl.glfw.GLFW;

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
    public static void onAttack(PlayerEntity player, Entity target) {
        HitShiftModule m = INSTANCE;
        if (m == null || !m.isEnabled() || player != m.mc.player || m.mc.currentScreen != null) return;
        if (m.playersOnly.get() && !(target instanceof PlayerEntity)) return;
        if (m.critsOnly.get() && !isCrit(player, target)) return;
        KeyBinding sneak = m.mc.options.sneakKey;
        if (sneak.isPressed() || m.active) return; // уже присели — нажимать нечего
        m.active = true;
        m.holdLeft = m.holdTicks.getInt();
    }

    /** Условия критического удара из ванильной PlayerEntity.attack (кроме кулдауна). */
    private static boolean isCrit(PlayerEntity p, Entity target) {
        return target instanceof net.minecraft.entity.LivingEntity
                && p.getAttackCooldownProgress(0.5f) > 0.9f
                && p.fallDistance > 0.0
                && !p.isOnGround() && !p.isClimbing() && !p.isTouchingWater()
                && !p.hasStatusEffect(StatusEffects.BLINDNESS) && !p.hasVehicle() && !p.isSprinting();
    }

    @Override
    public void onPreTick() {
        if (!active) return;
        if (mc.currentScreen != null || mc.player == null) { release(); return; }
        if (holdLeft > 0) {
            holdLeft--;
            press();
        } else {
            release();
        }
    }

    private boolean toggleMode() { return mc.options.getSneakToggled().getValue(); }

    private boolean pressedByUs;

    private void press() {
        if (pressedByUs) return;
        pressedByUs = true;
        mc.options.sneakKey.setPressed(true); // в режиме «переключать» это включает приседание
    }

    private void release() {
        boolean was = pressedByUs;
        active = false;
        holdLeft = 0;
        pressedByUs = false;
        if (!was) return;
        KeyBinding sneak = mc.options.sneakKey;
        if (toggleMode()) sneak.setPressed(true); // второе нажатие выключает приседание обратно
        else sneak.setPressed(physicallyDown(sneak));
    }

    /** Зажата ли сама клавиша приседания на клавиатуре/мыши (чтобы не отпустить то, что держит игрок). */
    private boolean physicallyDown(KeyBinding kb) {
        try {
            InputUtil.Key key = InputUtil.fromTranslationKey(kb.getBoundKeyTranslationKey());
            long w = mc.getWindow().getHandle();
            if (key.getCategory() == InputUtil.Type.MOUSE) return GLFW.glfwGetMouseButton(w, key.getCode()) == GLFW.GLFW_PRESS;
            if (key.getCategory() == InputUtil.Type.KEYSYM) return GLFW.glfwGetKey(w, key.getCode()) == GLFW.GLFW_PRESS;
        } catch (Throwable ignored) {}
        return false;
    }
}
