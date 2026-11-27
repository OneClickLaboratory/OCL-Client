package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;

/** Заглушка страницы: заголовок и пояснение. */
public final class StubPage extends MenuModel.Page {
    private final String text;

    public StubPage(String text) { this.text = text; }

    @Override
    public void render(PageContext c, int mx, int my) {
        c.ctx().drawText(c.tr(), text, c.x() + 2, c.y() + 8, Theme.TEXT_DIM, false);
    }
}
