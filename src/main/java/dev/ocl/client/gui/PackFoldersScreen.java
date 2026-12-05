package dev.ocl.client.gui;

import dev.ocl.client.util.PackFolders;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Папки внутри resourcepacks: открыть папку, выбрать паки из неё или применить всю папку. */
public class PackFoldersScreen extends OclScreen {
    private static final int PER = 8;

    private final Screen parent;
    private Path folder;
    private int page;
    private List<Path> items = new ArrayList<>();
    private final Set<Path> selected = new LinkedHashSet<>();

    public PackFoldersScreen(Screen parent) {
        super(Text.literal("Папки ресурспаков"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        items = folder == null ? PackFolders.folders() : PackFolders.packsIn(folder);
        int pages = Math.max(1, (items.size() + PER - 1) / PER);
        page = Math.max(0, Math.min(page, pages - 1));
        int w = Math.min(width - 20, 360);
        int x0 = (width - w) / 2;

        for (int i = 0; i < PER; i++) {
            int idx = page * PER + i;
            if (idx >= items.size()) break;
            Path p = items.get(idx);
            int y = 40 + i * 22;
            if (folder == null) {
                int n = PackFolders.packsIn(p).size();
                addDrawableChild(ButtonWidget.builder(Text.literal(">  " + p.getFileName() + "   (" + n + ")"), b -> {
                    folder = p;
                    page = 0;
                    selected.clear();
                    clearAndInit();
                }).dimensions(x0, y, w, 20).build());
            } else {
                addDrawableChild(ButtonWidget.builder(Text.literal(label(p)), b -> {
                    if (!selected.remove(p)) selected.add(p);
                    b.setMessage(Text.literal(label(p)));
                }).dimensions(x0, y, w, 20).build());
            }
        }

        int by = 40 + PER * 22 + 6;
        ButtonWidget prevB = addDrawableChild(ButtonWidget.builder(Text.literal("◀"), b -> { page--; clearAndInit(); })
                .dimensions(x0, by, 24, 20).build());
        prevB.active = page > 0;
        ButtonWidget nextB = addDrawableChild(ButtonWidget.builder(Text.literal("▶"), b -> { page++; clearAndInit(); })
                .dimensions(x0 + 28, by, 24, 20).build());
        nextB.active = page < pages - 1;

        if (folder == null) {
            addDrawableChild(ButtonWidget.builder(Text.literal("Открыть папку resourcepacks"), b -> {
                try {
                    Util.getOperatingSystem().open(PackFolders.root().toUri());
                } catch (Throwable t) {
                    Toasts.push("Не удалось открыть папку");
                }
            }).dimensions(x0 + 58, by, 190, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), b -> close())
                    .dimensions(x0 + w - 100, by, 100, 20).build());
        } else {
            addDrawableChild(ButtonWidget.builder(Text.literal("Выбрать все"), b -> {
                selected.addAll(items);
                clearAndInit();
            }).dimensions(x0 + 58, by, 90, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Назад"), b -> close())
                    .dimensions(x0 + w - 100, by, 100, 20).build());
            int by2 = by + 24;
            addDrawableChild(ButtonWidget.builder(Text.literal("Применить выбранные"), b -> {
                if (selected.isEmpty()) { Toasts.push("Ничего не выбрано"); return; }
                client.setScreen(new ApplyModeScreen(this, new ArrayList<>(selected)));
            }).dimensions(x0, by2, w / 2 - 2, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Применить всю папку"), b -> {
                if (items.isEmpty()) { Toasts.push("В папке нет паков"); return; }
                client.setScreen(new ApplyModeScreen(this, new ArrayList<>(items)));
            }).dimensions(x0 + w / 2 + 2, by2, w / 2 - 2, 20).build());
        }
    }

    private String label(Path p) { return (selected.contains(p) ? "[x]  " : "[  ]  ") + p.getFileName(); }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 360);
        int x0 = (width - w) / 2;
        String title = folder == null ? "Папки в resourcepacks" : "Папка: " + folder.getFileName();
        ctx.drawText(textRenderer, title, x0, 12, Theme.TEXT, true);
        ctx.drawText(textRenderer, folder == null ? "Создай папку внутри resourcepacks и положи туда паки"
                : "Выбери паки или примени всю папку", x0, 26, Theme.TEXT_DIM, false);
        if (items.isEmpty()) {
            ctx.drawText(textRenderer, folder == null ? "Подпапок пока нет" : "В папке нет ресурспаков", x0, 46, Theme.TEXT_DIM, false);
        }
    }

    @Override
    public void close() {
        if (folder != null) {
            folder = null;
            page = 0;
            selected.clear();
            clearAndInit();
        } else if (client != null) {
            client.setScreen(parent);
        }
    }
}
