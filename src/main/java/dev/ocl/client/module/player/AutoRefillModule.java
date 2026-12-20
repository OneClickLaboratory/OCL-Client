package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;

/**
 * Auto Refill: когда стак в выбранном слоте хотбара заканчивается, автоматически
 * перекладывает в этот слот такой же предмет из инвентаря — можно продолжать
 * строить, не открывая инвентарь вручную.
 */
public class AutoRefillModule extends Module {
    public static AutoRefillModule INSTANCE;

    private static final int HOTBAR_SIZE = 9;
    private static final int MAIN_START = 9;
    private static final int MAIN_END = 36;
    /** Индекс слота хотбара (0–8) в меню игрока — 36 + индекс. */
    private static final int HOTBAR_MENU_START = 36;

    private final NumberSetting cooldownSetting = add(new NumberSetting("Задержка между пополнениями (тики)", 0, 0, 20, 1));
    private final BoolSetting searchHotbar = add(new BoolSetting("Искать в других слотах хотбара", true));

    /** Последний предмет, который был в каждом слоте хотбара (копия в 1 шт.). */
    private final ItemStack[] lastItems = new ItemStack[HOTBAR_SIZE];
    private int cooldown;
    private Object lastPlayer;

    public AutoRefillModule() {
        super("Auto Refill", "Автоматически пополняет выбранный слот хотбара таким же предметом из инвентаря, когда стак заканчивается", Category.PLAYER);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    private void reset() {
        for (int i = 0; i < HOTBAR_SIZE; i++) lastItems[i] = null;
        cooldown = 0;
        lastPlayer = null;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) return;
        if (lastPlayer != mc.player) {
            reset();
            lastPlayer = mc.player;
        }
        if (cooldown > 0) cooldown--;

        PlayerInventory inv = mc.player.getInventory();
        boolean uiOpen = mc.currentScreen != null
                || mc.player.currentScreenHandler != mc.player.playerScreenHandler;

        // Запоминаем предмет в каждом слоте хотбара. Пока открыт экран/контейнер,
        // пустые слоты забываем: игрок мог сам переложить или выбросить предмет.
        for (int i = 0; i < HOTBAR_SIZE; i++) {
            ItemStack stack = inv.getStack(i);
            if (!stack.isEmpty()) {
                ItemStack last = lastItems[i];
                if (last == null || !ItemStack.areItemsAndComponentsEqual(last, stack)) {
                    lastItems[i] = stack.copyWithCount(1);
                }
            } else if (uiOpen) {
                lastItems[i] = null;
            }
        }

        if (uiOpen) return;
        if (!mc.player.playerScreenHandler.getCursorStack().isEmpty()) return;

        int selected = inv.selectedSlot;
        if (!inv.getStack(selected).isEmpty()) return;

        ItemStack wanted = lastItems[selected];
        if (wanted == null || wanted.isEmpty() || wanted.getMaxCount() <= 1) return;
        if (cooldown > 0) return;

        int source = findSource(inv, wanted, selected);
        if (source < 0) return;

        int syncId = mc.player.playerScreenHandler.syncId;
        int menuSlot = source < HOTBAR_SIZE ? HOTBAR_MENU_START + source : source;
        mc.interactionManager.clickSlot(syncId, menuSlot, selected, SlotActionType.SWAP, mc.player);

        if (source < HOTBAR_SIZE) lastItems[source] = null;
        lastItems[selected] = null;
        cooldown = cooldownSetting.getInt();
    }

    /** Ищет в инвентаре такой же предмет; предпочитает основной инвентарь и самый большой стак. */
    private int findSource(PlayerInventory inv, ItemStack wanted, int selected) {
        int best = findBest(inv, wanted, MAIN_START, MAIN_END, -1);
        if (best >= 0 || !searchHotbar.get()) return best;
        return findBest(inv, wanted, 0, HOTBAR_SIZE, selected);
    }

    private int findBest(PlayerInventory inv, ItemStack wanted, int from, int to, int skip) {
        int best = -1;
        int bestCount = 0;
        for (int i = from; i < to; i++) {
            if (i == skip) continue;
            ItemStack stack = inv.getStack(i);
            if (stack.isEmpty() || !ItemStack.areItemsAndComponentsEqual(wanted, stack)) continue;
            int count = stack.getCount();
            if (count > bestCount) {
                best = i;
                bestCount = count;
            }
        }
        return best;
    }
}
