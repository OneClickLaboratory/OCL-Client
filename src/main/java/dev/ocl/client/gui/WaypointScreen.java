package dev.ocl.client.gui;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.util.WaypointsModule;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.waypoint.Waypoint;
import dev.ocl.client.waypoint.WaypointManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Список меток: добавить здесь, переименовать при добавлении, цвет, показать/скрыть, удалить. */
public class WaypointScreen extends OclScreen {
    private static final int W = 380, H = 250, ROW = 32;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private TextFieldWidget field;
    private double scroll;
    private int x0, y0, listTop, listBottom;
    private final List<Hit> hits = new ArrayList<>();

    public WaypointScreen() { super(Text.literal("Метки")); }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        field = new TextFieldWidget(textRenderer, x0 + 12, y0 + 30, W - 24 - 128, 16, Text.literal("Название"));
        field.setMaxLength(24);
        field.setPlaceholder(Text.literal("Название метки"));
        field.setFocused(true);
    }

    private void addHere() {
        WaypointsModule m = WaypointsModule.INSTANCE;
        if (m != null) m.addHere(field.getText().trim());
        else WaypointManager.addHere(field.getText().trim());
        field.setText("");
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String t, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        hits.clear();

        ctx.fill(0, 0, width, height, 0x80000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.bg());
        ctx.drawText(textRenderer, "Метки", x0 + 12, y0 + 12, Theme.TEXT, false);
        ctx.drawText(textRenderer, "Enter — добавить в текущей точке", x0 + 60, y0 + 12, Theme.TEXT_DIM, false);

        field.setX(x0 + 12);
        field.setY(y0 + 30);
        field.render(ctx, mx, my, delta);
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
            ctx.drawText(textRenderer, "Меток пока нет. Нажми «Добавить здесь» или клавишу B в игре.",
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

            ctx.drawText(textRenderer, w.name, rx + 26, y + 5, w.visible ? Theme.TEXT : Theme.TEXT_DIM, false);
            String info = w.x + " " + w.y + " " + w.z + "  |  ";
            if (curDim.equals(w.dim) && client != null && client.player != null) {
                double dx = w.x + 0.5 - client.player.getX(), dy = w.y - client.player.getY(), dz = w.z + 0.5 - client.player.getZ();
                info += (int) Math.sqrt(dx * dx + dy * dy + dz * dz) + " м";
            } else {
                info += WaypointManager.dimTitle(w.dim);
            }
            ctx.drawText(textRenderer, info, rx + 26, y + 16, Theme.TEXT_DIM, false);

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
    public boolean mouseClicked(double mx, double my, int button) {
        if (Compat.widgetClick(field, mx, my, button)) { field.setFocused(true); return true; }
        if (button == 0) {
            for (Hit h : hits) {
                if (!h.in(mx, my)) continue;
                boolean inList = my >= listTop && my < listBottom;
                boolean isTop = h.y < listTop;
                if (isTop || inList) { h.action().run(); return true; }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { close(); return true; }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { addHere(); return true; }
        if (Compat.widgetKey(field, keyCode, scanCode, modifiers)) return true;
        return true; // не даём другим клавишам закрывать/ломать экран
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        return Compat.widgetChar(field, chr, modifiers);
    }
}
