package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.mixin.extra.MinecraftClientAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.world.item.Items;

/**
 * Fast XP: пока держишь бутылочку опыта и зажата кнопка использования, бросок идёт каждый тик —
 * без стандартной паузы клиента в 4 тика между бросками. Можно бросать и по несколько за тик.
 */
public class FastXpModule extends Module {
    public static FastXpModule INSTANCE;

    private final NumberSetting perTick = add(new NumberSetting("Бросков за тик", 1, 1, 5, 1));

    public FastXpModule() {
        super("Fast XP", "Бутылочки опыта бросаются без задержки: зажми ПКМ с бутылочкой в руке", Category.PLAYER);
        INSTANCE = this;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.gameMode == null || Mc26.screen() != null || mc.options == null) return;
        boolean holding = mc.player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE)
                || mc.player.getOffhandItem().is(Items.EXPERIENCE_BOTTLE);
        if (!holding || !mc.options.keyUse.isDown()) return;
        try {
            MinecraftClientAccessor acc = (MinecraftClientAccessor) mc;
            // сбрасываем паузу: в следующем тике игра бросит бутылочку сама
            acc.ocl$setItemUseCooldown(0);
            // дополнительные броски в этом же тике
            for (int i = 1; i < perTick.getInt(); i++) acc.ocl$doItemUse();
        } catch (ClassCastException ignored) {
            // миксин-аксессор не применился
        }
    }
}
