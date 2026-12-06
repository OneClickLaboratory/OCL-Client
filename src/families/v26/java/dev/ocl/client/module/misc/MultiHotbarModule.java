package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.world.inventory.ClickType;
import dev.ocl.client.util.GLFW;

/**
 * Несколько хотбаров: страницы лежат в строках инвентаря (строка 1, 2, 3), хотбар — страница 1.
 * Переключение меняет местами хотбар и нужную строку (SWAP-кликами, как Shift-колёсико у других модов),
 * работает в выживании и креативе, экран инвентаря открывать не нужно.
 */
public class MultiHotbarModule extends Module {
    public static MultiHotbarModule INSTANCE;

    private final NumberSetting pages = add(new NumberSetting("Количество хотбаров", 3, 2, 4, 1));
    private final KeybindSetting next = add(new KeybindSetting("Следующий хотбар", GLFW.GLFW_KEY_PAGE_DOWN));
    private final KeybindSetting prev = add(new KeybindSetting("Предыдущий хотбар", GLFW.GLFW_KEY_PAGE_UP));
    private final KeybindSetting[] direct = new KeybindSetting[4];

    /** loc[страница] — где она сейчас лежит физически: 0 — в хотбаре, 1..3 — строка инвентаря. */
    private final int[] loc = {0, 1, 2, 3};
    private int current;
    private Object lastPlayer;

    public MultiHotbarModule() {
        super("Несколько хотбаров", "Несколько хотбаров (строки инвентаря как страницы), смена по клавишам", Category.UTIL);
        INSTANCE = this;
        for (int i = 0; i < 4; i++) direct[i] = add(new KeybindSetting("Хотбар " + (i + 1), KeybindSetting.NONE));
        setEnabled(true);
    }

    public int current() { return current; }
    public int pageCount() { return pages.getInt(); }

    @Override
    public void onTick() {
        if (mc.player == null || mc.gameMode == null) return;
        if (lastPlayer != mc.player) {
            lastPlayer = mc.player;
            for (int i = 0; i < 4; i++) loc[i] = i;
            current = 0;
        }
        long win = mc.getWindow().handle();
        boolean free = Mc26.screen() == null;
        int n = pages.getInt();
        if (next.consumePress(win, free)) switchTo((current + 1) % n);
        if (prev.consumePress(win, free)) switchTo((current + n - 1) % n);
        for (int i = 0; i < 4; i++) {
            if (direct[i].consumePress(win, free) && i < n) switchTo(i);
        }
    }

    public void switchTo(int page) {
        if (page == current || page < 0 || page >= pages.getInt()) return;
        int row = loc[page];
        if (row > 0) {
            int syncId = mc.player.inventoryMenu.containerId;
            for (int i = 0; i < 9; i++) {
                int invSlot = 9 + (row - 1) * 9 + i;
                mc.gameMode.handleInventoryMouseClick(syncId, invSlot, i, ClickType.SWAP, mc.player);
            }
            loc[current] = row;
            loc[page] = 0;
        }
        current = page;
        Toasts.push("Хотбар " + (page + 1) + " / " + pages.getInt());
    }
}
