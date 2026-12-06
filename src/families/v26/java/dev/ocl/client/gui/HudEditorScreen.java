package dev.ocl.client.gui;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Редактор HUD: тяни любой блок мышью. ПКМ — вернуть блок на место. */
public class HudEditorScreen extends OclScreen {
    private Module dragging;
    private double fx, fy;

    public HudEditorScreen() { super(Component.literal("Редактор HUD")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { ConfigManager.save(); }

    private List<Module> movable() {
        List<Module> r = new ArrayList<>();
        for (Module m : ModuleManager.all()) {
            if (m.isEnabled() && m.isMovable() && m.hudBounds() != null) r.add(m);
        }
        return r;
    }

    private int[] rect(Module m) {
        int[] b = m.hudBounds();
        return new int[]{b[0] + m.hudOffX(), b[1] + m.hudOffY(), b[2], b[3]};
    }

    private static boolean in(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0x50000000);

        for (Module m : movable()) {
            int[] r = rect(m);
            boolean hov = in(r, mx, my) || m == dragging;
            int col = m == dragging ? Theme.ACCENT : (hov ? 0xFFFFFFFF : 0x904C8DFF);
            ctx.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1], col);
            ctx.fill(r[0] - 1, r[1] + r[3], r[0] + r[2] + 1, r[1] + r[3] + 1, col);
            ctx.fill(r[0] - 1, r[1], r[0], r[1] + r[3], col);
            ctx.fill(r[0] + r[2], r[1], r[0] + r[2] + 1, r[1] + r[3], col);
            if (hov) ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], 0x304C8DFF);
            int ly = r[1] >= 12 ? r[1] - 11 : r[1] + r[3] + 3;
            ctx.text(font, m.name, r[0], ly, hov ? Theme.TEXT : Theme.TEXT_DIM, true);
        }

        int pw = 360, px = (width - pw) / 2, py = height / 2 - 24;
        Render2D.round(ctx, px, py, pw, 44, Theme.bg());
        ctx.centeredText(font, "Редактор HUD", width / 2, py + 6, Theme.TEXT);
        ctx.centeredText(font, "Тяни блоки мышью  |  ПКМ — вернуть на место  |  Esc — готово",
                width / 2, py + 18, Theme.TEXT_DIM);
        button(ctx, px + 8, py + 29, 100, "Сбросить всё", mx, my);
        button(ctx, px + pw - 108, py + 29, 100, "Готово", mx, my);
    }

    private void button(GuiGraphicsExtractor ctx, int x, int y, int w, String t, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + 12;
        Render2D.round(ctx, x, y, w, 12, hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.centeredText(font, t, x + w / 2, y + 2, Theme.TEXT);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        int pw = 360, px = (width - pw) / 2, py = height / 2 - 24;
        if (button == 0 && mx >= px + 8 && mx < px + 108 && my >= py + 29 && my < py + 41) {
            for (Module m : ModuleManager.all()) if (m.isMovable()) m.setHudOffset(0, 0);
            return true;
        }
        if (button == 0 && mx >= px + pw - 108 && mx < px + pw - 8 && my >= py + 29 && my < py + 41) {
            onClose();
            return true;
        }
        if (mx >= px && mx < px + pw && my >= py && my < py + 44) return true;

        List<Module> list = movable();
        for (int i = list.size() - 1; i >= 0; i--) {
            Module m = list.get(i);
            if (!in(rect(m), mx, my)) continue;
            if (button == 0) {
                dragging = m;
                fx = m.hudOffX();
                fy = m.hudOffY();
            } else if (button == 1) {
                m.setHudOffset(0, 0);
            }
            return true;
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent oclClick, double oclDx, double oclDy) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button(); double dx = oclDx; double dy = oclDy;
        if (dragging != null) {
            int[] b = dragging.hudBounds();
            fx += dx;
            fy += dy;
            // не даём блоку уйти за экран
            fx = Math.max(-b[0], Math.min(width - b[2] - b[0], fx));
            fy = Math.max(-b[1], Math.min(height - b[3] - b[1], fy));
            dragging.setHudOffset((int) Math.round(fx), (int) Math.round(fy));
            return true;
        }
        return super.mouseDragged(oclClick, oclDx, oclDy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        dragging = null;
        return super.mouseReleased(oclClick);
    }
}
