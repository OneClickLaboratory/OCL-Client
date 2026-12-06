package dev.ocl.client.gui;

import dev.ocl.client.module.misc.ChestDb;
import dev.ocl.client.module.misc.ChestSearchModule;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Окно поиска предметов по запомненным контейнерам. */
public class ChestSearchScreen extends OclScreen {
    private static final int ROWS = 10;

    private record Row(ChestDb.Rec rec, int count, double dist) {}

    private EditBox field;
    private final List<Row> rows = new ArrayList<>();
    private final List<int[]> rects = new ArrayList<>();
    private String query = "";

    public ChestSearchScreen() {
        super(Component.literal("Поиск по сундукам"));
        ChestSearchModule m = ChestSearchModule.INSTANCE;
        if (m != null) query = m.highlight;
    }

    private void refresh() {
        rows.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        for (ChestDb.Rec r : ChestDb.current()) {
            int n = ChestDb.count(r, query);
            if (n <= 0) continue;
            double d = Math.sqrt(mc.player.distanceToSqr(r.x + 0.5, r.y + 0.5, r.z + 0.5));
            rows.add(new Row(r, n, d));
        }
        rows.sort(Comparator.comparingDouble(Row::dist));
    }

    @Override
    protected void init() {
        int w = Math.min(width - 20, 380);
        int x0 = (width - w) / 2;
        field = new EditBox(font, x0, 30, w, 18, Component.literal("Предмет"));
        field.setMaxLength(64);
        field.setValue(query);
        field.setResponder(s -> { query = s; refresh(); });
        addRenderableWidget(field);
        setInitialFocus(field);
        int by = 52 + ROWS * 22 + 8;
        addRenderableWidget(Button.builder(Component.literal("Подсветить все"), b -> {
            ChestSearchModule m = ChestSearchModule.INSTANCE;
            if (m != null) m.highlight = query;
        }).bounds(x0, by, 110, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Сбросить"), b -> {
            ChestSearchModule m = ChestSearchModule.INSTANCE;
            if (m != null) { m.highlight = ""; m.pinned.clear(); }
        }).bounds(x0 + 116, by, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                .bounds(x0 + w - 80, by, 80, 20).build());
        refresh();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 380);
        int x0 = (width - w) / 2;
        ctx.text(font, getTitle(), x0, 12, Theme.TEXT, true);
        int total = ChestDb.current().size();
        String info = "Известно контейнеров: " + total + " · найдено: " + rows.size();
        ctx.text(font, info, x0 + w - font.width(info), 12, Theme.TEXT_DIM, false);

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
            ctx.text(font, pos + "  ·  " + (int) r.dist + " м", x0 + 6, y + 2, Theme.TEXT, false);
            String s = ChestDb.summary(r.rec, query, 3);
            ctx.text(font, font.plainSubstrByWidth(s, w - 12), x0 + 6, y + 11, Theme.TEXT_DIM, false);
            rects.add(new int[]{x0, y, w, 20, i});
            y += 22;
        }
        if (rows.isEmpty()) {
            ctx.text(font, total == 0 ? "Открой пару сундуков — они запомнятся" : "Ничего не найдено",
                    x0 + 6, 58, Theme.TEXT_DIM, false);
        } else if (rows.size() > ROWS) {
            ctx.text(font, "…и ещё " + (rows.size() - ROWS), x0, y, Theme.TEXT_DIM, false);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (super.mouseClicked(oclClick, oclDbl)) return true;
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
