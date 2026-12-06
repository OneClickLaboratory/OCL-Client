package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;

import dev.ocl.client.util.KeybindProfiles;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Экран пресетов клавиш: сохранить текущие бинды, применить или удалить пресет. */
public class KeybindProfilesScreen extends OclScreen {
    private static final int PER_PAGE = 6;
    private final Screen parent;
    private EditBox nameField;
    private int page;
    private String status = "";

    public KeybindProfilesScreen(Screen parent) {
        super(Component.literal("Профили биндов"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int top = 40;
        nameField = new EditBox(font, cx - 120, top, 150, 20, Component.literal("Название"));
        nameField.setMaxLength(32);
        nameField.setHint(Component.literal("Название пресета"));
        addRenderableWidget(nameField);
        addRenderableWidget(Button.builder(Component.literal("Сохранить текущие"), b -> {
            if (KeybindProfiles.saveCurrent(nameField.getValue())) {
                status = "Сохранено: " + nameField.getValue().trim();
                nameField.setValue("");
            } else {
                status = "Введите название";
            }
            rebuild();
        }).bounds(cx + 34, top, 86, 20).build());

        List<String> names = KeybindProfiles.names();
        int pages = Math.max(1, (names.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        int y = top + 32;
        for (int i = page * PER_PAGE; i < Math.min(names.size(), (page + 1) * PER_PAGE); i++) {
            String n = names.get(i);
            addRenderableWidget(Button.builder(Component.literal(n), b -> {
                status = KeybindProfiles.apply(n) ? "Применено: " + n : "Не удалось применить";
            }).bounds(cx - 120, y, 190, 20).build());
            addRenderableWidget(Button.builder(Component.literal("✕"), b -> {
                KeybindProfiles.delete(n);
                rebuild();
            }).bounds(cx + 74, y, 46, 20).build());
            y += 24;
        }
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; rebuild(); })
                    .bounds(cx - 120, y + 4, 30, 20).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; rebuild(); })
                    .bounds(cx + 90, y + 4, 30, 20).build()).active = page < pages - 1;
        }
        addRenderableWidget(Button.builder(Component.literal("Назад"), b -> onClose())
                .bounds(cx - 60, height - 30, 120, 20).build());
    }

    private void rebuild() { rebuildWidgets(); }

    @Override
    public void onClose() {
        if (minecraft != null) {
            Compat.reinit(parent, minecraft, parent.width, parent.height); // обновить список клавиш
            Mc26.setScreen(parent);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.centeredText(font, title, width / 2, 16, 0xFFFFFFFF);
        if (KeybindProfiles.names().isEmpty()) {
            ctx.centeredText(font, "Пока нет пресетов — введите название и сохраните", width / 2, 80, 0xFFAAAAAA);
        }
        if (!status.isEmpty()) ctx.centeredText(font, status, width / 2, height - 48, 0xFF8FE08F);
    }
}
