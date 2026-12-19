package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.MultiInstanceView;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;

/** Страница мульти-инстанса в ClickGui (та же панель, что и в полноэкранном меню). */
public final class MultiInstancePage extends MenuModel.Page {
    private final MultiInstanceView view = new MultiInstanceView();

    @Override
    public void render(PageContext c, int mx, int my) {
        view.render(c.ctx(), c.tr(), c.x(), c.y(), c.w(), c.h(), mx, my);
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        return view.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        return view.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        return view.charTyped(chr, mods);
    }

    @Override
    public boolean scrolled(double amount) {
        return view.scrolled(amount);
    }

    @Override
    public void blur() {
        view.blur();
    }
}
