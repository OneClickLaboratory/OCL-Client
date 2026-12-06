package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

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
        Inventory inv = mc.player.getInventory();
        Item[] r = new Item[41];
        for (int idx : INDEXES) {
            ItemStack s = inv.getItem(idx);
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
        if (mc.player == null || mc.level == null) {
            pending = null;
            lastSnapshot = null;
            wasDead = false;
            return;
        }
        boolean dead = mc.player.getHealth() <= 0f || Mc26.screen() instanceof DeathScreen;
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
        if (Mc26.screen() != null || mc.gameMode == null) return;
        if (!mc.player.containerMenu.getCarried().isEmpty()) return;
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
        int sync = mc.player.inventoryMenu.containerId;
        int sa = handlerSlot(a), sb = handlerSlot(b);
        mc.gameMode.handleInventoryMouseClick(sync, sa, 0, ClickType.PICKUP, mc.player);
        mc.gameMode.handleInventoryMouseClick(sync, sb, 0, ClickType.PICKUP, mc.player);
        if (targetHasItem) mc.gameMode.handleInventoryMouseClick(sync, sa, 0, ClickType.PICKUP, mc.player);
    }
}
