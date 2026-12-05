package dev.ocl.client.gui;

import dev.ocl.client.util.Compat;

import dev.ocl.client.util.KeybindProfiles;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.List;

/** Экран пресетов клавиш: сохранить текущие бинды, применить или удалить пресет. */
public class KeybindProfilesScreen extends OclScreen {
    private static final int PER_PAGE = 6;
    private final Screen parent;
    private TextFieldWidget nameField;
    private int page;
    private String status = "";

    public KeybindProfilesScreen(Screen parent) {
        super(Text.literal("Профили биндов"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int top = 40;
        nameField = new TextFieldWidget(textRenderer, cx - 120, top, 150, 20, Text.literal("Название"));
        nameField.setMaxLength(32);
        nameField.setPlaceholder(Text.literal("Название пресета"));
        addDrawableChild(nameField);
        addDrawableChild(ButtonWidget.builder(Text.literal("Сохранить текущие"), b -> {
            if (KeybindProfiles.saveCurrent(nameField.getText())) {
                status = "Сохранено: " + nameField.getText().trim();
                nameField.setText("");
            } else {
                status = "Введите название";
            }
            rebuild();
        }).dimensions(cx + 34, top, 86, 20).build());

        List<String> names = KeybindProfiles.names();
        int pages = Math.max(1, (names.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        int y = top + 32;
        for (int i = page * PER_PAGE; i < Math.min(names.size(), (page + 1) * PER_PAGE); i++) {
            String n = names.get(i);
            addDrawableChild(ButtonWidget.builder(Text.literal(n), b -> {
                status = KeybindProfiles.apply(n) ? "Применено: " + n : "Не удалось применить";
            }).dimensions(cx - 120, y, 190, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("✕"), b -> {
                KeybindProfiles.delete(n);
                rebuild();
            }).dimensions(cx + 74, y, 46, 20).build());
            y += 24;
        }
        if (pages > 1) {
            addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> { page--; rebuild(); })
                    .dimensions(cx - 120, y + 4, 30, 20).build()).active = page > 0;
            addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> { page++; rebuild(); })
                    .dimensions(cx + 90, y + 4, 30, 20).build()).active = page < pages - 1;
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"), b -> close())
                .dimensions(cx - 60, height - 30, 120, 20).build());
    }

    private void rebuild() { clearAndInit(); }

    @Override
    public void close() {
        if (client != null) {
            Compat.reinit(parent, client, parent.width, parent.height); // обновить список клавиш
            client.setScreen(parent);
        }
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 16, 0xFFFFFFFF);
        if (KeybindProfiles.names().isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Пока нет пресетов — введите название и сохраните", width / 2, 80, 0xFFAAAAAA);
        }
        if (!status.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, status, width / 2, height - 48, 0xFF8FE08F);
    }
}
