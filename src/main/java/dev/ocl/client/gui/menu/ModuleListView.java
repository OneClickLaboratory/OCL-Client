package dev.ocl.client.gui.menu;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.misc.MenuSoundsModule;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.util.KeyConflicts;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Список функций в две колонки: карточка = название + переключатель.
 * ЛКМ по карточке включает/выключает функцию, ПКМ открывает окно настроек этой функции.
 */
public final class ModuleListView {
    private static final int HEADER = 20, ROW = 22, GAP = 6, PICK_H = 80, BAR_W = 12;

    private record Hit(int x, int y, int w, int h, Module module, Setting setting) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private Module detail;
    private NumberSetting dragging;
    private ColorSetting openColor;
    private final float[] hsv = {0f, 1f, 1f};
    private int pickMode; // 0 нет, 1 квадрат, 2 полоса оттенков
    private int pickX, pickY, pickW, pickH;
    private KeybindSetting listeningBind;
    private TextSetting editingText;
    private String bindNote;
    private long bindNoteUntil;
    private double scroll;
    private int dragX, dragW;
    private int rx, ry, rw, rh;

    public void reset() {
        detail = null;
        openColor = null;
        pickMode = 0;
        scroll = 0;
        stopListening();
        stopEditing();
    }

    public boolean inDetail() { return detail != null; }

    public void closeDetail() {
        bindNote = null;
        detail = null;
        openColor = null;
        pickMode = 0;
        scroll = 0;
        stopListening();
        stopEditing();
    }

    /** После назначения клавиши показывает, чем она уже занята (клавиша всё равно назначается). */
    private void noteConflict(KeybindSetting kb) {
        bindNote = KeyConflicts.warning(kb.get(), kb);
        bindNoteUntil = System.currentTimeMillis() + 6000;
    }

    private void drawBindNote(DrawContext ctx, TextRenderer tr, int cx, int cy, int cw, int ch) {
        if (bindNote == null) return;
        if (System.currentTimeMillis() > bindNoteUntil) { bindNote = null; return; }
        int h = 14;
        int y = cy + ch - h;
        ctx.fill(cx, y, cx + cw, y + h, 0xE0201A10);
        ctx.fill(cx, y, cx + 2, y + h, 0xFFFFB347);
        ctx.drawText(tr, tr.trimToWidth(bindNote, cw - 12), cx + 7, y + 3, 0xFFFFB347, false);
    }

    public boolean isEditing() { return editingText != null; }

    public void stopEditing() {
        if (editingText != null) editingText.editing = false;
        editingText = null;
    }

    public void stopListening() {
        if (listeningBind != null) listeningBind.listening = false;
        listeningBind = null;
    }

    private int cardHeight(Module m) {
        return HEADER;
    }

    public void render(DrawContext ctx, TextRenderer tr, List<Module> list, int cx, int cy, int cw, int ch,
                       int mx, int my, String emptyText) {
        rx = cx; ry = cy; rw = cw; rh = ch;
        hits.clear();
        if (detail != null) {
            renderDetail(ctx, tr, cx, cy, cw, ch, mx, my);
            return;
        }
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
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(hov ? Theme.CARD_HI : Theme.CARD));
        ctx.drawText(tr, m.name, x + 7, y + 6, m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
        drawToggle(ctx, x + w - 25, y + 6, m.isEnabled());
        hits.add(new Hit(x, y, w, HEADER, m, null));

    }

    private static final int DETAIL_HEAD = 40;

