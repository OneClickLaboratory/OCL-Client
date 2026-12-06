package dev.ocl.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ocl.client.module.misc.HotbarDragModule;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import dev.ocl.client.util.GLFW;

/**
 * Лёгкий экран с курсором: хотбар крупно внизу, предметы перетаскиваются мышью.
 * Обмен идёт через левую руку тремя SWAP-кликами, так что инвентарь открывать не нужно.
 * Пока экран открыт, клавиши движения продолжают работать — можно бежать.
 */
public class HotbarDragScreen extends OclScreen {
    private static final int CELL = 26;
    private int dragFrom = -1;

    public HotbarDragScreen() { super(Component.literal("Перестановка хотбара")); }

    @Override public boolean isPauseScreen() { return false; }

    private int baseX() { return width / 2 - (9 * CELL) / 2; }
    private int baseY() { return height - 60; }

    private int slotAt(double mx, double my) {
        int bx = baseX(), by = baseY();
        if (my < by || my >= by + CELL) return -1;
        int i = (int) Math.floor((mx - bx) / CELL);
        return i >= 0 && i < 9 && mx >= bx ? i : -1;
    }

    @Override
    public void tick() {
        // даём двигаться: состояние клавиш движения берём напрямую из GLFW
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return;
        long win = mc.getWindow().handle();
        KeyMapping[] keys = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight,
                mc.options.keyJump, mc.options.keySprint, mc.options.keyShift};
        for (KeyMapping kb : keys) {
            InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(kb);
            boolean down;
            if (bound.getType() == InputConstants.Type.MOUSE) down = GLFW.glfwGetMouseButton(win, bound.getValue()) == GLFW.GLFW_PRESS;
            else down = bound.getValue() >= 0 && GLFW.glfwGetKey(win, bound.getValue()) == GLFW.GLFW_PRESS;
            kb.setDown(down);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int bx = baseX(), by = baseY();
        ctx.fill(bx - 4, by - 4, bx + 9 * CELL + 4, by + CELL + 4, 0xC0101014);
        int hover = slotAt(mx, my);
        for (int i = 0; i < 9; i++) {
            int x = bx + i * CELL, y = by;
            boolean selected = mc.player.getInventory().getSelectedSlot() == i;
            int col = i == dragFrom ? 0xFF4C8DFF : i == hover && dragFrom >= 0 ? 0xFF3A6CC8 : selected ? 0xFF3A3A44 : 0xFF26262E;
            ctx.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, col);
            ItemStack st = mc.player.getInventory().getItem(i);
            if (!st.isEmpty() && i != dragFrom) {
                ctx.item(st, x + (CELL - 16) / 2, y + (CELL - 16) / 2);
                ctx.itemDecorations(font, st, x + (CELL - 16) / 2, y + (CELL - 16) / 2);
            }
            ctx.text(font, String.valueOf(i + 1), x + 3, y + 3, 0xFF8A8A94, false);
        }
        ctx.centeredText(font, "Перетащи предмет на другой слот · Esc или та же клавиша — закрыть", width / 2, by - 16, 0xFFFFFFFF);
        if (dragFrom >= 0) {
            ItemStack st = mc.player.getInventory().getItem(dragFrom);
            if (!st.isEmpty()) ctx.item(st, mx - 8, my - 8);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (button == 0) {
            int s = slotAt(mx, my);
            Minecraft mc = Minecraft.getInstance();
            if (s >= 0 && mc.player != null && !mc.player.getInventory().getItem(s).isEmpty()) {
                dragFrom = s;
                return true;
            }
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (button == 0 && dragFrom >= 0) {
            int to = slotAt(mx, my);
            if (to >= 0 && to != dragFrom) swap(dragFrom, to);
            dragFrom = -1;
            return true;
        }
        return super.mouseReleased(oclClick);
    }

    /** A↔B через левую руку: A↔рука, B↔рука, A↔рука — рука в итоге остаётся как была. */
    private void swap(int a, int b) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) return;
        int sync = mc.player.inventoryMenu.containerId;
        mc.gameMode.handleInventoryMouseClick(sync, 36 + a, 40, ClickType.SWAP, mc.player);
        mc.gameMode.handleInventoryMouseClick(sync, 36 + b, 40, ClickType.SWAP, mc.player);
        mc.gameMode.handleInventoryMouseClick(sync, 36 + a, 40, ClickType.SWAP, mc.player);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int keyCode = oclKey.key(); int scanCode = 0; int modifiers = oclKey.modifiers();
        HotbarDragModule m = HotbarDragModule.INSTANCE;
        if (m != null && m.key.get() == keyCode) { onClose(); return true; }
        return super.keyPressed(oclKey);
    }

    @Override
    public void removed() {
        // отпустить искусственно зажатые клавиши — реальное состояние подхватит игра
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return;
        KeyMapping[] keys = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight,
                mc.options.keyJump, mc.options.keySprint, mc.options.keyShift};
        long win = mc.getWindow().handle();
        for (KeyMapping kb : keys) {
            InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(kb);
            boolean down = bound.getType() != InputConstants.Type.MOUSE && bound.getValue() >= 0
                    && GLFW.glfwGetKey(win, bound.getValue()) == GLFW.GLFW_PRESS;
            kb.setDown(down);
        }
    }
}
