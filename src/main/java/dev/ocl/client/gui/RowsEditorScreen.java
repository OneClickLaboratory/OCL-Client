package dev.ocl.client.gui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.List;

/** Универсальный редактор таблицы строк (макросы, автоответы, игнор-лист, спам-фразы). */
public class RowsEditorScreen extends OclScreen {
    private static final int PER = 8;

    private final Screen parent;
    private final String hint;
    private final String[] headers;
    private final List<String[]> rows;
    private final Runnable onSave;
    private int page;

    public RowsEditorScreen(Screen parent, String title, String hint, String[] headers, List<String[]> rows, Runnable onSave) {
        super(Text.literal(title));
        this.parent = parent;
        this.hint = hint;
        this.headers = headers;
        this.rows = rows;
        this.onSave = onSave;
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            if (r.length != headers.length) {
                String[] n = new String[headers.length];
                for (int c = 0; c < n.length; c++) n[c] = c < r.length && r[c] != null ? r[c] : "";
                rows.set(i, n);
            }
        }
    }

    @Override
    protected void init() {
        int pages = Math.max(1, (rows.size() + PER - 1) / PER);
        page = Math.max(0, Math.min(page, pages - 1));
        int w = Math.min(width - 20, 420);
        int x0 = (width - w) / 2;
        int colW = (w - 24) / headers.length;
        int y = 52;
        for (int i = 0; i < PER; i++) {
            int idx = page * PER + i;
            if (idx >= rows.size()) break;
            String[] row = rows.get(idx);
            for (int c = 0; c < headers.length; c++) {
                int cc = c;
                TextFieldWidget f = new TextFieldWidget(textRenderer, x0 + c * colW, y, colW - 4, 16, Text.empty());
                f.setMaxLength(256);
                f.setText(row[c]);
                f.setChangedListener(s -> row[cc] = s);
                addDrawableChild(f);
            }
            addDrawableChild(ButtonWidget.builder(Text.literal("×"), b -> { rows.remove(row); clearAndInit(); })
                    .dimensions(x0 + w - 20, y - 1, 20, 18).build());
            y += 22;
        }
        int by = 52 + PER * 22 + 6;
        addDrawableChild(ButtonWidget.builder(Text.literal("+ Добавить"), b -> {
            rows.add(new String[headers.length].clone());
            String[] r = rows.get(rows.size() - 1);
            for (int c = 0; c < r.length; c++) r[c] = "";
            page = (rows.size() - 1) / PER;
            clearAndInit();
        }).dimensions(x0, by, 90, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("◀"), b -> { page--; clearAndInit(); })
                .dimensions(x0 + 96, by, 24, 20).build()).active = page > 0;
        addDrawableChild(ButtonWidget.builder(Text.literal("▶"), b -> { page++; clearAndInit(); })
                .dimensions(x0 + 124, by, 24, 20).build()).active = page < pages - 1;
        addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), b -> close())
                .dimensions(x0 + w - 90, by, 90, 20).build());
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 420);
        int x0 = (width - w) / 2;
        int colW = (w - 24) / headers.length;
        ctx.drawText(textRenderer, getTitle(), x0, 12, Theme.TEXT, true);
        ctx.drawText(textRenderer, hint, x0, 26, Theme.TEXT_DIM, false);
        for (int c = 0; c < headers.length; c++) ctx.drawText(textRenderer, headers[c], x0 + c * colW, 40, Theme.TEXT_DIM, false);
        int pages = Math.max(1, (rows.size() + PER - 1) / PER);
        String pg = (page + 1) + " / " + pages;
        ctx.drawText(textRenderer, pg, x0 + 156, 52 + PER * 22 + 12, Theme.TEXT_DIM, false);
    }

    @Override
    public void close() {
        onSave.run();
        if (client != null) client.setScreen(parent);
    }
}
