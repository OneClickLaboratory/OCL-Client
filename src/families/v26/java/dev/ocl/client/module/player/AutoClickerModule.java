package dev.ocl.client.module.player;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.mixin.extra.MinecraftClientAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.GLFW;

import java.util.Random;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** Автокликер: кнопка мыши, задержка, только по мобам, режим удержания или переключения. */
public class AutoClickerModule extends Module {
    private final ModeSetting button = add(new ModeSetting("Кнопка мыши", "ЛКМ", "ЛКМ", "ПКМ"));
    private final ModeSetting mode = add(new ModeSetting("Режим", "Удержание", "Удержание", "Переключение"));
    private final KeybindSetting toggleKey = add(new KeybindSetting("Клавиша переключения", KeybindSetting.NONE));
    private final NumberSetting delayMin = add(new NumberSetting("Задержка мин (мс)", 70, 20, 1000, 5));
    private final NumberSetting delayMax = add(new NumberSetting("Задержка макс (мс)", 110, 20, 1000, 5));
    private final BoolSetting onlyMobs = add(new BoolSetting("Только по мобам", false));
    private final BoolSetting includePlayers = add(new BoolSetting("…включая игроков", true));
    private final BoolSetting cooldown = add(new BoolSetting("Ждать кулдаун оружия (ЛКМ)", true));
    private final BoolSetting pauseUsing = add(new BoolSetting("Не кликать при еде/щите", true));

    private final Random rnd = new Random();
    private boolean toggled;
    private long nextAt;

    public AutoClickerModule() {
        super("AutoClicker", "Автоматические клики: мобы, задержка, кнопка мыши", Category.PLAYER);
    }

    @Override public void onDisable() { toggled = false; }

    @Override
    public void onFrame() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        long win = mc.getWindow().handle();
        boolean left = button.is("ЛКМ");

        if (mode.is("Переключение")) {
            if (toggleKey.consumePress(win, Mc26.screen() == null)) {
                toggled = !toggled;
                Toasts.push("AutoClicker: " + (toggled ? "вкл" : "выкл"));
            }
        } else {
            toggleKey.consumePress(win, false);
        }

        boolean active;
        if (mode.is("Переключение")) active = toggled;
        else active = GLFW.glfwGetMouseButton(win, left ? GLFW.GLFW_MOUSE_BUTTON_LEFT : GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        if (!active || Mc26.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return;
        if (pauseUsing.get() && mc.player.isUsingItem() && left) return;

        long now = System.nanoTime();
        if (now < nextAt) return;

        if (left) {
            Entity target = null;
            if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) {
                target = ((EntityHitResult) mc.hitResult).getEntity();
            }
            if (onlyMobs.get() && !isMob(target)) return;
            if (cooldown.get() && target != null && mc.player.getAttackStrengthScale(0.5f) < 0.92f) return;
        }

        schedule(now);
        try {
            MinecraftClientAccessor acc = (MinecraftClientAccessor) (Object) mc;
            if (left) acc.ocl$doAttack(); else acc.ocl$doItemUse();
        } catch (Throwable t) {
            fallback(left);
        }
    }

    private boolean isMob(Entity e) {
        if (!(e instanceof LivingEntity)) return false;
        if (e instanceof Player) return includePlayers.get();
        return e instanceof Mob || e instanceof Enemy;
    }

    private void schedule(long now) {
        double lo = Math.min(delayMin.get(), delayMax.get()), hi = Math.max(delayMin.get(), delayMax.get());
        double ms = lo + rnd.nextDouble() * (hi - lo);
        nextAt = now + (long) (ms * 1_000_000.0);
    }

    /** Если миксин-аксессор недоступен: бьём цель напрямую. */
    private void fallback(boolean left) {
        if (left) {
            if (mc.hitResult instanceof EntityHitResult ehr) {
                mc.gameMode.attack(mc.player, ehr.getEntity());
                mc.player.swing(InteractionHand.MAIN_HAND);
            }
        } else {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
    }
}
