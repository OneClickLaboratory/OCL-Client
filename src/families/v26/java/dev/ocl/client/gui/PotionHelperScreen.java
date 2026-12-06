package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.PotionData;
import dev.ocl.client.util.PotionData.Info;
import dev.ocl.client.util.Render2D;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Рецепты зелий. Слева — список, справа — рецепт выбранного зелья, варианты (удлинить / усилить / взрывное / туманное)
 * и таблица: сколько секунд эффекта получит цель на разном расстоянии от точки падения взрывного зелья.
 */
public class PotionHelperScreen extends OclScreen {
    private static final double[] DISTANCES = {0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5};
    private static final int ROW_H = 22;

    private final Screen parent;
    private int sel;
    private double scroll;
    private int px, py, pw, ph, listX, listY, listW, listH;

    public PotionHelperScreen(Screen parent) {
        super(Component.literal("Potion Helper"));
        this.parent = parent;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        if (minecraft != null) Mc26.setScreen(parent);
    }

    @Override
    protected void init() {
        pw = Math.min(width - 10, 460);
        ph = Math.min(height - 10, 300);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        listX = px + 8;
        listY = py + 26;
        listW = 150;
        listH = ph - 26 - 34;
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                .bounds(px + pw / 2 - 50, py + ph - 26, 100, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    private double maxScroll() { return Math.max(0, PotionData.ALL.size() * ROW_H - listH); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        Font tr = font;
        ctx.fill(0, 0, width, height, 0x90000000);
        Render2D.round(ctx, px, py, pw, ph, Theme.bg());
        ctx.text(tr, "Potion Helper — рецепты зелий", px + 10, py + 9, Theme.TEXT, true);

        // список
        Render2D.round(ctx, listX, listY, listW, listH, Theme.sidebar());
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        ctx.enableScissor(listX, listY, listX + listW, listY + listH);
        int ry = listY - (int) scroll;
        for (int i = 0; i < PotionData.ALL.size(); i++) {
            Info p = PotionData.ALL.get(i);
            if (ry + ROW_H > listY && ry < listY + listH) {
                boolean hov = mx >= listX && mx < listX + listW && my >= Math.max(ry, listY) && my < Math.min(ry + ROW_H, listY + listH);
                if (i == sel) Render2D.round(ctx, listX + 2, ry + 1, listW - 4, ROW_H - 2, Theme.CARD_HI);
                else if (hov) Render2D.round(ctx, listX + 2, ry + 1, listW - 4, ROW_H - 2, Theme.CARD);
                ctx.item(new ItemStack(p.ingredient()), listX + 5, ry + 3);
                ctx.text(tr, p.name(), listX + 26, ry + 7, i == sel ? Theme.TEXT : 0xFFB4B4BE, false);
            }
            ry += ROW_H;
        }
        ctx.disableScissor();

        drawDetail(ctx, tr, PotionData.ALL.get(sel), listX + listW + 12, py + 26, px + pw - 10 - (listX + listW + 12));
        super.extractRenderState(ctx, mx, my, delta);
    }

    private void drawDetail(GuiGraphicsExtractor ctx, Font tr, Info p, int x, int y, int w) {
        ctx.text(tr, p.name(), x, y, Theme.TEXT, true);
        y += 15;

        // рецепт
        ctx.text(tr, "Варочная стойка:", x, y, Theme.TEXT_DIM, false);
        y += 11;
        ctx.item(new ItemStack(Items.POTION), x, y);
        ctx.text(tr, tr.plainSubstrByWidth(p.base(), w - 22), x + 20, y + 4, Theme.TEXT, false);
        y += 19;
        ctx.item(new ItemStack(p.ingredient()), x, y);
        ctx.text(tr, "+ " + p.ingName() + "  →  " + p.name(), x + 20, y + 4, Theme.ACCENT, false);
        y += 21;

        // варианты
        if (p.instant()) {
            ctx.text(tr, "+ Светящаяся пыль → уровень II", x, y, 0xFFB4B4BE, false);
            y += 11;
        } else {
            if (p.ext() > 0) { ctx.text(tr, "+ Редстоун → удлинённое: " + PotionData.time(p.ext()), x, y, 0xFFB4B4BE, false); y += 11; }
            if (p.strong() > 0) { ctx.text(tr, "+ Светящаяся пыль → уровень II: " + PotionData.time(p.strong()), x, y, 0xFFB4B4BE, false); y += 11; }
        }
        ctx.text(tr, "+ Порох → взрывное · + Дыхание дракона → туманное", x, y, 0xFFB4B4BE, false);
        y += 11;
        if (!p.note().isEmpty()) {
            ctx.text(tr, tr.plainSubstrByWidth(p.note(), w), x, y, Theme.TEXT_DIM, false);
            y += 11;
        }
        y += 6;

        // таблица
        ctx.text(tr, "Взрывное: радиус 4 бл. (по высоте ±2), сила = 1 − расстояние/4", x, y, Theme.TEXT_DIM, false);
        y += 11;
        ctx.text(tr, "Туманное: облако радиусом 3 бл., ~30 с, эффект 1/4 времени", x, y, Theme.TEXT_DIM, false);
        y += 15;

        int[] vals;
        String[] heads;
        if (p.instant()) {
            vals = new int[]{4, 8};
            heads = new String[]{"I", "II"};
            if (p.name().equals("Вред")) vals = new int[]{6, 12};
        } else {
            int n = 1 + (p.ext() > 0 ? 1 : 0) + (p.strong() > 0 ? 1 : 0);
            vals = new int[n];
            heads = new String[n];
            int k = 0;
            vals[k] = p.normal(); heads[k++] = "Обычное";
            if (p.ext() > 0) { vals[k] = p.ext(); heads[k++] = "Удлинённое"; }
            if (p.strong() > 0) { vals[k] = p.strong(); heads[k] = "II"; }
        }
        int c0 = x, c1 = x + 92, cw = Math.max(50, (w - 92 - 40) / vals.length);
        ctx.text(tr, "Расстояние", c0, y, Theme.TEXT_DIM, false);
        ctx.text(tr, "Сила", c1 - 0 + 0, y, Theme.TEXT_DIM, false);
        for (int i = 0; i < vals.length; i++) ctx.text(tr, heads[i], c1 + 40 + i * cw, y, Theme.TEXT_DIM, false);
        y += 11;
        ctx.fill(x, y - 1, x + w, y, 0x30FFFFFF);
        for (double d : DISTANCES) {
            if (y + 9 > py + ph - 30) break;
            double pow = PotionData.power(d);
            String dl = d == 0.0 ? "0 (прямое)" : String.format(Locale.ROOT, "%.1f бл.", d);
            int col = dev.ocl.client.util.Hud.ratioColor((float) pow);
            ctx.text(tr, dl, c0, y, Theme.TEXT, false);
            ctx.text(tr, Math.round(pow * 100) + "%", c1, y, col, false);
            for (int i = 0; i < vals.length; i++) {
                String cell;
                if (p.instant()) cell = (int) (pow * vals[i] + 0.5) + " HP";
                else {
                    int t = PotionData.ticks(vals[i], pow);
                    cell = t > 0 ? PotionData.time(t) : "—";
                }
                ctx.text(tr, cell, c1 + 40 + i * cw, y, col, false);
            }
            y += 11;
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (button == 0 && mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            int i = (int) ((my - listY + scroll) / ROW_H);
            if (i >= 0 && i < PotionData.ALL.size()) { sel = i; return true; }
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (mx >= listX && mx < listX + listW) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - v * ROW_H));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }
}
