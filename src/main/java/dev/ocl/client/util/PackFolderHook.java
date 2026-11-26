package dev.ocl.client.util;

import dev.ocl.client.gui.AssetEditorScreen;
import dev.ocl.client.gui.PackFoldersScreen;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.pack.PackScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Добавляет кнопки «Папки паков» и «Asset Editor» в ванильное меню выбора ресурспаков. */
public final class PackFolderHook {
    private PackFolderHook() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof PackScreen) {
                ButtonWidget b = ButtonWidget.builder(Text.literal("Папки паков"),
                        btn -> client.setScreen(new PackFoldersScreen(screen))).dimensions(w - 110, 6, 104, 20).build();
                Screens.getButtons(screen).add(b);
                ButtonWidget ae = ButtonWidget.builder(Text.literal("Asset Editor"),
                        btn -> client.setScreen(new AssetEditorScreen(screen))).dimensions(w - 110, 30, 104, 20).build();
                Screens.getButtons(screen).add(ae);
            }
        });
    }
}
