package dev.ocl.client.gui;

import dev.ocl.client.multi.MultiInstanceManager;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Полноэкранное меню мульти-инстанса (открывается клавишей модуля). */
public class MultiInstanceScreen extends OclScreen {
    private final MultiInstanceView view = new MultiInstanceView();
    private int closeX, closeY, closeW = 64, closeH = 15;

    public MultiInstanceScreen() {
        super(Text.literal("Мульти-инстанс"));
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0x90000000);
        int w = Math.min(720, width - 24);
        int h = Math.min(440, height - 24);
        if (w < 180) w = width;
        if (h < 120) h = height;
        int x = (width - w) / 2, y = (height - h) / 2;
        Render2D.round(ctx, x, y, w, h, Theme.bg());
        ctx.drawText(textRenderer, "Мульти-инстанс", x + 12, y + 9, Theme.TEXT, true);

        MultiInstanceManager mgr = MultiInstanceManager.get();
        String self = "Этот инстанс: " + mgr.selfInstance() + " · " + mgr.selfAccount();
        int selfX = x + 12 + textRenderer.getWidth("Мульти-инстанс") + 14;
        int selfMax = Math.max(0, (x + w - 12 - closeW - 10) - selfX);
        if (selfMax > 30) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(self, selfMax), selfX, y + 10, Theme.TEXT_DIM, false);
        }

        closeX = x + w - 12 - closeW;
        closeY = y + 7;
        boolean hov = mx >= closeX && mx < closeX + closeW && my >= closeY && my < closeY + closeH;
        Render2D.round(ctx, closeX, closeY, closeW, closeH, hov ? Theme.CARD_HI : Theme.CARD);
        int cw = textRenderer.getWidth("Закрыть");
        ctx.drawText(textRenderer, "Закрыть", closeX + (closeW - cw) / 2, closeY + 4, Theme.TEXT, false);

        view.render(ctx, textRenderer, x + 12, y + 26, w - 24, h - 32, mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= closeX && mx < closeX + closeW && my >= closeY && my < closeY + closeH) {
            close();
            return true;
        }
        if (view.mouseClicked(mx, my, button)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        return view.scrolled(vertical);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (view.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (view.charTyped(chr, modifiers)) return true;
        return super.charTyped(chr, modifiers);
    }

    @Override
    public void removed() {
        view.blur();
    }
}
