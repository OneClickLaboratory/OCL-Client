package dev.ocl.client.gui;

import dev.ocl.client.module.misc.ChestDb;
import dev.ocl.client.module.misc.ChestSearchModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Окно поиска предметов по запомненным контейнерам. */
public class ChestSearchScreen extends OclScreen {
    private static final int ROWS = 10;

    private record Row(ChestDb.Rec rec, int count, double dist) {}

    private TextFieldWidget field;
    private final List<Row> rows = new ArrayList<>();
    private final List<int[]> rects = new ArrayList<>();
    private String query = "";

    public ChestSearchScreen() {
        super(Text.literal("Поиск по сундукам"));
        ChestSearchModule m = ChestSearchModule.INSTANCE;
        if (m != null) query = m.highlight;
    }

    private void refresh() {
        rows.clear();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        for (ChestDb.Rec r : ChestDb.current()) {
            int n = ChestDb.count(r, query);
            if (n <= 0) continue;
            double d = Math.sqrt(mc.player.squaredDistanceTo(r.x + 0.5, r.y + 0.5, r.z + 0.5));
            rows.add(new Row(r, n, d));
        }
        rows.sort(Comparator.comparingDouble(Row::dist));
    }

    @Override
    protected void init() {
        int w = Math.min(width - 20, 380);
        int x0 = (width - w) / 2;
        field = new TextFieldWidget(textRenderer, x0, 30, w, 18, Text.literal("Предмет"));
        field.setMaxLength(64);
        field.setText(query);
        field.setChangedListener(s -> { query = s; refresh(); });
        addDrawableChild(field);
        setInitialFocus(field);
        int by = 52 + ROWS * 22 + 8;
        addDrawableChild(ButtonWidget.builder(Text.literal("Подсветить все"), b -> {
            ChestSearchModule m = ChestSearchModule.INSTANCE;
            if (m != null) m.highlight = query;
        }).dimensions(x0, by, 110, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Сбросить"), b -> {
            ChestSearchModule m = ChestSearchModule.INSTANCE;
            if (m != null) { m.highlight = ""; m.pinned.clear(); }
        }).dimensions(x0 + 116, by, 80, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Закрыть"), b -> close())
                .dimensions(x0 + w - 80, by, 80, 20).build());
        refresh();
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 380);
        int x0 = (width - w) / 2;
        ctx.drawText(textRenderer, getTitle(), x0, 12, Theme.TEXT, true);
        int total = ChestDb.current().size();
        String info = "Известно контейнеров: " + total + " · найдено: " + rows.size();
        ctx.drawText(textRenderer, info, x0 + w - textRenderer.getWidth(info), 12, Theme.TEXT_DIM, false);

        rects.clear();
        ChestSearchModule m = ChestSearchModule.INSTANCE;
        int y = 52;
        for (int i = 0; i < Math.min(ROWS, rows.size()); i++) {
            Row r = rows.get(i);
            boolean pinned = m != null && m.pinned.contains(r.rec.key());
            boolean hov = mouseX >= x0 && mouseX < x0 + w && mouseY >= y && mouseY < y + 20;
            ctx.fill(x0, y, x0 + w, y + 20, pinned ? 0xFF2A3A55 : hov ? Theme.CARD_HI : Theme.CARD);
            if (pinned) ctx.fill(x0, y, x0 + 2, y + 20, Theme.ACCENT);
            String pos = r.rec.x + " " + r.rec.y + " " + r.rec.z + (r.rec.two ? " (двойной)" : "");
            ctx.drawText(textRenderer, pos + "  ·  " + (int) r.dist + " м", x0 + 6, y + 2, Theme.TEXT, false);
            String s = ChestDb.summary(r.rec, query, 3);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(s, w - 12), x0 + 6, y + 11, Theme.TEXT_DIM, false);
            rects.add(new int[]{x0, y, w, 20, i});
            y += 22;
        }
        if (rows.isEmpty()) {
            ctx.drawText(textRenderer, total == 0 ? "Открой пару сундуков — они запомнятся" : "Ничего не найдено",
                    x0 + 6, 58, Theme.TEXT_DIM, false);
        } else if (rows.size() > ROWS) {
            ctx.drawText(textRenderer, "…и ещё " + (rows.size() - ROWS), x0, y, Theme.TEXT_DIM, false);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        ChestSearchModule m = ChestSearchModule.INSTANCE;
        if (m == null) return false;
        for (int[] r : rects) {
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                String key = rows.get(r[4]).rec.key();
                if (!m.pinned.remove(key)) m.pinned.add(key);
                return true;
            }
        }
        return false;
    }
}
