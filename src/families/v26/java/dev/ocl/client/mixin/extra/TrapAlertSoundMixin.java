package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.pvp.TrapAlertModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class TrapAlertSoundMixin {
    /** Trap Alert: звук от сервера (в игре он слышен по тем же правилам громкости и расстояния). */
    @Inject(method = "handleSoundEvent", at = @At("HEAD"), require = 0)
    private void ocl$trapSound(ClientboundSoundPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.isSameThread()) return; // пакет приходит дважды: из сети и из главного потока
        String id = packet.getSound().value().location().getPath();
        TrapAlertModule.onSound(id, packet.getX(), packet.getY(), packet.getZ(), packet.getVolume());
    }
}
