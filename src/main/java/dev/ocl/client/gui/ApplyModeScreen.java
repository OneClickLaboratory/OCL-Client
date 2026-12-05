package dev.ocl.client.gui;

import dev.ocl.client.util.PackFolders;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.nio.file.Path;
import java.util.List;

/** Вопрос: просто применить паки из папки или заменить текущие и перенести файлы. */
public class ApplyModeScreen extends OclScreen {
    private final Screen parent;
    private final List<Path> packs;

    public ApplyModeScreen(Screen parent, List<Path> packs) {
        super(Text.literal("Применить ресурспаки"));
        this.parent = parent;
        this.packs = packs;
    }

    @Override
    protected void init() {
        int cx = width / 2, y = height / 2 + 14;
        addDrawableChild(ButtonWidget.builder(Text.literal("Просто применить"), b -> run(false))
                .dimensions(cx - 105, y, 210, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Заменить и перенести"), b -> run(true))
                .dimensions(cx - 105, y + 24, 210, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Отмена"), b -> close())
                .dimensions(cx - 105, y + 54, 210, 20).build());
    }

    private void run(boolean replace) {
        int failed = PackFolders.apply(packs, replace);
        Toasts.push(failed == 0 ? "Паков применено: " + packs.size() : "Применено с ошибками: " + failed + " не удалось");
        if (client != null) client.setScreen(null);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int cx = width / 2, y = height / 2 - 62;
        ctx.drawCenteredTextWithShadow(textRenderer, "Паков: " + packs.size(), cx, y, Theme.TEXT);
        ctx.drawCenteredTextWithShadow(textRenderer, "Просто применить — включить поверх текущих,", cx, y + 16, Theme.TEXT_DIM);
        ctx.drawCenteredTextWithShadow(textRenderer, "файлы копируются в resourcepacks.", cx, y + 27, Theme.TEXT_DIM);
        ctx.drawCenteredTextWithShadow(textRenderer, "Заменить и перенести — выключить текущие паки,", cx, y + 43, Theme.TEXT_DIM);
        ctx.drawCenteredTextWithShadow(textRenderer, "перенести файлы в resourcepacks и включить только их.", cx, y + 54, Theme.TEXT_DIM);
    }

    @Override
    public void close() { if (client != null) client.setScreen(parent); }
}
