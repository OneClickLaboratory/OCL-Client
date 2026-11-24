package dev.ocl.client.mixin;

import dev.ocl.client.resourcepack.FolderApplyScreen;
import dev.ocl.client.resourcepack.ResourcePackFolderHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.pack.PackListWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Включение папки ресурспаков открывает вопрос «применить или заменить». */
@Mixin(PackListWidget.ResourcePackEntry.class)
public abstract class PackListWidgetFolderMixin {
    @Invoker("getName")
    public abstract String ocl$getName();

    @Inject(method = "toggle", at = @At("HEAD"), cancellable = true)
    private void ocl$toggle(CallbackInfo ci) {
        String name = ocl$getName();
        if (!ResourcePackFolderHelper.isFolder(name)) return;
        Screen screen = MinecraftClient.getInstance().currentScreen;
        if (!(screen instanceof PackScreenAccessor acc)) return;
        // уже включённая папка выключается как обычный пак
        if (acc.ocl$organizer().getDisabledPacks().noneMatch(p -> name.equals(p.getName()))) return;
        ci.cancel();
        MinecraftClient.getInstance().setScreen(new FolderApplyScreen(screen, acc.ocl$organizer(), name));
    }
}
