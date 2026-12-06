package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.PackFolders;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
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
        super(Component.literal("Папки ресурспаков"));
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
                addRenderableWidget(Button.builder(Component.literal(">  " + p.getFileName() + "   (" + n + ")"), b -> {
                    folder = p;
                    page = 0;
                    selected.clear();
                    rebuildWidgets();
                }).bounds(x0, y, w, 20).build());
            } else {
                addRenderableWidget(Button.builder(Component.literal(label(p)), b -> {
                    if (!selected.remove(p)) selected.add(p);
                    b.setMessage(Component.literal(label(p)));
                }).bounds(x0, y, w, 20).build());
            }
        }

        int by = 40 + PER * 22 + 6;
        Button prevB = addRenderableWidget(Button.builder(Component.literal("◀"), b -> { page--; rebuildWidgets(); })
                .bounds(x0, by, 24, 20).build());
        prevB.active = page > 0;
        Button nextB = addRenderableWidget(Button.builder(Component.literal("▶"), b -> { page++; rebuildWidgets(); })
                .bounds(x0 + 28, by, 24, 20).build());
        nextB.active = page < pages - 1;

        if (folder == null) {
            addRenderableWidget(Button.builder(Component.literal("Открыть папку resourcepacks"), b -> {
                try {
                    Mc26.openUri(PackFolders.root().toUri());
                } catch (Throwable t) {
                    Toasts.push("Не удалось открыть папку");
                }
            }).bounds(x0 + 58, by, 190, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                    .bounds(x0 + w - 100, by, 100, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal("Выбрать все"), b -> {
                selected.addAll(items);
                rebuildWidgets();
            }).bounds(x0 + 58, by, 90, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Назад"), b -> onClose())
                    .bounds(x0 + w - 100, by, 100, 20).build());
            int by2 = by + 24;
            addRenderableWidget(Button.builder(Component.literal("Применить выбранные"), b -> {
                if (selected.isEmpty()) { Toasts.push("Ничего не выбрано"); return; }
                Mc26.setScreen(new ApplyModeScreen(this, new ArrayList<>(selected)));
            }).bounds(x0, by2, w / 2 - 2, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Применить всю папку"), b -> {
                if (items.isEmpty()) { Toasts.push("В папке нет паков"); return; }
                Mc26.setScreen(new ApplyModeScreen(this, new ArrayList<>(items)));
            }).bounds(x0 + w / 2 + 2, by2, w / 2 - 2, 20).build());
        }
    }

    private String label(Path p) { return (selected.contains(p) ? "[x]  " : "[  ]  ") + p.getFileName(); }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 360);
        int x0 = (width - w) / 2;
        String title = folder == null ? "Папки в resourcepacks" : "Папка: " + folder.getFileName();
        ctx.text(font, title, x0, 12, Theme.TEXT, true);
        ctx.text(font, folder == null ? "Создай папку внутри resourcepacks и положи туда паки"
                : "Выбери паки или примени всю папку", x0, 26, Theme.TEXT_DIM, false);
        if (items.isEmpty()) {
            ctx.text(font, folder == null ? "Подпапок пока нет" : "В папке нет ресурспаков", x0, 46, Theme.TEXT_DIM, false);
        }
    }

    @Override
    public void onClose() {
        if (folder != null) {
            folder = null;
            page = 0;
            selected.clear();
            rebuildWidgets();
        } else if (minecraft != null) {
            Mc26.setScreen(parent);
        }
    }
}
