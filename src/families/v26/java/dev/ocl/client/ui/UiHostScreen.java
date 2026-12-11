package dev.ocl.client.ui;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.gui.OclScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Свой экран из графа без обычного окна под ним: так собирается собственный GUI клиента.
 * Esc закрывает; Ctrl+Shift+O всегда открывает стандартное меню, чтобы нельзя было «потерять» настройки.
 */
public final class UiHostScreen extends OclScreen {
    private final String id;
    private final Screen parent;
    private UiGraph g;
    private UiRuntime.Layout lay = new UiRuntime.Layout();
    private final UiRuntime.Env env = new UiRuntime.Env();
    private final UiRuntime.State st = new UiRuntime.State();

    public UiHostScreen(String id, Screen parent) {
        super(Component.literal("OCL"));
        this.id = id;
        this.parent = parent;
    }

    public void back() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    protected void init() {
        g = UiManager.graphOrCreate(id);
    }

    @Override
    public void render(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        if (g == null) return;
        env.sw = width; env.sh = height; env.mx = mx; env.my = my;
        env.textW = font::width;
        env.vars = new UiVars("", 0);
        env.dim = false;
        lay = UiRuntime.layout(g, env);
        UiRuntime.draw(ctx, font, g, lay, env, st);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (g != null && UiRuntime.click(g, lay, env, st, mx, my, button, a -> UiActions.run(a, this))) return true;
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (UiRuntime.scroll(lay, st, mx, my, v)) return true;
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int key = oclKey.key(); int scan = oclKey.scancode(); int mods = oclKey.modifiers();
        boolean ctrlShift = (mods & GLFW.GLFW_MOD_CONTROL) != 0 && (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (ctrlShift && key == GLFW.GLFW_KEY_O && minecraft != null) {
            minecraft.setScreen(new ClickGuiScreen());
            return true;
        }
        return super.keyPressed(oclKey);
    }
}
