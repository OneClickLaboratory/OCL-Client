package dev.ocl.client.gui.menu;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Список функций в две колонки: карточка = название + переключатель, ПКМ раскрывает настройки.
 * ЛКМ по карточке включает/выключает функцию.
 */
public final class ModuleListView {
    private static final int HEADER = 20, ROW = 22, GAP = 6;

    private record Hit(int x, int y, int w, int h, Module module, Setting setting) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private Module expanded;
    private NumberSetting dragging;
    private ColorSetting draggingColor;
    private KeybindSetting listeningBind;
    private double scroll;
    private int dragX, dragW;
    private int rx, ry, rw, rh;

    public void reset() {
        expanded = null;
        scroll = 0;
        stopListening();
    }

    public void stopListening() {
        if (listeningBind != null) listeningBind.listening = false;
        listeningBind = null;
    }

    private int cardHeight(Module m) {
        return HEADER + (m == expanded ? m.getVisibleSettings().size() * ROW + 2 : 0);
    }

    public void render(DrawContext ctx, TextRenderer tr, List<Module> list, int cx, int cy, int cw, int ch,
                       int mx, int my, String emptyText) {
        rx = cx; ry = cy; rw = cw; rh = ch;
        hits.clear();
        int colW = (cw - 8) / 2;
        int[] heights = {0, 0};

        ctx.enableScissor(cx, cy, cx + cw, cy + ch);
        for (Module m : list) {
            int col = heights[0] <= heights[1] ? 0 : 1;
            int x = cx + col * (colW + 8);
            int y = cy + heights[col] - (int) scroll;
            int h = cardHeight(m);
            drawCard(ctx, tr, m, x, y, colW, h, mx, my);
            heights[col] += h + GAP;
        }
        if (list.isEmpty()) ctx.drawText(tr, emptyText, cx + 4, cy + 8, Theme.TEXT_DIM, false);
        ctx.disableScissor();

        double maxScroll = Math.max(0, Math.max(heights[0], heights[1]) - ch);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
    }

    private void drawCard(DrawContext ctx, TextRenderer tr, Module m, int x, int y, int w, int h, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + HEADER && my >= ry && my < ry + rh;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.CARD_HI : Theme.CARD);
        ctx.drawText(tr, m.name, x + 7, y + 6, m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
        drawToggle(ctx, x + w - 25, y + 6, m.isEnabled());
        hits.add(new Hit(x, y, w, HEADER, m, null));

        if (m == expanded) {
            int sy = y + HEADER;
            for (Setting s : m.getVisibleSettings()) {
                drawSetting(ctx, tr, s, x, sy, w);
                hits.add(new Hit(x, sy, w, ROW, m, s));
                sy += ROW;
            }
        }
    }

