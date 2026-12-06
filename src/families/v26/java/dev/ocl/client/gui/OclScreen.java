package dev.ocl.client.gui;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * 1.21.11: ввод в Screen теперь принимает Click / KeyInput / CharInput.
 * Подклассы по-прежнему переопределяют «старые» методы (mouseClicked(double,double,int) и т.д.) —
 * этот класс принимает новые вызовы от игры и перенаправляет их на старые сигнатуры.
 * super.mouseClicked(mx, my, button) в подклассах попадает сюда и уходит в реальную реализацию Screen.
 */
public abstract class OclScreen extends Screen {
    protected OclScreen(Component title) { super(title); }

    // ---- «старые» методы: их переопределяют экраны мода ----
    public boolean mouseClicked(double mx, double my, int button) {
        return super.mouseClicked(new MouseButtonEvent(mx, my, new MouseButtonInfo(button, 0)), false);
    }
    public boolean mouseReleased(double mx, double my, int button) {
        return super.mouseReleased(new MouseButtonEvent(mx, my, new MouseButtonInfo(button, 0)));
    }
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return super.mouseDragged(new MouseButtonEvent(mx, my, new MouseButtonInfo(button, 0)), dx, dy);
    }
    public boolean keyPressed(int key, int scan, int mods) {
        return super.keyPressed(new KeyEvent(key, scan, mods));
    }
    public boolean keyReleased(int key, int scan, int mods) {
        return super.keyReleased(new KeyEvent(key, scan, mods));
    }
    public boolean charTyped(char c, int mods) {
        return super.charTyped(new CharacterEvent((int) c));
    }

    // ---- «новые» методы: вызываются игрой ----
    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        return mouseClicked(click.x(), click.y(), click.button());
    }
    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        return mouseReleased(click.x(), click.y(), click.button());
    }
    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        return mouseDragged(click.x(), click.y(), click.button(), dx, dy);
    }
    @Override
    public boolean keyPressed(KeyEvent input) {
        return keyPressed(input.key(), 0, input.modifiers());
    }
    @Override
    public boolean keyReleased(KeyEvent input) {
        return keyReleased(input.key(), 0, input.modifiers());
    }
    @Override
    public boolean charTyped(CharacterEvent input) {
        return charTyped((char) input.codepoint(), 0);
    }
}
