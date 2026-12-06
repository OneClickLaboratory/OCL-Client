package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.PackFolders;
import dev.ocl.client.util.Toasts;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Вопрос: просто применить паки из папки или заменить текущие и перенести файлы. */
public class ApplyModeScreen extends OclScreen {
    private final Screen parent;
    private final List<Path> packs;

    public ApplyModeScreen(Screen parent, List<Path> packs) {
        super(Component.literal("Применить ресурспаки"));
        this.parent = parent;
        this.packs = packs;
    }

    @Override
    protected void init() {
        int cx = width / 2, y = height / 2 + 14;
        addRenderableWidget(Button.builder(Component.literal("Просто применить"), b -> run(false))
                .bounds(cx - 105, y, 210, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Заменить и перенести"), b -> run(true))
                .bounds(cx - 105, y + 24, 210, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Отмена"), b -> onClose())
                .bounds(cx - 105, y + 54, 210, 20).build());
    }

    private void run(boolean replace) {
        int failed = PackFolders.apply(packs, replace);
        Toasts.push(failed == 0 ? "Паков применено: " + packs.size() : "Применено с ошибками: " + failed + " не удалось");
        if (minecraft != null) Mc26.setScreen(null);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        int cx = width / 2, y = height / 2 - 62;
        ctx.centeredText(font, "Паков: " + packs.size(), cx, y, Theme.TEXT);
        ctx.centeredText(font, "Просто применить — включить поверх текущих,", cx, y + 16, Theme.TEXT_DIM);
        ctx.centeredText(font, "файлы копируются в resourcepacks.", cx, y + 27, Theme.TEXT_DIM);
        ctx.centeredText(font, "Заменить и перенести — выключить текущие паки,", cx, y + 43, Theme.TEXT_DIM);
        ctx.centeredText(font, "перенести файлы в resourcepacks и включить только их.", cx, y + 54, Theme.TEXT_DIM);
    }

    @Override
    public void onClose() { if (minecraft != null) Mc26.setScreen(parent); }
}
