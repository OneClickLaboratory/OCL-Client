package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.FightLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPlayNetworkHandlerMixin {

    /** Статус 35 — сработал тотем бессмертия. */
    @Inject(method = "handleEntityEvent", at = @At("HEAD"), require = 0)
    private void ocl$status(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.isSameThread()) return; // пакет приходит дважды: из сети и из главного потока
        if (packet.getEventId() != 35) return;
        Entity e = packet.getEntity(mc.level);
        if (e != null) CombatTracker.onTotemPop(e);
    }

    /** Пакет урона: источник, атакующий и оружие (Death Recap, Combat Analytics). */
    @Inject(method = "handleDamageEvent", at = @At("HEAD"), require = 0)
    private void ocl$damage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.isSameThread()) return; // пакет приходит дважды: из сети и из главного потока
        FightLog.onDamagePacket(packet);
    }
}
