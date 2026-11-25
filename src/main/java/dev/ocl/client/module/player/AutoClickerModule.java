package dev.ocl.client.module.player;

import dev.ocl.client.mixin.extra.MinecraftClientAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import org.lwjgl.glfw.GLFW;

import java.util.Random;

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
        if (mc.player == null || mc.world == null || mc.interactionManager == null) return;
        long win = mc.getWindow().getHandle();
        boolean left = button.is("ЛКМ");

        if (mode.is("Переключение")) {
            if (toggleKey.consumePress(win, mc.currentScreen == null)) {
                toggled = !toggled;
                Toasts.push("AutoClicker: " + (toggled ? "вкл" : "выкл"));
            }
        } else {
            toggleKey.consumePress(win, false);
        }

        boolean active;
        if (mode.is("Переключение")) active = toggled;
        else active = GLFW.glfwGetMouseButton(win, left ? GLFW.GLFW_MOUSE_BUTTON_LEFT : GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        if (!active || mc.currentScreen != null || !mc.mouse.isCursorLocked()) return;
        if (pauseUsing.get() && mc.player.isUsingItem() && left) return;

        long now = System.nanoTime();
        if (now < nextAt) return;

        if (left) {
            Entity target = null;
            if (mc.crosshairTarget != null && mc.crosshairTarget.getType() == HitResult.Type.ENTITY) {
                target = ((EntityHitResult) mc.crosshairTarget).getEntity();
            }
            if (onlyMobs.get() && !isMob(target)) return;
            if (cooldown.get() && target != null && mc.player.getAttackCooldownProgress(0.5f) < 0.92f) return;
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
        if (e instanceof PlayerEntity) return includePlayers.get();
        return e instanceof MobEntity || e instanceof Monster;
    }

    private void schedule(long now) {
        double lo = Math.min(delayMin.get(), delayMax.get()), hi = Math.max(delayMin.get(), delayMax.get());
        double ms = lo + rnd.nextDouble() * (hi - lo);
        nextAt = now + (long) (ms * 1_000_000.0);
    }

    /** Если миксин-аксессор недоступен: бьём цель напрямую. */
    private void fallback(boolean left) {
        if (left) {
            if (mc.crosshairTarget instanceof EntityHitResult ehr) {
                mc.interactionManager.attackEntity(mc.player, ehr.getEntity());
                mc.player.swingHand(Hand.MAIN_HAND);
            }
        } else {
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            mc.player.swingHand(Hand.MAIN_HAND);
        }
    }
}
