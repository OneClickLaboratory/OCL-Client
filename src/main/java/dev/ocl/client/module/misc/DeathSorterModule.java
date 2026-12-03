package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;

/**
 * Death Sorter: запоминает, где что лежало перед смертью, а когда ты вернулся за вещами —
 * подобранные предметы сами переезжают в свои прежние слоты (хотбар, инвентарь, левая рука).
 */
public class DeathSorterModule extends Module {
    public static DeathSorterModule INSTANCE;

    /** Индексы инвентаря игрока: 0–8 хотбар, 9–35 основной, 40 — левая рука. Броня не трогается. */
    private static final int[] INDEXES = buildIndexes();

    private final NumberSetting duration = add(new NumberSetting("Работать после возрождения (сек)", 180, 20, 600, 10));
    private final NumberSetting delay = add(new NumberSetting("Пауза между перестановками (тики)", 2, 1, 10, 1));
    private final BoolSetting offhand = add(new BoolSetting("Возвращать и левую руку", true));
    private final BoolSetting toast = add(new BoolSetting("Уведомление при начале", true));

    private Item[] lastSnapshot;
    private Item[] pending;
    private boolean wasDead;
    private long until;
    private int cooldown;
    private int moved;

    public DeathSorterModule() {
        super("Death Sorter", "После смерти подобранные вещи сами встают в те слоты, где лежали до смерти", Category.PLAYER);
        INSTANCE = this;
    }

    private static int[] buildIndexes() {
        int[] r = new int[37];
        for (int i = 0; i < 36; i++) r[i] = i;
        r[36] = 40;
        return r;
    }

    @Override
    public void onDisable() {
        pending = null;
        lastSnapshot = null;
        wasDead = false;
    }

    private Item[] capture() {
        PlayerInventory inv = mc.player.getInventory();
        Item[] r = new Item[41];
        for (int idx : INDEXES) {
            ItemStack s = inv.getStack(idx);
            r[idx] = s.isEmpty() ? null : s.getItem();
        }
        return r;
    }

    private static boolean hasItems(Item[] a) {
        if (a == null) return false;
        for (Item i : a) if (i != null) return true;
        return false;
    }

    /** Номер слота в PlayerScreenHandler для индекса инвентаря. */
    private static int handlerSlot(int idx) {
        if (idx < 9) return 36 + idx;
        if (idx < 36) return idx;
        return 45; // левая рука
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) {
            pending = null;
            lastSnapshot = null;
            wasDead = false;
            return;
        }
        boolean dead = mc.player.getHealth() <= 0f || mc.currentScreen instanceof DeathScreen;
        if (dead) {
            if (!wasDead) {
                wasDead = true;
                // если ещё ждём вещи с прошлой смерти — прошлая раскладка остаётся главной
                if (pending == null && hasItems(lastSnapshot)) pending = lastSnapshot;
            }
            return;
        }
        if (wasDead) {
            wasDead = false;
            if (pending != null) {
                until = System.currentTimeMillis() + duration.getInt() * 1000L;
                moved = 0;
                if (toast.get()) Toasts.push("Death Sorter: вещи встанут на свои места");
            }
        }
        if (pending != null && System.currentTimeMillis() > until) pending = null;
        if (pending == null) {
            lastSnapshot = capture();
            return;
        }
        if (--cooldown > 0) return;
        cooldown = delay.getInt();
        step();
    }

    private void step() {
        if (mc.currentScreen != null || mc.interactionManager == null) return;
        if (!mc.player.currentScreenHandler.getCursorStack().isEmpty()) return;
        Item[] cur = capture();
        for (int i : INDEXES) {
            if (i == 40 && !offhand.get()) continue;
            Item it = cur[i];
            if (it == null || pending[i] == it) continue;
            for (int d : INDEXES) {
                if (d == 40 && !offhand.get()) continue;
                if (pending[d] == it && cur[d] != it) {
                    swap(i, d, cur[d] != null);
                    moved++;
                    return;
                }
            }
        }
    }

    /** Меняет два слота местами тремя кликами (взять, положить, вернуть то, что лежало). */
    private void swap(int a, int b, boolean targetHasItem) {
        int sync = mc.player.playerScreenHandler.syncId;
        int sa = handlerSlot(a), sb = handlerSlot(b);
        mc.interactionManager.clickSlot(sync, sa, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(sync, sb, 0, SlotActionType.PICKUP, mc.player);
        if (targetHasItem) mc.interactionManager.clickSlot(sync, sa, 0, SlotActionType.PICKUP, mc.player);
    }
}
