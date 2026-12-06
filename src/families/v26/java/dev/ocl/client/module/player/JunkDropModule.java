package dev.ocl.client.module.player;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.ItemPickerScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ItemClass;
import dev.ocl.client.util.ItemLists;
import dev.ocl.client.util.Toasts;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Выброс мусора по клавише: все предметы из списка мусора выбрасываются из инвентаря (стаками, с небольшой паузой).
 * Список настраивается кнопкой «Настроить мусор…» — клик по предмету добавляет/убирает его.
 */
public class JunkDropModule extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Клавиша выброса мусора", KeybindSetting.NONE));
    private final BoolSetting hotbar = add(new BoolSetting("Выбрасывать и из хотбара", false));
    private final BoolSetting keepEnchanted = add(new BoolSetting("Не трогать зачарованное", true));
    private final BoolSetting needInventory = add(new BoolSetting("Только при открытом инвентаре", false));
    private final NumberSetting delay = add(new NumberSetting("Пауза между выбросами (мс)", 60, 0, 500, 10));

    private record Job(int syncId, int slot) {}
    private final Deque<Job> queue = new ArrayDeque<>();
    private long last;
    private int total;

    public JunkDropModule() {
        super("Мусор", "Выбрасывает весь мусор из инвентаря по клавише; список мусора настраивается", Category.PLAYER);
        add(new ButtonSetting("Настроить мусор…", () ->
                Mc26.setScreen(new ItemPickerScreen(Mc26.screen(), "Мусор: выбери предметы", ItemLists.junk(), ItemLists::resetJunk))));
        add(new ButtonSetting("Сбросить на стандартный", ItemLists::resetJunk));
    }

    @Override public void onDisable() { queue.clear(); }

    @Override
    public void onTick() {
        if (mc.player == null || mc.gameMode == null) { queue.clear(); return; }
        boolean screenOk = Mc26.screen() == null ? !needInventory.get()
                : Mc26.screen() instanceof AbstractContainerScreen<?> && !(Mc26.screen() instanceof CreativeModeInventoryScreen);
        if (key.consumePress(mc.getWindow().handle(), screenOk)) start();
        process();
    }

    private boolean isJunk(ItemStack s) {
        if (s.isEmpty() || !ItemLists.junk().contains(ItemClass.id(s))) return false;
        return !(keepEnchanted.get() && ItemClass.isEnchanted(s));
    }

    private void start() {
        if (!queue.isEmpty()) return;
        AbstractContainerMenu h = mc.player.containerMenu;
        for (Slot s : h.slots) {
            if (s.container != mc.player.getInventory()) continue;
            int idx = s.getContainerSlot();
            boolean main = idx >= 9 && idx <= 35;
            boolean bar = idx >= 0 && idx <= 8;
            if (!(main || (bar && hotbar.get()))) continue;
            if (isJunk(s.getItem())) queue.add(new Job(h.containerId, s.index));
        }
        total = queue.size();
        if (total == 0) Toasts.push("Мусор: в инвентаре нечего выбрасывать");
    }

    private void process() {
        if (queue.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - last < delay.getInt()) return;
        Job j = queue.poll();
        AbstractContainerMenu h = mc.player.containerMenu;
        if (j.syncId != h.containerId) { queue.clear(); return; } // окно сменилось
        last = now;
        if (j.slot >= h.slots.size() || !isJunk(h.getSlot(j.slot).getItem())) return;
        DropGuardModule.bypass = true;
        try {
            mc.gameMode.handleInventoryMouseClick(h.containerId, j.slot, 1, ClickType.THROW, mc.player);
        } finally {
            DropGuardModule.bypass = false;
        }
        if (queue.isEmpty()) Toasts.push("Мусор выброшен (стаков: " + total + ")");
    }
}
