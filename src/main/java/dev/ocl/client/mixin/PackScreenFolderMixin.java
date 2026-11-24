package dev.ocl.client.mixin;

import dev.ocl.client.resourcepack.FolderApplyScreen;
import dev.ocl.client.resourcepack.ResourcePackFolderHelper;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.pack.PackScreen;
import net.minecraft.client.gui.screen.pack.ResourcePackOrganizer;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;

/** Кнопка «Создать папку» в меню ресурспаков и доступ к организатору паков. */
@Mixin(PackScreen.class)
public abstract class PackScreenFolderMixin extends Screen implements PackScreenAccessor {
    @Shadow @Final private ResourcePackOrganizer organizer;
    @Shadow @Final private Path file;

    private ButtonWidget ocl$folderButton;

    protected PackScreenFolderMixin(Text title) { super(title); }

    @Override
    public ResourcePackOrganizer ocl$organizer() { return organizer; }

    @Override
    public Path ocl$packDir() { return file; }

    @Inject(method = "init", at = @At("TAIL"))
    private void ocl$init(CallbackInfo ci) {
        ocl$folderButton = addDrawableChild(ButtonWidget.builder(Text.literal("Создать папку"),
                b -> client.setScreen(new FolderApplyScreen.NewFolder(this, file))).size(150, 20).build());
        ocl$place();
    }

    @Inject(method = "refreshWidgetPositions", at = @At("TAIL"))
    private void ocl$refresh(CallbackInfo ci) {
        if (ocl$folderButton != null) ocl$place();
    }

    private void ocl$place() {
        ocl$folderButton.setPosition(8, height - 28);
    }
}
