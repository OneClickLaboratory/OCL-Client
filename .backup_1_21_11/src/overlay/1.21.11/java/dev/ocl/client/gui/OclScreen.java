package dev.ocl.client.gui;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.MouseInput;
import net.minecraft.text.Text;

/**
 * 1.21.11: ввод в Screen теперь принимает Click / KeyInput / CharInput.
 * Подклассы по-прежнему переопределяют «старые» методы (mouseClicked(double,double,int) и т.д.) —
 * этот класс принимает новые вызовы от игры и перенаправляет их на старые сигнатуры.
 * super.mouseClicked(mx, my, button) в подклассах попадает сюда и уходит в реальную реализацию Screen.
 */
public abstract class OclScreen extends Screen {
    protected OclScreen(Text title) { super(title); }

    // ---- «старые» методы: их переопределяют экраны мода ----
    public boolean mouseClicked(double mx, double my, int button) {
        return super.mouseClicked(new Click(mx, my, new MouseInput(button, 0)), false);
    }
    public boolean mouseReleased(double mx, double my, int button) {
        return super.mouseReleased(new Click(mx, my, new MouseInput(button, 0)));
    }
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return super.mouseDragged(new Click(mx, my, new MouseInput(button, 0)), dx, dy);
    }
    public boolean keyPressed(int key, int scan, int mods) {
        return super.keyPressed(new KeyInput(key, scan, mods));
    }
    public boolean keyReleased(int key, int scan, int mods) {
        return super.keyReleased(new KeyInput(key, scan, mods));
    }
    public boolean charTyped(char c, int mods) {
        return super.charTyped(new CharInput(c, mods));
    }

    // ---- «новые» методы: вызываются игрой ----
    @Override
    public final boolean mouseClicked(Click click, boolean doubled) {
        return mouseClicked(click.x(), click.y(), click.button());
    }
    @Override
    public final boolean mouseReleased(Click click) {
        return mouseReleased(click.x(), click.y(), click.button());
    }
    @Override
    public final boolean mouseDragged(Click click, double dx, double dy) {
        return mouseDragged(click.x(), click.y(), click.button(), dx, dy);
    }
    @Override
    public final boolean keyPressed(KeyInput input) {
        return keyPressed(input.key(), input.scancode(), input.modifiers());
    }
    @Override
    public final boolean keyReleased(KeyInput input) {
        return keyReleased(input.key(), input.scancode(), input.modifiers());
    }
    @Override
    public final boolean charTyped(CharInput input) {
        return charTyped((char) input.codepoint(), input.modifiers());
    }
}
