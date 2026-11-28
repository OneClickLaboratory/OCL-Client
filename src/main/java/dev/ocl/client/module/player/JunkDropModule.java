package dev.ocl.client.module.player;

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
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

import java.util.ArrayDeque;
import java.util.Deque;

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
                mc.setScreen(new ItemPickerScreen(mc.currentScreen, "Мусор: выбери предметы", ItemLists.junk(), ItemLists::resetJunk))));
        add(new ButtonSetting("Сбросить на стандартный", ItemLists::resetJunk));
    }

    @Override public void onDisable() { queue.clear(); }

    @Override
    public void onTick() {
        if (mc.player == null || mc.interactionManager == null) { queue.clear(); return; }
        boolean screenOk = mc.currentScreen == null ? !needInventory.get()
                : mc.currentScreen instanceof HandledScreen<?> && !(mc.currentScreen instanceof CreativeInventoryScreen);
        if (key.consumePress(mc.getWindow().getHandle(), screenOk)) start();
        process();
    }

    private boolean isJunk(ItemStack s) {
        if (s.isEmpty() || !ItemLists.junk().contains(ItemClass.id(s))) return false;
        return !(keepEnchanted.get() && ItemClass.isEnchanted(s));
    }

    private void start() {
        if (!queue.isEmpty()) return;
        ScreenHandler h = mc.player.currentScreenHandler;
        for (Slot s : h.slots) {
            if (s.inventory != mc.player.getInventory()) continue;
            int idx = s.getIndex();
            boolean main = idx >= 9 && idx <= 35;
            boolean bar = idx >= 0 && idx <= 8;
            if (!(main || (bar && hotbar.get()))) continue;
            if (isJunk(s.getStack())) queue.add(new Job(h.syncId, s.id));
        }
        total = queue.size();
        if (total == 0) Toasts.push("Мусор: в инвентаре нечего выбрасывать");
    }

    private void process() {
        if (queue.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - last < delay.getInt()) return;
        Job j = queue.poll();
        ScreenHandler h = mc.player.currentScreenHandler;
        if (j.syncId != h.syncId) { queue.clear(); return; } // окно сменилось
        last = now;
        if (j.slot >= h.slots.size() || !isJunk(h.getSlot(j.slot).getStack())) return;
        DropGuardModule.bypass = true;
        try {
            mc.interactionManager.clickSlot(h.syncId, j.slot, 1, SlotActionType.THROW, mc.player);
        } finally {
            DropGuardModule.bypass = false;
        }
        if (queue.isEmpty()) Toasts.push("Мусор выброшен (стаков: " + total + ")");
    }
}
