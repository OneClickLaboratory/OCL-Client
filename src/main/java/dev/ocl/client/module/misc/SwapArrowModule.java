package dev.ocl.client.module.misc;

import dev.ocl.client.gui.BindWheelScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.slot.SlotActionType;

import java.util.ArrayList;
import java.util.List;

/**
 * SwapArrow: по клавише открывает радиальное колесо со стрелами из инвентаря.
 * Выбранная стрела меняется местами с первым слотом основного инвентаря (слот 9).
 */
public class SwapArrowModule extends Module {
    public static SwapArrowModule INSTANCE;

    private static final int INV_SLOTS = 36;
    private static final int HOTBAR_SIZE = 9;
    private static final int INVENTORY_FIRST = 9;

    private final KeybindSetting key = add(new KeybindSetting("Клавиша: SwapArrow", KeybindSetting.NONE));

    private static final class Choice {
        final ItemStack proto;
        int slot;
        int count;

        Choice(ItemStack stack, int slot) {
            this.proto = stack.copyWithCount(1);
            this.slot = slot;
            this.count = stack.getCount();
        }

        boolean same(ItemStack other) {
            return !other.isEmpty() && ItemStack.areItemsAndComponentsEqual(proto, other);
        }
    }

    public SwapArrowModule() {
        super("SwapArrow", "Радиальное меню стрел: выбранная стрела перекидывается в первый слот инвентаря", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) return;
        long win = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;
        if (key.consumePress(win, free) && System.currentTimeMillis() - BindWheelScreen.lastClosed > 250) openWheel();
    }

    private void openWheel() {
        if (mc.player == null || mc.interactionManager == null) return;
        PlayerInventory inv = mc.player.getInventory();
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < INV_SLOTS; i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isEmpty() || !stack.isIn(ItemTags.ARROWS)) continue;
            Choice found = null;
            for (Choice c : choices) {
                if (c.same(stack)) { found = c; break; }
            }
            if (found != null) found.count += stack.getCount();
            else choices.add(new Choice(stack, i));
        }
        if (choices.isEmpty()) {
            Toasts.push("SwapArrow: в инвентаре нет стрел");
            return;
        }

        List<BindWheelScreen.Entry> entries = new ArrayList<>(choices.size());
        for (Choice c : choices) {
            ItemStack icon = c.proto.copy();
            icon.setCount(Math.min(c.count, icon.getMaxCount()));
            String label = c.proto.getName().getString();
            entries.add(new BindWheelScreen.Entry(label, icon, () -> select(c, label)));
        }
        mc.setScreen(BindWheelScreen.custom(entries, key, "Выбери стрелу"));
    }

    private void select(Choice choice, String label) {
        if (mc.player == null || mc.interactionManager == null) return;
        PlayerInventory inv = mc.player.getInventory();
        if (choice.same(inv.getStack(INVENTORY_FIRST))) {
            Toasts.push("SwapArrow: " + label + " уже в первом слоте инвентаря");
            return;
        }
        int source = choice.slot;
        if (source < 0 || source >= INV_SLOTS || !choice.same(inv.getStack(source))) {
            source = -1;
            for (int i = 0; i < INV_SLOTS; i++) {
                if (choice.same(inv.getStack(i))) { source = i; break; }
            }
        }
        if (source < 0) {
            Toasts.push("SwapArrow: " + label + " больше нет в инвентаре");
            return;
        }
        if (mc.player.currentScreenHandler != mc.player.playerScreenHandler
                || !mc.player.playerScreenHandler.getCursorStack().isEmpty()) {
            Toasts.push("SwapArrow: закрой экран и попробуй снова");
            return;
        }
        int fromSlot = source < HOTBAR_SIZE ? 36 + source : source;
        int toSlot = INVENTORY_FIRST;
        boolean targetHasItem = !inv.getStack(INVENTORY_FIRST).isEmpty();
        int syncId = mc.player.playerScreenHandler.syncId;
        mc.interactionManager.clickSlot(syncId, fromSlot, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(syncId, toSlot, 0, SlotActionType.PICKUP, mc.player);
        if (targetHasItem) mc.interactionManager.clickSlot(syncId, fromSlot, 0, SlotActionType.PICKUP, mc.player);
        Toasts.push("SwapArrow: " + label + " → 1-й слот инвентаря");
    }
}
