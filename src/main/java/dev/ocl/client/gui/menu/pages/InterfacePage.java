package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.UiDesignerScreen;
import dev.ocl.client.gui.UiEditorScreen;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.ui.UiManager;
import dev.ocl.client.ui.UiScreens;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Game engine → Интерфейс. Список окон игры, которые можно переделать: у каждого — переключатель скина,
 * кнопка «Редактор» (граф блоков) и «Сброс». Сам редактор открывается на весь экран.
 */
public final class InterfacePage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, int cy1, int cy2, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h && my >= cy1 && my < cy2; }
    }

    private static final int ROW = 46;

    private final List<Hit> hits = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private double scrollMax;
    private int top, bottom;
    private String confirmReset;

    private void btn(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w, int h, String label, boolean on, Runnable run) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h && my >= top && my < bottom;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(on ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD));
        String t = tr.trimToWidth(label, w - 6);
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2, on || hov ? Theme.TEXT : 0xFFB4B4BE, false);
        hits.add(new Hit(x, y, w, h, top, bottom, run));
    }

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        int x = c.x(), w = c.w();
        ctx.drawText(tr, "Интерфейс", x + 2, c.y() + 2, Theme.TEXT, true);
        ctx.drawText(tr, tr.trimToWidth("Переделай любое окно игры или собери свой GUI клиента из блоков. Функциональность окон сохраняется.", w - 4),
                x + 2, c.y() + 14, Theme.TEXT_DIM, false);

        top = c.y() + 30;
        bottom = c.y() + c.h();
        scrollMax = Math.max(0, UiScreens.ALL.size() * ROW - (bottom - top));
        int offset = (int) scroll.update(scrollMax);

        ctx.enableScissor(x, top, x + w, bottom);
        int y = top - offset;
        for (UiScreens.Def d : UiScreens.ALL) {
            if (y + ROW > top && y < bottom) row(ctx, tr, mx, my, d, x, y, w);
            y += ROW;
        }
        ctx.disableScissor();
    }

    private void row(DrawContext ctx, TextRenderer tr, int mx, int my, UiScreens.Def d, int x, int y, int w) {
        Render2D.round(ctx, x, y, w, ROW - 4, MenuBackground.panel(Theme.CARD));
        boolean has = UiManager.graph(d.id()) != null;
        boolean on = UiManager.isEnabled(d.id()) && has;
        ctx.drawText(tr, d.title(), x + 8, y + 7, Theme.TEXT, false);
        ctx.drawText(tr, tr.trimToWidth(d.desc(), w - 330), x + 8, y + 20, Theme.TEXT_DIM, false);
        String status = !has ? "нет скина" : on ? "скин включён" : "скин выключен";
        ctx.drawText(tr, status, x + 8, y + 31, on ? 0xFF6FF0A8 : Theme.TEXT_DIM, false);

        int by = y + 12, bx = x + w - 8;
        bx -= 58; btn(ctx, tr, mx, my, bx, by, 58, 16, d.id().equals(confirmReset) ? "Точно?" : "Сброс", false, () -> {
            if (!has) return;
            if (d.id().equals(confirmReset)) { UiManager.reset(d.id()); confirmReset = null; Toasts.push("Скин сброшен"); }
            else confirmReset = d.id();
        });
        bx -= 56; btn(ctx, tr, mx, my, bx, by, 52, 16, "Граф", false, () -> {
            confirmReset = null;
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.setScreen(new UiEditorScreen(mc.currentScreen, d.id()));
        });
        bx -= 76; btn(ctx, tr, mx, my, bx, by, 72, 16, "Редактор", true, () -> {
            confirmReset = null;
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.setScreen(new UiDesignerScreen(mc.currentScreen, d.id()));
        });
        bx -= 66; btn(ctx, tr, mx, my, bx, by, 62, 16, on ? "Вкл" : "Выкл", on, () -> {
            confirmReset = null;
            if (!has) UiManager.graphOrCreate(d.id());
            UiManager.setEnabled(d.id(), !on);
        });
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mx, my)) { h.run.run(); return true; }
        }
        confirmReset = null;
        return false;
    }

    @Override
    public boolean scrolled(double amount) {
        scroll.scrollBy(-amount * 24);
        return true;
    }

    @Override
    public void blur() { confirmReset = null; }
}
