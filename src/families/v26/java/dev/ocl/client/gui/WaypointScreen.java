package dev.ocl.client.gui;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.util.WaypointsModule;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.waypoint.Waypoint;
import dev.ocl.client.waypoint.WaypointManager;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Список меток: добавить здесь, переименовать при добавлении, цвет, показать/скрыть, удалить. */
public class WaypointScreen extends OclScreen {
    private static final int W = 380, H = 250, ROW = 32;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private EditBox field;
    private double scroll;
    private int x0, y0, listTop, listBottom;
    private final List<Hit> hits = new ArrayList<>();

    public WaypointScreen() { super(Component.literal("Метки")); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        field = new EditBox(font, x0 + 12, y0 + 30, W - 24 - 128, 16, Component.literal("Название"));
        field.setMaxLength(24);
        field.setHint(Component.literal("Название метки"));
        field.setFocused(true);
    }

    private void addHere() {
        WaypointsModule m = WaypointsModule.INSTANCE;
        if (m != null) m.addHere(field.getValue().trim());
        else WaypointManager.addHere(field.getValue().trim());
        field.setValue("");
    }

    private void button(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String t, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        hits.clear();

        ctx.fill(0, 0, width, height, 0x80000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.bg());
        ctx.text(font, "Метки", x0 + 12, y0 + 12, Theme.TEXT, false);
        ctx.text(font, "Enter — добавить в текущей точке", x0 + 60, y0 + 12, Theme.TEXT_DIM, false);

        field.setX(x0 + 12);
        field.setY(y0 + 30);
        field.extractRenderState(ctx, mx, my, delta);
        int bx = x0 + W - 12 - 120;
        button(ctx, bx, y0 + 29, 120, 18, "+ Добавить здесь", mx, my);
        hits.add(new Hit(bx, y0 + 29, 120, 18, this::addHere));

        listTop = y0 + 56;
        listBottom = y0 + H - 10;
        List<Waypoint> list = WaypointManager.current();
        double maxScroll = Math.max(0, list.size() * ROW - (listBottom - listTop));
        scroll = Math.max(0, Math.min(maxScroll, scroll));

        ctx.enableScissor(x0 + 6, listTop, x0 + W - 6, listBottom);
        if (list.isEmpty()) {
            ctx.text(font, "Меток пока нет. Нажми «Добавить здесь» или клавишу B в игре.",
                    x0 + 14, listTop + 8, Theme.TEXT_DIM, false);
        }
        String curDim = WaypointManager.dimId();
        int y = listTop - (int) scroll;
        for (Waypoint w : new ArrayList<>(list)) {
            int rx = x0 + 12, rw = W - 24;
            Render2D.round(ctx, rx, y, rw, ROW - 4, Theme.CARD);

            // цвет (клик — сменить)
            ctx.fill(rx + 6, y + 8, rx + 18, y + 20, 0xFF000000);
            ctx.fill(rx + 7, y + 9, rx + 17, y + 19, w.color);
            hits.add(new Hit(rx + 4, y + 6, 16, 16, () -> WaypointManager.cycleColor(w)));

            ctx.text(font, w.name, rx + 26, y + 5, w.visible ? Theme.TEXT : Theme.TEXT_DIM, false);
            String info = w.x + " " + w.y + " " + w.z + "  |  ";
            if (curDim.equals(w.dim) && minecraft != null && minecraft.player != null) {
                double dx = w.x + 0.5 - minecraft.player.getX(), dy = w.y - minecraft.player.getY(), dz = w.z + 0.5 - minecraft.player.getZ();
                info += (int) Math.sqrt(dx * dx + dy * dy + dz * dz) + " м";
            } else {
                info += WaypointManager.dimTitle(w.dim);
            }
            ctx.text(font, info, rx + 26, y + 16, Theme.TEXT_DIM, false);

            int del = rx + rw - 26;
            button(ctx, del, y + 5, 20, 18, "X", mx, my);
            hits.add(new Hit(del, y + 5, 20, 18, () -> { WaypointManager.remove(w); }));
            int vis = del - 6 - 44;
            button(ctx, vis, y + 5, 44, 18, w.visible ? "Вкл" : "Выкл", mx, my);
            hits.add(new Hit(vis, y + 5, 44, 18, () -> { w.visible = !w.visible; WaypointManager.save(); }));
            y += ROW;
        }
        ctx.disableScissor();
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (Compat.widgetClick(field, mx, my, button)) { field.setFocused(true); return true; }
        if (button == 0) {
            for (Hit h : hits) {
                if (!h.in(mx, my)) continue;
                boolean inList = my >= listTop && my < listBottom;
                boolean isTop = h.y < listTop;
                if (isTop || inList) { h.action().run(); return true; }
            }
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * 20;
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int keyCode = oclKey.key(); int scanCode = 0; int modifiers = oclKey.modifiers();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { addHere(); return true; }
        if (Compat.widgetKey(field, keyCode, scanCode, modifiers)) return true;
        return true; // не даём другим клавишам закрывать/ломать экран
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent oclChar) { char chr = (char) oclChar.codepoint(); int modifiers = 0;
        return Compat.widgetChar(field, chr, modifiers);
    }
}
