package dev.ocl.client.util;

import dev.ocl.client.gui.AssetEditorScreen;
import dev.ocl.client.gui.PackFoldersScreen;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;

/** Добавляет кнопки «Папки паков» и «Asset Editor» в ванильное меню выбора ресурспаков. */
public final class PackFolderHook {
    private PackFolderHook() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof PackSelectionScreen) {
                Button b = Button.builder(Component.literal("Папки паков"),
                        btn -> Mc26.setScreen(new PackFoldersScreen(screen))).bounds(w - 110, 6, 104, 20).build();
                Screens.getButtons(screen).add(b);
                Button ae = Button.builder(Component.literal("Asset Editor"),
                        btn -> Mc26.setScreen(new AssetEditorScreen(screen))).bounds(w - 110, 30, 104, 20).build();
                Screens.getButtons(screen).add(ae);
            }
        });
    }
}
