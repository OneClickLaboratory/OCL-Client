package dev.ocl.client.mixin.extra;

import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Перестроить строки чата (нужно Streamer mode, чтобы размытие применилось и к уже показанным сообщениям). */
@Mixin(ChatHud.class)
public interface ChatHudInvoker {
    @Invoker("refresh")
    void ocl$refresh();
}
