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

/** Item Scroller: при зажатом Shift предметы под курсором быстро перекидываются между инвентарём и контейнером. */
public class ItemScrollerModule extends Module {
    private final ModeSetting mode = add(new ModeSetting("Режим", "Shift + ЛКМ", "Shift + ЛКМ", "Shift (наведение)"));
    private final NumberSetting delay = add(new NumberSetting("Задержка между кликами (мс)", 30, 0, 250, 5));

    private final Set<Integer> done = new HashSet<>();
    private boolean wasHeld;
    private long lastMove;

    public ItemScrollerModule() {
        super("ItemScroller", "Shift + проведение мыши быстро переносит предметы между инвентарём и контейнером", Category.UTIL);
    }

    @Override public void onDisable() { done.clear(); wasHeld = false; }

    @Override
    public void onFrame() {
        if (!(mc.currentScreen instanceof HandledScreen<?> hs) || mc.currentScreen instanceof CreativeInventoryScreen
                || mc.player == null || mc.interactionManager == null) {
            done.clear();
            wasHeld = false;
            return;
        }
        long w = mc.getWindow().getHandle();
        boolean shift = InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_LEFT_SHIFT) || InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_RIGHT_SHIFT);
        boolean lmb = GLFW.glfwGetMouseButton(w, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean hover = mode.is("Shift (наведение)");
        boolean held = shift && (hover || lmb);
        if (!held) { done.clear(); wasHeld = false; return; }

        Slot slot;
        try {
            slot = ((HandledScreenAccessor) hs).ocl$getFocusedSlot();
        } catch (ClassCastException e) {
            return; // миксин-аксессор не применился
        }
        boolean first = !wasHeld;
        wasHeld = true;
        if (slot == null) return;
        if (first && !hover) { done.add(slot.id); return; } // первый клик уже обработал сам Minecraft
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
