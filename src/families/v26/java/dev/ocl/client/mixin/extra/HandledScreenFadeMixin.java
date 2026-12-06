package dev.ocl.client.mixin.extra;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;

/**
 * [1.21.11: ОТКЛЮЧЕНО] Прозрачность окна инвентаря. Раньше работало через context.draw() и
 * RenderSystem.setShaderColor — в новой системе рендера GUI их нет. Нужен другой способ (TODO).
 */
@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenFadeMixin {
}
