package dev.ocl.client.util;

import dev.ocl.client.mixin.extra.HandledScreenAccessor;
import dev.ocl.client.module.misc.AutoSortModule;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Кнопки автосортировки рядом с окном инвентаря/контейнера: «Контейнер», «Инвентарь», «Шаблон». */
public final class SortButtons {
    private static final int W = 78, H = 16, GAP = 2;

    private SortButtons() {}

    public static void attach(HandledScreen<?> hs) {
        AutoSortModule m = AutoSortModule.INSTANCE;
        if (m == null || !m.isEnabled() || !m.showButtons() || !AutoSortModule.usable(hs)) return;
        boolean container = AutoSortModule.supportsContainer(hs.getScreenHandler());

        var list = Screens.getButtons(hs);
        ButtonWidget inv = ButtonWidget.builder(Text.literal("Сорт.: инвентарь"), b -> m.sortInventory())
                .dimensions(0, 0, W, H).build();
        ButtonWidget con = container
                ? ButtonWidget.builder(Text.literal("Сорт.: контейнер"), b -> m.sortContainer()).dimensions(0, 0, W, H).build()
                : null;
        ButtonWidget tpl = ButtonWidget.builder(Text.literal(m.template.get()), b -> {
            m.template.cycle();
            b.setMessage(Text.literal(m.template.get()));
        }).dimensions(0, 0, W, H).build();
        if (con != null) list.add(con);
        list.add(inv);
        list.add(tpl);

        // положение пересчитывается каждый кадр: окно сдвигается, например, при открытой книге рецептов
        ScreenEvents.beforeRender(hs).register((s, ctx, mx, my, delta) -> {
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
