package dev.ocl.client.ui;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.gui.OclScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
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
        super(Text.literal("OCL"));
        this.id = id;
        this.parent = parent;
    }

    public void back() {
        if (client != null) client.setScreen(parent);
    }

    @Override
    protected void init() {
        g = UiManager.graphOrCreate(id);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        if (g == null) return;
        env.sw = width; env.sh = height; env.mx = mx; env.my = my;
        env.textW = textRenderer::getWidth;
        env.styledW = UiText::width;
        env.vars = new UiVars("", 0);
        env.dim = false;
        lay = UiRuntime.layout(g, env);
        UiRuntime.draw(ctx, textRenderer, g, lay, env, st);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (g != null && UiRuntime.click(g, lay, env, st, mx, my, button, a -> UiActions.run(a, this))) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (UiRuntime.scroll(lay, st, mx, my, v)) return true;
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean ctrlShift = (mods & GLFW.GLFW_MOD_CONTROL) != 0 && (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (ctrlShift && key == GLFW.GLFW_KEY_O && client != null) {
            client.setScreen(ClickGuiScreen.create(null));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
