package dev.ocl.client.resourcepack;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.pack.ResourcePackOrganizer;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;

/** Вопрос при включении папки: просто применить сверху или заменить всё текущее. */
public class FolderApplyScreen extends Screen {
    private final Screen parent;
    private final ResourcePackOrganizer organizer;
    private final String packName;

    public FolderApplyScreen(Screen parent, ResourcePackOrganizer organizer, String packName) {
        super(Text.literal("Папка ресурспаков"));
        this.parent = parent;
        this.organizer = organizer;
        this.packName = packName;
    }

    private void apply(boolean replace) {
        if (replace) {
            for (ResourcePackOrganizer.Pack p : organizer.getEnabledPacks().toList()) p.disable();
        }
        organizer.getDisabledPacks().filter(p -> packName.equals(p.getName())).forEach(ResourcePackOrganizer.Pack::enable);
        back();
    }

    private void back() { client.setScreen(parent); }

    @Override
    protected void init() {
        int w = 220, x = width / 2 - w / 2, y = height / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("Применить"), b -> apply(false)).dimensions(x, y, w, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Заменить и перенести"), b -> apply(true)).dimensions(x, y + 24, w, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Отмена"), b -> back()).dimensions(x, y + 48, w, 20).build());
    }

    @Override
    public void render(net.minecraft.client.gui.DrawContext ctx, int mx, int my, float delta) {
        super.renderBackground(ctx, mx, my, delta);
        String t = "Папка: " + ResourcePackFolderHelper.title(packName);
        ctx.drawCenteredTextWithShadow(textRenderer, t, width / 2, height / 2 - 30, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, "Что сделать с ресурспаками?", width / 2, height / 2 - 18, 0xFFAAAAAA);
        super.render(ctx, mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { back(); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Поле ввода имени новой папки в resourcepacks. */
    public static class NewFolder extends Screen {
        private final Screen parent;
        private final Path dir;
        private net.minecraft.client.gui.widget.TextFieldWidget field;
        private String error = "";

        public NewFolder(Screen parent, Path dir) {
            super(Text.literal("Новая папка"));
            this.parent = parent;
            this.dir = dir;
        }

        @Override
        protected void init() {
            int w = Math.min(240, width - 40);
            field = new net.minecraft.client.gui.widget.TextFieldWidget(textRenderer, width / 2 - w / 2, height / 2 - 20, w, 20, Text.literal("Имя папки"));
            field.setMaxLength(48);
            field.setFocused(true);
            addSelectableChild(field);
            addDrawableChild(ButtonWidget.builder(Text.literal("Создать"), b -> create()).dimensions(width / 2 - w / 2, height / 2 + 8, w, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Отмена"), b -> client.setScreen(parent)).dimensions(width / 2 - w / 2, height / 2 + 32, w, 20).build());
        }

        private void create() {
            String name = ResourcePackFolderHelper.sanitize(field.getText());
            if (name.isEmpty()) { error = "Введи название (буквы, цифры, пробел, - и _)"; return; }
            try {
                Files.createDirectory(dir.resolve(name));
                client.setScreen(parent);
            } catch (Exception e) {
                error = "Не удалось создать: " + e.getMessage();
            }
        }

        @Override
        public void render(net.minecraft.client.gui.DrawContext ctx, int mx, int my, float delta) {
            super.renderBackground(ctx, mx, my, delta);
            ctx.drawCenteredTextWithShadow(textRenderer, "Новая папка в resourcepacks", width / 2, height / 2 - 40, 0xFFFFFFFF);
            if (!error.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(error, width - 20), width / 2, height / 2 + 58, 0xFFFF5555);
            super.render(ctx, mx, my, delta);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) { client.setScreen(parent); return true; }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { create(); return true; }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }
}
