package dev.ocl.client.module.movement;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.NumberSetting;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.ActionResult;

/**
 * Wind Hop: если игрок бросает заряд ветра себе под ноги, персонаж прыгает
 * одновременно с броском. Работает только когда игрок стоит на земле.
 */
public class WindHopModule extends Module {
    /** Минимальный наклон взгляда вниз: 90° — строго вниз, 75° — почти под себя. */
    private final NumberSetting minPitch = add(new NumberSetting("Мин. угол взгляда вниз (°)", 75, 30, 90, 1));

    /** Прыжок выполняется на следующем клиентском тике, сразу после броска. */
    private boolean jumpPending;

    public WindHopModule() {
        super("Wind Hop", "Прыгает одновременно с броском заряда ветра себе под ноги", Category.MOVEMENT);
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!world.isClient() || !isEnabled()) return ActionResult.PASS;
            if (mc.player == null || player != mc.player || mc.interactionManager == null) return ActionResult.PASS;
            if (mc.currentScreen != null || player.isSpectator()) return ActionResult.PASS;

            ItemStack stack = player.getStackInHand(hand);
            if (!stack.isOf(Items.WIND_CHARGE)) return ActionResult.PASS;
            if (player.getPitch() < minPitch.get()) return ActionResult.PASS;
            if (!player.isOnGround() || player.hasVehicle()
                    || player.isTouchingWater() || player.isInLava()) return ActionResult.PASS;

            // Событие вызывается синхронно внутри interactItem, до отправки пакета
            // использования предмета: сначала уходит бросок заряда ветра, а прыжок
            // выполняется на следующем тике в onPreTick.
            jumpPending = true;
            return ActionResult.PASS;
        });
    }

    @Override
    public void onPreTick() {
        if (!jumpPending) return;
        jumpPending = false;
        if (mc.player == null || mc.world == null) return;
        if (!mc.player.isOnGround() || mc.player.hasVehicle()
                || mc.player.isTouchingWater() || mc.player.isInLava()) return;
        mc.player.jump();
    }

    @Override
    public void onDisable() {
        jumpPending = false;
    }
}
