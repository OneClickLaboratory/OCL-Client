package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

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
        super(Component.literal(title));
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
                EditBox f = new EditBox(font, x0 + c * colW, y, colW - 4, 16, Component.empty());
                f.setMaxLength(256);
                f.setValue(row[c]);
                f.setResponder(s -> row[cc] = s);
                addRenderableWidget(f);
            }
            addRenderableWidget(Button.builder(Component.literal("×"), b -> { rows.remove(row); rebuildWidgets(); })
                    .bounds(x0 + w - 20, y - 1, 20, 18).build());
            y += 22;
        }
        int by = 52 + PER * 22 + 6;
        addRenderableWidget(Button.builder(Component.literal("+ Добавить"), b -> {
            rows.add(new String[headers.length].clone());
            String[] r = rows.get(rows.size() - 1);
            for (int c = 0; c < r.length; c++) r[c] = "";
            page = (rows.size() - 1) / PER;
            rebuildWidgets();
        }).bounds(x0, by, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("◀"), b -> { page--; rebuildWidgets(); })
                .bounds(x0 + 96, by, 24, 20).build()).active = page > 0;
        addRenderableWidget(Button.builder(Component.literal("▶"), b -> { page++; rebuildWidgets(); })
                .bounds(x0 + 124, by, 24, 20).build()).active = page < pages - 1;
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x0 + w - 90, by, 90, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 420);
        int x0 = (width - w) / 2;
        int colW = (w - 24) / headers.length;
        ctx.text(font, getTitle(), x0, 12, Theme.TEXT, true);
        ctx.text(font, hint, x0, 26, Theme.TEXT_DIM, false);
        for (int c = 0; c < headers.length; c++) ctx.text(font, headers[c], x0 + c * colW, 40, Theme.TEXT_DIM, false);
        int pages = Math.max(1, (rows.size() + PER - 1) / PER);
        String pg = (page + 1) + " / " + pages;
        ctx.text(font, pg, x0 + 156, 52 + PER * 22 + 12, Theme.TEXT_DIM, false);
    }

    @Override
    public void onClose() {
        onSave.run();
        if (minecraft != null) Mc26.setScreen(parent);
    }
}
