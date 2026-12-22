package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.pvp.TrapAlertModule;
import dev.ocl.client.module.render.FtHelperModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class TrapAlertSoundMixin {
    /** Trap Alert: звук от сервера (в игре он слышен по тем же правилам громкости и расстояния). */
    @Inject(method = "onPlaySound", at = @At("HEAD"), require = 0)
    private void ocl$trapSound(PlaySoundS2CPacket packet, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || !mc.isOnThread()) return; // пакет приходит дважды: из сети и из главного потока
        String id = packet.getSound().value().id().getPath();
        TrapAlertModule.onSound(id, packet.getX(), packet.getY(), packet.getZ(), packet.getVolume());
        FtHelperModule.onSound(id, packet.getX(), packet.getY(), packet.getZ(), packet.getPitch(), packet.getVolume());
    }
}
