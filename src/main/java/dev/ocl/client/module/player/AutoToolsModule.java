package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.util.ItemClass;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;

/**
 * Auto Tools: при начале копания блока автоматически выбирает в хотбаре
 * самый быстрый подходящий инструмент. Мечи, булавы и копья не выбираются;
 * если такой предмет уже в руке, слот не меняется.
 */
public class AutoToolsModule extends Module {
    public static AutoToolsModule INSTANCE;

    private static final float SPEED_EPSILON = 1.0E-4F;

    public AutoToolsModule() {
        super("Auto Tools", "Автоматически берёт в руку лучший инструмент для блока (без мечей, булав и копий)", Category.PLAYER);
        INSTANCE = this;
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!world.isClient() || !isEnabled()) return ActionResult.PASS;
            if (player != mc.player || hand != Hand.MAIN_HAND) return ActionResult.PASS;
            if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null) return ActionResult.PASS;
            if (mc.player.isCreative() || mc.player.isSpectator()) return ActionResult.PASS;
            selectBestTool(world.getBlockState(pos));
            return ActionResult.PASS;
        });
    }

    private void selectBestTool(BlockState state) {
        PlayerInventory inv = mc.player.getInventory();
        int selected = inv.selectedSlot;
        ItemStack current = inv.getStack(selected);
        if (isExcludedWeapon(current)) return;
        float bestSpeed = current.getMiningSpeedMultiplier(state);
        int bestSlot = -1;

        for (int i = 0; i < 9; i++) {
            if (i == selected) continue;
            ItemStack stack = inv.getStack(i);
            if (!isAllowedTool(stack)) continue;
            float speed = stack.getMiningSpeedMultiplier(state);
            if (speed > bestSpeed + SPEED_EPSILON) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }

        if (bestSlot < 0) return;
        inv.selectedSlot = bestSlot;
        if (mc.getNetworkHandler() != null) {
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(bestSlot));
        }
    }

    /** Мечи, булавы и копья: Auto Tools с ними не работает. */
    private static boolean isExcludedWeapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        String path = ItemClass.path(stack);
        return path.equals("sword") || path.endsWith("_sword")
                || path.equals("mace") || path.endsWith("_mace")
                || path.equals("spear") || path.endsWith("_spear");
    }

    /** Инструменты для копания; мечи, булавы, копья и прочие предметы не подходят. */
    private static boolean isAllowedTool(ItemStack stack) {
        if (stack.isEmpty() || isExcludedWeapon(stack)) return false;
        return stack.isOf(Items.SHEARS) || ItemClass.isPickaxe(stack) || ItemClass.isAxe(stack) || ItemClass.isShovelOrHoe(stack);
    }
}
