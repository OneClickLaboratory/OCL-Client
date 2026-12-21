package dev.ocl.client.module.pvp;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * Apple Counter: рисует количество яблок прямо на 3D-модели яблока в руке игрока.
 * Текст рисуется в локальной матрице предмета (см. HeldItemFeatureRendererMixin),
 * поэтому он повёрнут и наклонён вместе с яблоком и выглядит встроенным в него.
 */
public class AppleCounterModule extends Module {
    public static AppleCounterModule INSTANCE;

    private final ModeSetting who = add(new ModeSetting("Показывать у", "Только у других", "Всех", "Только у других", "Только у меня"));
    private final BoolSetting apple = add(new BoolSetting("Яблоко", true));
    private final BoolSetting gapple = add(new BoolSetting("Золотое яблоко", true));
    private final BoolSetting egapple = add(new BoolSetting("Зачарованное яблоко", true));
    private final BoolSetting count = add(new BoolSetting("Показывать количество", true));
    private final NumberSetting size = add(new NumberSetting("Размер", 1.0, 0.5, 3.0, 0.1));
    private final NumberSetting range = add(new NumberSetting("Дистанция", 48, 8, 128, 2));

    public AppleCounterModule() {
        super("AppleCounter", "Количество яблок на яблоке в руке игрока", Category.PVP);
        INSTANCE = this;
        setEnabled(true);
    }

    public boolean accepts(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        return (apple.get() && s.isOf(Items.APPLE))
                || (gapple.get() && s.isOf(Items.GOLDEN_APPLE))
                || (egapple.get() && s.isOf(Items.ENCHANTED_GOLDEN_APPLE));
    }

    public boolean showCount() {
        return count.get();
    }

    public float sizeFactor() {
        return (float) size.get();
    }

    /** Можно ли показывать счётчик этому игроку: self — локальный игрок, distSq — до камеры. */
    public boolean shouldShow(boolean self, double distSq) {
        double r = range.get();
        if (distSq > r * r) return false;
        if (self && who.is("Только у других")) return false;
        if (!self && who.is("Только у меня")) return false;
        return true;
    }
}
