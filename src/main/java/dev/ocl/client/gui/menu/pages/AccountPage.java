package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** Аккаунт: пока заглушка — показывает ник из текущей сессии. */
public final class AccountPage extends MenuModel.Page {
    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        String nick = "—";
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getSession() != null) nick = mc.getSession().getUsername();

        int x = c.x(), y = c.y(), w = c.w();
        Render2D.round(ctx, x, y, w, 46, Theme.CARD);
        ctx.fill(x, y, x + 2, y + 46, Theme.ACCENT);
        ctx.drawText(c.tr(), "Игровой ник", x + 10, y + 8, Theme.TEXT_DIM, false);
        ctx.drawText(c.tr(), nick, x + 10, y + 22, Theme.TEXT, true);

        ctx.drawText(c.tr(), "Вход в аккаунт OCL, подписка и профиль появятся позже.", x + 2, y + 58, Theme.TEXT_DIM, false);
    }
}
