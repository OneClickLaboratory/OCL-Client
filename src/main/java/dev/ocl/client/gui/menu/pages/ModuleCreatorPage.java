package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.NodeEditorScreen;
import dev.ocl.client.gui.ScriptEditorScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.script.SandboxModule;
import dev.ocl.client.script.ScriptManager;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;

/** Создание модулей: редактор кода, редактор нод, папка и перезагрузка скриптов (раньше это были кнопки в функции «Песочница»). */
public final class ModuleCreatorPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        int x = c.x(), y = c.y(), w = c.w();

        y = card(ctx, tr, x, y, w, mx, my, "Редактор кода", "Пиши свои модули на JavaScript: подсветка, проверка ошибок, примеры",
                () -> MinecraftClient.getInstance().setScreen(new ScriptEditorScreen(MinecraftClient.getInstance().currentScreen, null)));
        y = card(ctx, tr, x, y, w, mx, my, "Редактор нод", "Собирай логику модуля из блоков, без кода",
                () -> MinecraftClient.getInstance().setScreen(new NodeEditorScreen(MinecraftClient.getInstance().currentScreen, null)));
        y = card(ctx, tr, x, y, w, mx, my, "Открыть папку скриптов", "Все .js-файлы лежат здесь; каждый файл — отдельный модуль",
                () -> { try { Util.getOperatingSystem().open(ScriptManager.dir().toFile()); } catch (Throwable ignored) {} });
        y = card(ctx, tr, x, y, w, mx, my, "Перезагрузить все скрипты", "Применить изменения, сделанные вне игры",
                ScriptManager::reloadAll);

        // переключатель автоперезагрузки
        boolean auto = SandboxModule.autoReloadEnabled();
        Render2D.round(ctx, x, y, w, 30, MenuBackground.panel(Theme.CARD));
        ctx.drawText(tr, "Автоперезагрузка при сохранении файла", x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, "Скрипт сам обновляется, как только ты сохранил его", x + 8, y + 18, 0xFF6E6E78, false);
        int tx = x + w - 28, ty = y + 10;
        Render2D.round(ctx, tx, ty, 18, 9, auto ? Theme.ACCENT : Theme.OFF);
        int kx = auto ? tx + 10 : tx + 1;
        ctx.fill(kx, ty + 1, kx + 7, ty + 8, Theme.TEXT);
        hits.add(new Hit(x, y, w, 30, SandboxModule::toggleAutoReload));
    }

    private int card(DrawContext ctx, TextRenderer tr, int x, int y, int w, int mx, int my, String title, String desc, Runnable action) {
        int h = 30;
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(hov ? Theme.CARD_HI : Theme.CARD));
        if (hov) ctx.fill(x, y + 4, x + 2, y + h - 4, Theme.ACCENT);
        ctx.drawText(tr, title, x + 8, y + 6, Theme.TEXT, false);
        ctx.drawText(tr, tr.trimToWidth(desc, w - 16), x + 8, y + 18, 0xFF6E6E78, false);
        hits.add(new Hit(x, y, w, h, action));
        return y + h + 6;
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        for (Hit h : hits) {
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        return false;
    }
}
