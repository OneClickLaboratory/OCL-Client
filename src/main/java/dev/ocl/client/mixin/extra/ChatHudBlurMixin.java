package dev.ocl.client.mixin.extra;

import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Заглушка для базовой версии: гауссово размытие чата сделано через ChatHud.Backend, которого нет в 1.21.4.
 * Рабочая версия лежит в src/overlay/1.21.11 и заменяет этот файл.
 */
@Mixin(ChatHud.class)
public abstract class ChatHudBlurMixin {
}
