package dev.ocl.client.module.misc;

import dev.ocl.client.util.Compat;

import dev.ocl.client.mixin.extra.HandledScreenAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.GLFW;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;

/**
 * Item Scroller: зажми Shift + ЛКМ (или ПКМ) и води мышью по слотам — каждый предмет под курсором
 * сразу переносится между инвентарём и контейнером, кликать по каждому не нужно.
 */
public class ItemScrollerModule extends Module {
    public static ItemScrollerModule INSTANCE;

    private final ModeSetting mode = add(new ModeSetting("Режим", "Shift + ЛКМ/ПКМ", "Shift + ЛКМ/ПКМ", "Shift (наведение)"));
    private final NumberSetting delay = add(new NumberSetting("Задержка между кликами (мс)", 20, 0, 250, 5));

    private final Set<Integer> done = new HashSet<>();
    private boolean wasHeld;
    private long lastMove;

    public ItemScrollerModule() {
        super("ItemScroller", "Shift + зажатая ЛКМ/ПКМ и проведение по слотам быстро переносит предметы", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override public void onDisable() { reset(); }

    public void reset() { done.clear(); wasHeld = false; }

    /** Вызывается каждый кадр, пока открыт экран с инвентарём (см. OCLClient). */
    public void process(AbstractContainerScreen<?> hs) {
        if (!isEnabled() || mc.player == null || mc.gameMode == null
                || hs instanceof CreativeModeInventoryScreen) {
            reset();
            return;
        }
        long w = mc.getWindow().handle();
        boolean shift = Compat.shiftDown();
        boolean button = GLFW.glfwGetMouseButton(w, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetMouseButton(w, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        boolean hover = mode.is("Shift (наведение)");
        if (!(shift && (hover || button))) { reset(); return; }

        Slot slot;
        try {
            slot = ((HandledScreenAccessor) hs).ocl$getFocusedSlot();
        } catch (ClassCastException e) {
            return; // аксессор не применился
        }
        boolean first = !wasHeld;
        wasHeld = true;
        if (slot == null) return;
        // первый слот при нажатии кнопки уже перенёс сам Minecraft (Shift + клик)
        if (first && !hover) { done.add(slot.index); return; }
        if (done.contains(slot.index)) return;
        if (!slot.hasItem() || !hs.getMenu().getCarried().isEmpty()) return;
        if (slot.container instanceof ResultContainer) { done.add(slot.index); return; }

        long now = System.currentTimeMillis();
        if (now - lastMove < delay.getInt()) return;
        lastMove = now;
        done.add(slot.index);
        mc.gameMode.handleInventoryMouseClick(hs.getMenu().containerId, slot.index, 0, ClickType.QUICK_MOVE, mc.player);
    }
}
