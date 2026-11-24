package dev.ocl.client.mixin;

import dev.ocl.client.resourcepack.ResourcePackFolderHelper;
import net.minecraft.resource.FileResourcePackProvider;
import net.minecraft.resource.ResourcePackProfile;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.function.Consumer;

/** После ванильного скана resourcepacks добавляет подпапки с паками как отдельные паки. */
@Mixin(FileResourcePackProvider.class)
public abstract class ResourcePackFolderMixin {
    @Shadow @Final private Path packsDir;

    @Inject(method = "register", at = @At("TAIL"))
    private void ocl$folders(Consumer<ResourcePackProfile> add, CallbackInfo ci) {
        ResourcePackFolderHelper.register(packsDir, add);
    }
}
