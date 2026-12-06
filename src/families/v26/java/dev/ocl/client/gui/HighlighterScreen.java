package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.misc.HighlighterModule;
import dev.ocl.client.module.misc.HighlighterModule.Group;
import dev.ocl.client.util.BlockColors;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Настройка Highlighter: список групп (цвет + предметы). Клик по цвету — палитра справа,
 * «Предметы» — выбор предметов из полного списка, ✕ — удалить группу.
 */
public class HighlighterScreen extends OclScreen {
    private static final int ROW = 26;

    private final Screen parent;
    private int selected = -1;
    private int drag; // 1 — квадрат S/V, 2 — полоса оттенка
    private float hue, sat = 1f, val = 1f;
    private int listX, listY, listW, palX, palY, palS, barY;
    private double scroll;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();

    public HighlighterScreen(Screen parent) {
        super(Component.literal("Highlighter"));
        this.parent = parent;
    }

    private HighlighterModule mod() { return HighlighterModule.INSTANCE; }

    private List<Group> groups() { return mod().groups(); }

    @Override
    protected void init() {
        listW = Math.min(width - 40, 300);
        listX = Math.max(10, (width - listW - 130) / 2);
        listY = 36;
        palS = 100;
        palX = listX + listW + 14;
        palY = listY + 4;
        barY = palY + palS + 10;
        mod().changed(); // вернулись из выбора предметов — сохраняем
    }

    private void select(int i) {
        selected = i;
        if (i >= 0 && i < groups().size()) {
            int rgb = groups().get(i).rgb;
            float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
            float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            val = max;
            sat = max == 0 ? 0 : (max - min) / max;
            float h;
            if (max == min) h = hue;
            else if (max == r) h = ((g - b) / (max - min) / 6f + 1f) % 1f;
            else if (max == g) h = ((b - r) / (max - min) / 6f) + 1f / 3f;
            else h = ((r - g) / (max - min) / 6f) + 2f / 3f;
            hue = h;
        }
    }

    private void applyColor() {
        if (selected < 0 || selected >= groups().size()) return;
        groups().get(selected).rgb = BlockColors.hsv(hue, sat, val);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        extractBackground(ctx, mx, my, delta);
        hits.clear();
        if (drag == 1) {
            sat = clamp((mx - palX) / (float) palS);
            val = 1f - clamp((my - palY) / (float) palS);
            applyColor();
        } else if (drag == 2) {
            hue = clamp((mx - palX) / (float) palS) * 0.999f;
            applyColor();
        }

        ctx.centeredText(font, "Highlighter — цвета слотов", width / 2, 12, 0xFFFFFFFF);
        ctx.centeredText(font, "Слот с предметом из группы красится в цвет группы", width / 2, 24, 0xFF8A8A94);

        List<Group> gs = groups();
        int viewBottom = height - 40;
        int y = listY - (int) scroll;
        for (int i = 0; i < gs.size(); i++, y += ROW) {
            if (y + ROW < listY || y > viewBottom) continue;
            Group g = gs.get(i);
            Render2D.round(ctx, listX, y, listW, ROW - 3, i == selected ? 0xFF26262E : 0xFF1D1D23);
            final int idx = i;
            // цвет
            ctx.fill(listX + 4, y + 3, listX + 24, y + 21, 0xFF000000 | g.rgb);
            hits.add(new Hit(listX + 4, y + 3, 20, 18, () -> select(selected == idx ? -1 : idx)));
            // иконки предметов
            int ix = listX + 30, shown = 0;
            for (String id : g.items) {
                if (shown >= 8) break;
                Identifier ident = Identifier.tryParse(id);
                if (ident == null) continue;
                Item it = BuiltInRegistries.ITEM.getValue(ident);
                ctx.item(new ItemStack(it), ix, y + 4);
                ix += 17;
                shown++;
            }
            if (g.items.size() > 8) ctx.text(font, "+" + (g.items.size() - 8), ix + 2, y + 9, 0xFF8A8A94, false);
            if (g.items.isEmpty()) ctx.text(font, "нет предметов", listX + 30, y + 9, 0xFF6E6E78, false);
            // кнопки
            button(ctx, listX + listW - 84, y + 3, 56, 18, "Предметы", mx, my, () -> openItems(g));
            button(ctx, listX + listW - 24, y + 3, 20, 18, "✕", mx, my, () -> {
                gs.remove(idx);
                if (selected == idx) selected = -1; else if (selected > idx) selected--;
                mod().changed();
            });
        }
        if (gs.isEmpty()) ctx.text(font, "Групп нет — добавь первую кнопкой ниже", listX, listY + 6, 0xFF8A8A94, false);

        button(ctx, listX, height - 30, 110, 20, "+ Новая группа", mx, my, () -> {
            gs.add(new Group(0x4C8DFF));
            mod().changed();
            select(gs.size() - 1);
        });
        button(ctx, listX + listW - 80, height - 30, 80, 20, "Готово", mx, my, this::onClose);

        // палитра выбранной группы
        if (selected >= 0 && selected < gs.size()) {
            int step = 4;
            for (int i = 0; i < palS; i += step)
                for (int j = 0; j < palS; j += step)
                    ctx.fill(palX + i, palY + j, palX + i + step, palY + j + step, 0xFF000000 | BlockColors.hsv(hue, i / (float) palS, 1f - j / (float) palS));
            int px = palX + Math.round(sat * (palS - 1)), py = palY + Math.round((1f - val) * (palS - 1));
            ctx.fill(px - 3, py - 1, px + 4, py + 2, 0xFFFFFFFF);
            ctx.fill(px - 1, py - 3, px + 2, py + 4, 0xFFFFFFFF);
            for (int i = 0; i < palS; i++) ctx.fill(palX + i, barY, palX + i + 1, barY + 12, 0xFF000000 | BlockColors.hsv(i / (float) palS, 1f, 1f));
            int hx = palX + Math.round(hue * (palS - 1));
            ctx.fill(hx - 1, barY - 2, hx + 2, barY + 14, 0xFFFFFFFF);
            ctx.text(font, String.format("#%06X", gs.get(selected).rgb), palX, barY + 20, 0xFFFFFFFF, false);
        } else if (!gs.isEmpty()) {
            ctx.text(font, "Нажми на цвет группы,", palX, palY + 4, 0xFF8A8A94, false);
            ctx.text(font, "чтобы изменить его", palX, palY + 16, 0xFF8A8A94, false);
        }
    }

    private void button(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String t, int mx, int my, Runnable a) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? 0xFF4C8DFF : 0xFF26262E);
        ctx.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, 0xFFFFFFFF, false);
        hits.add(new Hit(x, y, w, h, a));
    }

    private void openItems(Group g) {
        Mc26.setScreen(new ItemPickerScreen(this, "Highlighter: выбери предметы", g.items, null));
    }

    private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (button == 0) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (h.in(mx, my)) { h.action().run(); return true; }
            }
            if (selected >= 0) {
                if (mx >= palX && mx < palX + palS && my >= palY && my < palY + palS) { drag = 1; return true; }
                if (mx >= palX && mx < palX + palS && my >= barY - 2 && my < barY + 14) { drag = 2; return true; }
            }
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (drag != 0) { drag = 0; mod().changed(); return true; }
        return super.mouseReleased(oclClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        double max = Math.max(0, groups().size() * ROW - (height - 40 - listY));
        scroll = Math.max(0, Math.min(max, scroll - v * 18));
        return true;
    }

    @Override
    public void onClose() {
        mod().changed();
        Mc26.setScreen(parent);
    }

    @Override
    public void removed() { mod().changed(); }
}
