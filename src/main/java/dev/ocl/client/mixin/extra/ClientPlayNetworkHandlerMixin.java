package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.CombatTracker;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import dev.ocl.client.util.FightLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {

    /** Статус 35 — сработал тотем бессмертия. */
    @Inject(method = "onEntityStatus", at = @At("HEAD"), require = 0)
    private void ocl$status(EntityStatusS2CPacket packet, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || !mc.isOnThread()) return; // пакет приходит дважды: из сети и из главного потока
        if (packet.getStatus() != 35) return;
        Entity e = packet.getEntity(mc.world);
        if (e != null) CombatTracker.onTotemPop(e);
    }

    /** Пакет урона: источник, атакующий и оружие (Death Recap, Combat Analytics). */
    @Inject(method = "onEntityDamage", at = @At("HEAD"), require = 0)
    private void ocl$damage(EntityDamageS2CPacket packet, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || !mc.isOnThread()) return; // пакет приходит дважды: из сети и из главного потока
        FightLog.onDamagePacket(packet);
    }
}
