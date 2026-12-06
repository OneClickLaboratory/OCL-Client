package dev.ocl.client.util;

import dev.ocl.client.gui.SortPopup;
import dev.ocl.client.mixin.extra.HandledScreenAccessor;
import dev.ocl.client.module.misc.AutoSortModule;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

/**
 * Кнопки автосортировки рядом с окном инвентаря/контейнера: «Сортировать: инвентарь», «Сортировать: контейнер», «Шаблоны».
 * Сортировка открывает окно выбора шаблона с превью; клик по плитке запускает сортировку.
 */
public final class SortButtons {
    private static final int W = 92, H = 16, GAP = 2;

    private SortButtons() {}

    public static void attach(AbstractContainerScreen<?> hs) {
        AutoSortModule m = AutoSortModule.INSTANCE;
        if (m == null || !m.isEnabled() || !m.showButtons() || !AutoSortModule.usable(hs)) return;
        boolean container = AutoSortModule.supportsContainer(hs.getMenu());

        SortPopup popup = SortPopup.attach(hs);
        var list = Screens.getButtons(hs);
        Button inv = Button.builder(Component.literal("Сортировать: инв."), b -> popup.show(false))
                .bounds(0, 0, W, H).build();
        Button con = container
                ? Button.builder(Component.literal("Сортировать: контейнер"), b -> popup.show(true)).bounds(0, 0, W, H).build()
                : null;
        Button tpl = Button.builder(Component.literal("Шаблоны…"), b -> m.openTemplates())
                .bounds(0, 0, W, H).build();
        if (con != null) list.add(con);
        list.add(inv);
        list.add(tpl);

        // положение пересчитывается каждый кадр: окно сдвигается, например, при открытой книге рецептов
        ScreenEvents.beforeExtract(hs).register((s, ctx, mx, my, delta) -> {
            HandledScreenAccessor a;
            try { a = (HandledScreenAccessor) hs; } catch (ClassCastException e) { return; }
            int gx = a.ocl$getX(), gy = a.ocl$getY(), gw = a.ocl$getBackgroundWidth();
            int x = gx + gw + 4;
            if (x + W > hs.width) x = Math.max(0, gx - W - 4);
            int y = gy;
            if (con != null) { con.setPosition(x, y); y += H + GAP; }
            inv.setPosition(x, y); y += H + GAP;
            tpl.setPosition(x, y);
        });
    }
}
