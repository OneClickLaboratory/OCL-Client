package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;

/** Свой FOV для разных ситуаций: эффект скорости, спринт, песок душ, элитры, вода и т.д. Значения — добавка в градусах. */
public class CustomFovModule extends Module {
    public static CustomFovModule INSTANCE;

    private final BoolSetting noVanilla = add(new BoolSetting("Убрать ванильные изменения FOV", false));
    private final NumberSetting speed = add(new NumberSetting("Скорость смены (плавность)", 8, 1, 40, 1));
    private final NumberSetting base = add(new NumberSetting("Всегда (общая добавка)", 0, -60, 60, 1));
    private final NumberSetting sprint = add(new NumberSetting("Спринт", 0, -60, 60, 1));
    private final NumberSetting sneak = add(new NumberSetting("Подкрадывание", 0, -60, 60, 1));
    private final NumberSetting speedEff = add(new NumberSetting("Эффект скорости", 0, -60, 60, 1));
    private final NumberSetting slowEff = add(new NumberSetting("Эффект замедления", 0, -60, 60, 1));
    private final NumberSetting soulSand = add(new NumberSetting("Песок душ", 0, -60, 60, 1));
    private final NumberSetting web = add(new NumberSetting("Паутина", 0, -60, 60, 1));
    private final NumberSetting water = add(new NumberSetting("Под водой", 0, -60, 60, 1));
    private final NumberSetting lava = add(new NumberSetting("В лаве", 0, -60, 60, 1));
    private final NumberSetting elytra = add(new NumberSetting("Полёт на элитрах", 0, -60, 60, 1));
    private final NumberSetting flying = add(new NumberSetting("Полёт (креатив)", 0, -60, 60, 1));
    private final NumberSetting bow = add(new NumberSetting("Натяжение лука / арбалета", 0, -60, 60, 1));

    private double current;
    private long last = System.nanoTime();

    public CustomFovModule() {
        super("CustomFOV", "Свой уровень FOV для скорости, спринта, песка душ, элитр и других ситуаций", Category.RENDER);
        INSTANCE = this;
    }

    public static boolean disablesVanilla() {
        CustomFovModule m = INSTANCE;
        return m != null && m.isEnabled() && m.noVanilla.get();
    }

    private double targetOffset() {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null) return 0;
        double t = base.get();
        if (p.isSprinting()) t += sprint.get();
        if (p.isSneaking()) t += sneak.get();
        if (p.hasStatusEffect(StatusEffects.SPEED)) t += speedEff.get();
        if (p.hasStatusEffect(StatusEffects.SLOWNESS)) t += slowEff.get();
        if (p.isSubmergedInWater()) t += water.get();
        if (p.isInLava()) t += lava.get();
        if (p.isFallFlying()) t += elytra.get();
        else if (p.getAbilities().flying) t += flying.get();
        if (p.isUsingItem() && (p.getActiveItem().isOf(Items.BOW) || p.getActiveItem().isOf(Items.CROSSBOW))) t += bow.get();

        BlockPos below = BlockPos.ofFloored(p.getX(), p.getY() - 0.5000001, p.getZ());
        if (mc.world.getBlockState(below).isOf(Blocks.SOUL_SAND)) t += soulSand.get();
        if (mc.world.getBlockState(p.getBlockPos()).isOf(Blocks.COBWEB)) t += web.get();
        return t;
    }

    /** Вызывается из GameRenderer.getFov. */
    public float modify(float fov) {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;
        double target = targetOffset();
        current += (target - current) * Math.min(1.0, dt * speed.get());
        if (Math.abs(current - target) < 0.01) current = target;
        return (float) Math.max(20.0, Math.min(150.0, fov + current));
    }
}
