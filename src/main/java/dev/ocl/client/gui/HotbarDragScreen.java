package dev.ocl.client.gui;

import dev.ocl.client.module.misc.HotbarDragModule;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Лёгкий экран с курсором: хотбар крупно внизу, предметы перетаскиваются мышью.
 * Обмен идёт через левую руку тремя SWAP-кликами, так что инвентарь открывать не нужно.
 * Пока экран открыт, клавиши движения продолжают работать — можно бежать.
 */
public class HotbarDragScreen extends OclScreen {
    private static final int CELL = 26;
    private int dragFrom = -1;

    public HotbarDragScreen() { super(Text.literal("Перестановка хотбара")); }

    @Override public boolean shouldPause() { return false; }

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
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options == null) return;
        long win = mc.getWindow().getHandle();
        KeyBinding[] keys = {mc.options.forwardKey, mc.options.backKey, mc.options.leftKey, mc.options.rightKey,
                mc.options.jumpKey, mc.options.sprintKey, mc.options.sneakKey};
        for (KeyBinding kb : keys) {
            InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(kb);
            boolean down;
            if (bound.getCategory() == InputUtil.Type.MOUSE) down = GLFW.glfwGetMouseButton(win, bound.getCode()) == GLFW.GLFW_PRESS;
            else down = bound.getCode() >= 0 && GLFW.glfwGetKey(win, bound.getCode()) == GLFW.GLFW_PRESS;
            kb.setPressed(down);
        }
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        int bx = baseX(), by = baseY();
        ctx.fill(bx - 4, by - 4, bx + 9 * CELL + 4, by + CELL + 4, 0xC0101014);
        int hover = slotAt(mx, my);
        for (int i = 0; i < 9; i++) {
            int x = bx + i * CELL, y = by;
            boolean selected = mc.player.getInventory().selectedSlot == i;
            int col = i == dragFrom ? 0xFF4C8DFF : i == hover && dragFrom >= 0 ? 0xFF3A6CC8 : selected ? 0xFF3A3A44 : 0xFF26262E;
            ctx.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, col);
            ItemStack st = mc.player.getInventory().getStack(i);
            if (!st.isEmpty() && i != dragFrom) {
                ctx.drawItem(st, x + (CELL - 16) / 2, y + (CELL - 16) / 2);
                ctx.drawStackOverlay(textRenderer, st, x + (CELL - 16) / 2, y + (CELL - 16) / 2);
            }
            ctx.drawText(textRenderer, String.valueOf(i + 1), x + 3, y + 3, 0xFF8A8A94, false);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, "Перетащи предмет на другой слот · Esc или та же клавиша — закрыть", width / 2, by - 16, 0xFFFFFFFF);
        if (dragFrom >= 0) {
            ItemStack st = mc.player.getInventory().getStack(dragFrom);
            if (!st.isEmpty()) ctx.drawItem(st, mx - 8, my - 8);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int s = slotAt(mx, my);
            MinecraftClient mc = MinecraftClient.getInstance();
            if (s >= 0 && mc.player != null && !mc.player.getInventory().getStack(s).isEmpty()) {
                dragFrom = s;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && dragFrom >= 0) {
            int to = slotAt(mx, my);
            if (to >= 0 && to != dragFrom) swap(dragFrom, to);
            dragFrom = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    /** A↔B через левую руку: A↔рука, B↔рука, A↔рука — рука в итоге остаётся как была. */
    private void swap(int a, int b) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.interactionManager == null) return;
        int sync = mc.player.playerScreenHandler.syncId;
        mc.interactionManager.clickSlot(sync, 36 + a, 40, SlotActionType.SWAP, mc.player);
        mc.interactionManager.clickSlot(sync, 36 + b, 40, SlotActionType.SWAP, mc.player);
        mc.interactionManager.clickSlot(sync, 36 + a, 40, SlotActionType.SWAP, mc.player);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        HotbarDragModule m = HotbarDragModule.INSTANCE;
        if (m != null && m.key.get() == keyCode) { close(); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void removed() {
        // отпустить искусственно зажатые клавиши — реальное состояние подхватит игра
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options == null) return;
        KeyBinding[] keys = {mc.options.forwardKey, mc.options.backKey, mc.options.leftKey, mc.options.rightKey,
                mc.options.jumpKey, mc.options.sprintKey, mc.options.sneakKey};
        long win = mc.getWindow().getHandle();
        for (KeyBinding kb : keys) {
            InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(kb);
            boolean down = bound.getCategory() != InputUtil.Type.MOUSE && bound.getCode() >= 0
                    && GLFW.glfwGetKey(win, bound.getCode()) == GLFW.GLFW_PRESS;
            kb.setPressed(down);
        }
    }
}
