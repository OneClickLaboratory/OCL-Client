package dev.ocl.client.module.misc;

import dev.ocl.client.mixin.extra.HandledScreenAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.inventory.CraftingResultInventory;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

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
    public void process(HandledScreen<?> hs) {
        if (!isEnabled() || mc.player == null || mc.interactionManager == null
                || hs instanceof CreativeInventoryScreen) {
            reset();
            return;
        }
        long w = mc.getWindow().getHandle();
        boolean shift = InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_LEFT_SHIFT) || InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_RIGHT_SHIFT);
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
        if (first && !hover) { done.add(slot.id); return; }
        if (done.contains(slot.id)) return;
        if (!slot.hasStack() || !hs.getScreenHandler().getCursorStack().isEmpty()) return;
        if (slot.inventory instanceof CraftingResultInventory) { done.add(slot.id); return; }

        long now = System.currentTimeMillis();
        if (now - lastMove < delay.getInt()) return;
        lastMove = now;
        done.add(slot.id);
        mc.interactionManager.clickSlot(hs.getScreenHandler().syncId, slot.id, 0, SlotActionType.QUICK_MOVE, mc.player);
    }
}
