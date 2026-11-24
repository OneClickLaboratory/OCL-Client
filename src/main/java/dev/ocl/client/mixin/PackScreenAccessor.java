package dev.ocl.client.mixin;

import net.minecraft.client.gui.screen.pack.ResourcePackOrganizer;

import java.nio.file.Path;

/** Доступ к внутренностям экрана ресурспаков. */
public interface PackScreenAccessor {
    ResourcePackOrganizer ocl$organizer();
    Path ocl$packDir();
}
