package dev.ocl.client.module.player;

import dev.ocl.client.gui.DropAmountScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Выброс по количеству: короткое нажатие клавиши выброса работает как обычно, а если её <b>удерживать</b>,
 * открывается окно «Сколько выбросить?» — с пресетами (всё / половина / стак / полстака) и кнопками + и −.
 * Количество считается по всему инвентарю (хотбар, основной инвентарь и левая рука), а не по стаку в руке.
 */
public class DropAmountModule extends Module {
    public static DropAmountModule INSTANCE;

    private final NumberSetting holdMs = add(new NumberSetting("Удержание для окна (мс)", 350, 150, 1500, 50));
    private final BoolSetting offhand = add(new BoolSetting("Считать левую руку", true));
    private final NumberSetting perTick = add(new NumberSetting("Действий за тик (скорость выброса)", 6, 1, 20, 1));

    private record Action(int syncId, int slot, int button, SlotActionType type) {}

    private final Deque<Action> queue = new ArrayDeque<>();
    private boolean pending, entire;
    private long pressedAt;

    public DropAmountModule() {
        super("Выброс по количеству", "Удерживай клавишу выброса — появится окно: сколько выбросить, пресеты (всё, половина, стак, полстака) и + / −", Category.PLAYER);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override
    public void onDisable() {
        queue.clear();
        pending = false;
    }

    // ------------------------------------------------------------------ клавиша

    /** Идёт в начале тика — раньше, чем игра обработает клавиши. Нажатия клавиши выброса забираем себе. */
    @Override
    public void onPreTick() {
        if (mc.player == null || mc.options == null) { pending = false; queue.clear(); return; }
        runQueue();
        if (mc.currentScreen != null) { pending = false; return; }

        KeyBinding key = mc.options.dropKey;
        ItemStack held = mc.player.getMainHandStack();
        if (held.isEmpty() || mc.player.isSpectator()) { pending = false; return; }

        boolean got = false;
        while (key.wasPressed()) got = true;
        long now = System.currentTimeMillis();
        if (got && !pending) {
            pending = true;
            pressedAt = now;
            entire = Compat.ctrlDown();
        }
        if (!pending) return;

        if (key.isPressed()) {
            if (now - pressedAt >= holdMs.getInt()) {
                pending = false;
                mc.setScreen(new DropAmountScreen(held.copy(), countAll(held), maxPerSlot(held)));
            }
        } else {
            // отпустил раньше — обычный выброс (одного предмета или всего стака, если был Ctrl)
            pending = false;
            if (mc.player.dropSelectedItem(entire)) mc.player.swingHand(Hand.MAIN_HAND);
        }
    }

    private static int maxPerSlot(ItemStack s) { return Math.max(1, s.getMaxCount()); }

    // ------------------------------------------------------------------ подсчёт

    private static boolean same(ItemStack a, ItemStack ref) {
        return !a.isEmpty() && ItemStack.areItemsAndComponentsEqual(a, ref);
    }

    /** Сколько таких предметов во всём инвентаре: хотбар + основной инвентарь (+ левая рука). Броня не считается. */
    public int countAll(ItemStack ref) {
        if (mc.player == null || ref.isEmpty()) return 0;
        PlayerInventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (same(s, ref)) n += s.getCount();
        }
        if (offhand.get()) {
            ItemStack o = mc.player.getOffHandStack();
            if (same(o, ref)) n += o.getCount();
        }
        return n;
    }

    // ------------------------------------------------------------------ выброс

    /** Ставит в очередь выброс amount штук такого предмета из всего инвентаря. */
    public void drop(ItemStack ref, int amount) {
        if (mc.player == null || mc.interactionManager == null || amount <= 0) return;
        ScreenHandler h = mc.player.playerScreenHandler;
        PlayerInventory inv = mc.player.getInventory();

        // порядок: стак в руке → остальной хотбар → основной инвентарь → левая рука
        List<Slot> order = new ArrayList<>();
        Slot selected = null;
        for (Slot s : h.slots) {
            if (s.inventory != inv) continue;
            int idx = s.getIndex();
            boolean inMain = idx >= 0 && idx < 36;
            boolean isOff = idx == 40;
            if (!(inMain || (isOff && offhand.get()))) continue;
            if (!same(s.getStack(), ref)) continue;
            if (idx == inv.selectedSlot) selected = s; else order.add(s);
        }
        order.sort((a, b) -> Integer.compare(rank(a.getIndex()), rank(b.getIndex())));
        if (selected != null) order.add(0, selected);

        int left = amount;
        int total = 0;
        queue.clear();
        for (Slot s : order) {
            if (left <= 0) break;
            int have = s.getStack().getCount();
            int take = Math.min(left, have);
            if (take == have) {
                queue.add(new Action(h.syncId, s.id, 1, SlotActionType.THROW)); // стак целиком
            } else {
                for (int i = 0; i < take; i++) queue.add(new Action(h.syncId, s.id, 0, SlotActionType.THROW)); // по одному
            }
            left -= take;
            total += take;
        }
        if (total == 0) { Toasts.push("Выброс: нечего выбрасывать"); return; }
        Toasts.push("Выбрасываю: " + total + " × " + ref.getName().getString());
    }

    /** Хотбар → основной инвентарь → левая рука. */
    private static int rank(int idx) {
        if (idx >= 0 && idx <= 8) return idx;
        if (idx >= 9 && idx <= 35) return 100 + idx;
        return 1000;
    }

    private void runQueue() {
        if (queue.isEmpty()) return;
        ScreenHandler h = mc.player.playerScreenHandler;
        int budget = perTick.getInt();
        DropGuardModule.bypass = true; // число уже подтверждено в окне — защита выброса не нужна
        try {
            while (budget-- > 0 && !queue.isEmpty()) {
                Action a = queue.poll();
                if (a.syncId != h.syncId || mc.player.currentScreenHandler != h) { queue.clear(); return; } // открылось другое окно
                mc.interactionManager.clickSlot(a.syncId, a.slot, a.button, a.type, mc.player);
            }
        } finally {
            DropGuardModule.bypass = false;
        }
    }
}