    private void drawToggle(DrawContext ctx, int x, int y, boolean on) {
        Render2D.round(ctx, x, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? x + 10 : x + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
    }

    private void drawSetting(DrawContext ctx, TextRenderer tr, Setting s, int x, int y, int w) {
        if (s instanceof BoolSetting b) {
            int maxW = w - 40;
            if (tr.getWidth(s.name) <= maxW) {
                ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            } else {
                List<OrderedText> lines = tr.wrapLines(Text.literal(s.name), maxW);
                for (int i = 0; i < Math.min(2, lines.size()); i++) {
                    ctx.drawText(tr, lines.get(i), x + 7, y + 3 + i * 9, Theme.TEXT_DIM, false);
                }
            }
            drawToggle(ctx, x + w - 25, y + 6, b.get());
        } else if (s instanceof NumberSetting n) {
            ctx.drawText(tr, s.name, x + 7, y + 3, Theme.TEXT_DIM, false);
            String v = n.step >= 1 ? String.valueOf(n.getInt()) : String.format(Locale.ROOT, n.step >= 0.1 ? "%.1f" : "%.2f", n.get());
            ctx.drawText(tr, v, x + w - 7 - tr.getWidth(v), y + 3, Theme.TEXT, false);
            int bx = x + 7, bw = w - 14, by = y + 15;
            ctx.fill(bx, by, bx + bw, by + 3, Theme.OFF);
            int fill = (int) (bw * (n.get() - n.min) / (n.max - n.min));
            ctx.fill(bx, by, bx + fill, by + 3, Theme.ACCENT);
            ctx.fill(bx + fill - 1, by - 1, bx + fill + 1, by + 4, Theme.TEXT);
        } else if (s instanceof ButtonSetting) {
            Render2D.round(ctx, x + 7, y + 3, w - 14, 16, Theme.CARD_HI);
            ctx.drawText(tr, s.name, x + (w - tr.getWidth(s.name)) / 2, y + 7, Theme.TEXT, false);
        } else if (s instanceof KeybindSetting kb) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            String v = "[" + kb.displayName() + "]";
            ctx.drawText(tr, v, x + w - 7 - tr.getWidth(v), y + 7, kb.listening ? Theme.TEXT : Theme.ACCENT, false);
        } else if (s instanceof ModeSetting md) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            ctx.drawText(tr, md.get(), x + w - 7 - tr.getWidth(md.get()), y + 7, Theme.ACCENT, false);
        } else if (s instanceof ColorSetting cs) {
            ctx.drawText(tr, s.name, x + 7, y + 3, Theme.TEXT_DIM, false);
            ctx.fill(x + w - 7 - 18, y + 2, x + w - 7, y + 11, 0xFF000000);
            ctx.fill(x + w - 7 - 17, y + 3, x + w - 8, y + 10, 0xFF000000 | cs.get());
            int bx = x + 7, bw = w - 14, by = y + 14;
            for (int i = 0; i < bw; i++) {
                ctx.fill(bx + i, by, bx + i + 1, by + 5, 0xFF000000 | ColorSetting.barColor(i / (float) Math.max(1, bw - 1)));
            }
        }
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (listeningBind != null) {
            if (button >= 2) {
                listeningBind.set(KeybindSetting.MOUSE_BASE + button);
                stopListening();
                return true;
            }
            stopListening();
        }
        if (mx < rx || mx >= rx + rw || my < ry || my >= ry + rh) return false;
        for (Hit h : hits) {
            if (!h.in(mx, my)) continue;
            if (h.setting == null) {
                if (button == 0) h.module.toggle();
                else if (button == 1 && !h.module.getVisibleSettings().isEmpty()) {
                    expanded = expanded == h.module ? null : h.module;
                }
            } else if (h.setting instanceof BoolSetting b) {
                b.toggle();
            } else if (h.setting instanceof KeybindSetting kb) {
                kb.listening = true;
                listeningBind = kb;
            } else if (h.setting instanceof ButtonSetting bt) {
                bt.action.run();
            } else if (h.setting instanceof ModeSetting md) {
                md.cycle();
            } else if (h.setting instanceof ColorSetting cs) {
                draggingColor = cs;
                dragX = h.x + 7;
                dragW = h.w - 14;
                updateSlider(mx);
            } else if (h.setting instanceof NumberSetting n) {
                dragging = n;
                dragX = h.x + 7;
                dragW = h.w - 14;
                updateSlider(mx);
            }
            return true;
        }
        return false;
    }

    private void updateSlider(double mx) {
        if (draggingColor != null) {
            draggingColor.setFromBar((float) Math.max(0, Math.min(1, (mx - dragX) / dragW)));
            return;
        }
        if (dragging == null) return;
        double t = Math.max(0, Math.min(1, (mx - dragX) / dragW));
        dragging.set(dragging.min + t * (dragging.max - dragging.min));
    }

    public boolean mouseDragged(double mx) {
        if (dragging != null || draggingColor != null) { updateSlider(mx); return true; }
        return false;
    }

    public void mouseReleased() {
        dragging = null;
        draggingColor = null;
    }

    public void scroll(double vertical) { scroll -= vertical * 20; }

    /** Назначение клавиши для KeybindSetting. true — клавиша поглощена. */
    public boolean keyPressed(int keyCode) {
        if (listeningBind == null) return false;
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) listeningBind.set(KeybindSetting.NONE);
        else if (keyCode != GLFW.GLFW_KEY_ESCAPE) listeningBind.set(keyCode);
        stopListening();
        return true;
    }
}