    private void renderDetail(DrawContext ctx, TextRenderer tr, int cx, int cy, int cw, int ch, int mx, int my) {
        Module m = detail;
        boolean backHov = mx >= cx && mx < cx + 58 && my >= cy && my < cy + 16;
        Render2D.round(ctx, cx, cy, 58, 16, MenuBackground.panel(backHov ? Theme.CARD_HI : Theme.CARD));
        ctx.drawText(tr, "‹ Назад", cx + 8, cy + 4, Theme.TEXT, false);
        ctx.drawText(tr, Text.literal(m.name).formatted(net.minecraft.util.Formatting.BOLD), cx + 68, cy + 4,
                m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
        drawToggle(ctx, cx + cw - 22, cy + 4, m.isEnabled());
        List<OrderedText> lines = tr.wrapLines(Text.literal(m.description), cw - 4);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            ctx.drawText(tr, lines.get(i), cx + 2, cy + 20 + i * 9, 0xFF6E6E78, false);
        }

        List<Setting> list = m.getVisibleSettings();
        int top = cy + DETAIL_HEAD;
        int view = ch - DETAIL_HEAD;
        int total = 0;
        for (Setting q : list) total += rowHeight(q) + 2;
        scroll = Math.max(0, Math.min(Math.max(0, total - view), scroll));
        ctx.enableScissor(cx, top, cx + cw, cy + ch);
        if (list.isEmpty()) ctx.drawText(tr, "У этой функции нет настроек.", cx + 4, top + 6, Theme.TEXT_DIM, false);
        int y = top - (int) scroll;
        for (Setting s : list) {
            int rh = rowHeight(s);
            if (y + rh > top && y < cy + ch) {
                Render2D.round(ctx, cx, y, cw, rh, MenuBackground.panel(Theme.CARD));
                drawSetting(ctx, tr, s, cx, y, cw);
                if (s == openColor) drawPalette(ctx, cx, y, cw);
                hits.add(new Hit(cx, y, cw, rh, m, s));
            }
            y += rh + 2;
        }
        ctx.disableScissor();
        drawBindNote(ctx, tr, cx, cy, cw, ch);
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
        } else if (s instanceof TextSetting ts) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            int bw = Math.max(70, w / 2), bx = x + w - 7 - bw;
            ctx.fill(bx, y + 3, bx + bw, y + 19, ts.editing ? Theme.ACCENT : 0xFF000000);
            ctx.fill(bx + 1, y + 4, bx + bw - 1, y + 18, Theme.OFF);
            String shown = ts.get();
            boolean caret = ts.editing && (System.currentTimeMillis() / 500) % 2 == 0;
            if (caret) shown += "_";
            while (shown.length() > 1 && tr.getWidth(shown) > bw - 8) shown = shown.substring(1);
            ctx.drawText(tr, shown, bx + 4, y + 7, ts.editing ? Theme.TEXT : Theme.ACCENT, false);
        } else if (s instanceof ModeSetting md) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            ctx.drawText(tr, md.get(), x + w - 7 - tr.getWidth(md.get()), y + 7, Theme.ACCENT, false);
        } else if (s instanceof ColorSetting cs) {
            ctx.drawText(tr, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            String hex = String.format(Locale.ROOT, "#%06X", cs.get());
            ctx.drawText(tr, hex, x + w - 7 - 26 - 6 - tr.getWidth(hex), y + 7, 0xFF6E6E78, false);
            ctx.fill(x + w - 7 - 26, y + 4, x + w - 7, y + 18, s == openColor ? Theme.ACCENT : 0xFF000000);
            ctx.fill(x + w - 7 - 25, y + 5, x + w - 8, y + 17, 0xFF000000 | cs.get());
        }
    }

    private int rowHeight(Setting s) { return ROW + (s == openColor ? PICK_H + 8 : 0); }

    private void drawPalette(DrawContext ctx, int x, int y, int w) {
        pickX = x + 7;
        pickY = y + ROW + 2;
        pickW = w - 14 - BAR_W - 6;
        pickH = PICK_H;
        // квадрат: насыщенность слева→направо, яркость сверху→вниз
        for (int i = 0; i < pickW; i += 2) {
            float sat = i / (float) Math.max(1, pickW - 1);
            int top = 0xFF000000 | (MathHelper.hsvToRgb(hsv[0], sat, 1f) & 0xFFFFFF);
            ctx.fillGradient(pickX + i, pickY, Math.min(pickX + pickW, pickX + i + 2), pickY + pickH, top, 0xFF000000);
        }
        int mx = pickX + Math.round(hsv[1] * (pickW - 1));
        int my = pickY + Math.round((1f - hsv[2]) * (pickH - 1));
        ctx.fill(mx - 3, my - 3, mx + 4, my + 4, 0xFF000000);
        ctx.fill(mx - 2, my - 2, mx + 3, my + 3, 0xFFFFFFFF);
        ctx.fill(mx - 1, my - 1, mx + 2, my + 2, 0xFF000000 | cur());
        // полоса оттенков
        int bx = pickX + pickW + 6;
        for (int i = 0; i < 6; i++) {
            int y1 = pickY + i * pickH / 6, y2 = pickY + (i + 1) * pickH / 6;
            int c1 = 0xFF000000 | (MathHelper.hsvToRgb(i / 6f, 1f, 1f) & 0xFFFFFF);
            int c2 = 0xFF000000 | (MathHelper.hsvToRgb((i + 1) / 6f, 1f, 1f) & 0xFFFFFF);
            ctx.fillGradient(bx, y1, bx + BAR_W, y2, c1, c2);
        }
        int hy = pickY + Math.round(hsv[0] * (pickH - 1));
        ctx.fill(bx - 2, hy - 1, bx + BAR_W + 2, hy + 2, 0xFF000000);
        ctx.fill(bx - 1, hy, bx + BAR_W + 1, hy + 1, 0xFFFFFFFF);
    }

    private int cur() { return MathHelper.hsvToRgb(hsv[0], hsv[1], hsv[2]) & 0xFFFFFF; }

    private static float[] toHsv(int rgb) {
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        float h = 0;
        if (d > 0) {
            if (max == r) h = ((g - b) / d) % 6f;
            else if (max == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            h /= 6f;
            if (h < 0) h += 1f;
        }
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }

    private void applyPick(double mx, double my) {
        if (openColor == null) return;
        if (pickMode == 1) {
            hsv[1] = (float) Math.max(0, Math.min(1, (mx - pickX) / Math.max(1, pickW - 1)));
            hsv[2] = 1f - (float) Math.max(0, Math.min(1, (my - pickY) / Math.max(1, pickH - 1)));
        } else if (pickMode == 2) {
            hsv[0] = (float) Math.max(0, Math.min(0.999, (my - pickY) / Math.max(1, pickH - 1)));
        } else return;
        openColor.set(cur());
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (listeningBind != null) {
            if (button >= 2) {
                listeningBind.set(KeybindSetting.MOUSE_BASE + button);
                noteConflict(listeningBind);
                stopListening();
                return true;
            }
            stopListening();
        }
        if (editingText != null) stopEditing();
        if (mx < rx || mx >= rx + rw || my < ry || my >= ry + rh) return false;
        if (detail != null) {
            if (my < ry + DETAIL_HEAD) {
                if (button == 0 && mx < rx + 58 && my < ry + 16) closeDetail();
                else if (button == 0 && mx >= rx + rw - 24 && my < ry + 16) toggle(detail);
                else if (button == 1) closeDetail();
                return true;
            }
            if (button != 0) {
                closeDetail();
                return true;
            }
        }
        for (Hit h : hits) {
            if (!h.in(mx, my)) continue;
            if (h.setting == null) {
                if (button == 0) toggle(h.module);
                else if (button == 1) {
                    MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                    detail = h.module;
                    scroll = 0;
                }
            } else if (h.setting instanceof BoolSetting b) {
                MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                b.toggle();
            } else if (h.setting instanceof KeybindSetting kb) {
                kb.listening = true;
                listeningBind = kb;
            } else if (h.setting instanceof TextSetting ts) {
                ts.editing = true;
                editingText = ts;
            } else if (h.setting instanceof ButtonSetting bt) {
                MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                bt.action.run();
            } else if (h.setting instanceof ModeSetting md) {
                MenuSoundsModule.fire(MenuSounds.Action.CLICK);
                md.cycle();
            } else if (h.setting instanceof ColorSetting cs) {
                if (cs == openColor && my >= h.y + ROW) {
                    int bx = pickX + pickW + 6;
                    if (mx >= bx - 2) pickMode = 2;
                    else if (mx >= pickX - 2) pickMode = 1;
                    applyPick(mx, my);
                } else if (button == 0) {
                    if (cs == openColor) openColor = null;
                    else {
                        openColor = cs;
                        float[] v = toHsv(cs.get());
                        hsv[0] = v[0]; hsv[1] = v[1]; hsv[2] = v[2];
                    }
                }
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

    private static void toggle(Module m) {
        m.toggle();
        MenuSoundsModule.fire(m.isEnabled() ? MenuSounds.Action.ENABLE : MenuSounds.Action.DISABLE);
    }

    private void updateSlider(double mx) {
        if (dragging == null) return;
        double t = Math.max(0, Math.min(1, (mx - dragX) / dragW));
        dragging.set(dragging.min + t * (dragging.max - dragging.min));
    }

    public boolean mouseDragged(double mx, double my) {
        if (pickMode != 0) { applyPick(mx, my); return true; }
        if (dragging != null) { updateSlider(mx); return true; }
        return false;
    }

    public void mouseReleased() {
        dragging = null;
        pickMode = 0;
    }

    public void scroll(double vertical) { scroll -= vertical * 20; }

    /** Назначение клавиши для KeybindSetting. true — клавиша поглощена. */
    public boolean keyPressed(int keyCode) {
        if (editingText != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                stopEditing();
            } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                String v = editingText.get();
                if (!v.isEmpty()) editingText.set(v.substring(0, v.length() - 1));
            } else if (keyCode == GLFW.GLFW_KEY_V && net.minecraft.client.gui.screen.Screen.hasControlDown()) {
                String clip = net.minecraft.client.MinecraftClient.getInstance().keyboard.getClipboard();
                if (clip != null) editingText.set(editingText.get() + clip.replaceAll("[\\r\\n]", ""));
            }
            return true;
        }
        if (listeningBind == null) return false;
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) listeningBind.set(KeybindSetting.NONE);
        else if (keyCode != GLFW.GLFW_KEY_ESCAPE) listeningBind.set(keyCode);
        noteConflict(listeningBind);
        stopListening();
        return true;
    }

    /** Ввод символов в текстовую настройку. true — символ поглощён. */
    public boolean charTyped(char chr) {
        if (editingText == null) return false;
        if (chr >= 32 && chr != 127) editingText.set(editingText.get() + chr);
        return true;
    }
}
