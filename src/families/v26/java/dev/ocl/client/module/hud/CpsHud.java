package dev.ocl.client.module.hud;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.GLFW;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class CpsHud extends HudModule {
    private final Deque<Long> left = new ArrayDeque<>(), right = new ArrayDeque<>();
    private boolean lastL, lastR;

    public CpsHud() { super("CPS", "Клики в секунду (ЛКМ | ПКМ)"); }

    private String text() { return "CPS  " + left.size() + "  |  " + right.size(); }

    @Override
    public int[] hudBounds() { return new int[]{6, 46, mc.font.width(text()) + 12, 16}; }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        long win = mc.getWindow().handle();
        long now = System.currentTimeMillis();
        boolean l = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean r = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        if (Mc26.screen() == null) {
            if (l && !lastL) left.add(now);
            if (r && !lastR) right.add(now);
        }
        lastL = l; lastR = r;
        while (!left.isEmpty() && now - left.peekFirst() > 1000) left.pollFirst();
        while (!right.isEmpty() && now - right.peekFirst() > 1000) right.pollFirst();

        String text = text();
        int w = mc.font.width(text) + 12;
        Render2D.round(ctx, 6, 46, w, 16, Theme.hudBg());
        ctx.fill(6, 46, 8, 62, Theme.ACCENT);
        ctx.text(mc.font, text, 12, 50, Theme.TEXT, true);
    }
}
