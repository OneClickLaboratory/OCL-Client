package dev.ocl.client.module.player;

import dev.ocl.client.mixin.extra.MinecraftClientAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import net.minecraft.item.BlockItem;

/**
 * Fast Place: убирает стандартную задержку (4 тика) между установками блоков,
 * пока зажата кнопка использования (ПКМ). Блок ставится каждый тик.
 */
public class FastPlaceModule extends Module {
    public FastPlaceModule() {
        super("Fast Place", "Поставка блоков без задержки, пока зажата кнопка использования", Category.PLAYER);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.interactionManager == null || mc.options == null || mc.currentScreen != null) return;
        if (!mc.options.useKey.isPressed()) return;
        boolean block = mc.player.getMainHandStack().getItem() instanceof BlockItem
                || mc.player.getOffHandStack().getItem() instanceof BlockItem;
        if (!block) return;
        try {
            ((MinecraftClientAccessor) mc).ocl$setItemUseCooldown(0);
        } catch (ClassCastException ignored) {
            // миксин-аксессор не применился
        }
    }
}
