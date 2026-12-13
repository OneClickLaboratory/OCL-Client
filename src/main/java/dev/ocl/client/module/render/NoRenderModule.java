package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.client.option.SimpleOption;

/** Отключает назойливые экранные эффекты. Только визуально, на геймплей не влияет. */
public class NoRenderModule extends Module {
    public static NoRenderModule INSTANCE;

    // через настройки доступности игры (значение временно ставится в 0)
    private final BoolSetting nausea = add(new BoolSetting("Тошнота и искажение портала", true));
    private final BoolSetting darkness = add(new BoolSetting("Затемнение (Варден, Darkness)", true));
    private final BoolSetting fovEffects = add(new BoolSetting("Изменение FOV от скорости/эффектов", false));
    // через перехват отрисовки
    private final BoolSetting fire = add(new BoolSetting("Огонь на экране", true));
    private final BoolSetting water = add(new BoolSetting("Вода на экране", false));
    private final BoolSetting inWall = add(new BoolSetting("Блок в стене (затемнение)", true));
    private final BoolSetting pumpkin = add(new BoolSetting("Тыква на голове", true));
    private final BoolSetting snow = add(new BoolSetting("Порошковый снег (заморозка)", true));
    private final BoolSetting vignette = add(new BoolSetting("Виньетка по краям", false));
    private final BoolSetting portal = add(new BoolSetting("Оверлей портала", true));
    private final BoolSetting hurtTilt = add(new BoolSetting("Тряска камеры при уроне", false));
    private final BoolSetting totem = add(new BoolSetting("Анимация тотема", false));
    private final BoolSetting spyglass = add(new BoolSetting("Оверлей подзорной трубы", false));
    private final BoolSetting bobber = add(new BoolSetting("Поплавок удочки на экране (закинули на тебя / у лица)", false));
    private final NumberSetting bobberNear = add(new NumberSetting("Поплавок: скрывать ближе (блоков до камеры)", 3.0, 1.0, 8.0, 0.5));

    private final Double[] saved = new Double[3];

    public NoRenderModule() {
        super("NoRender", "Отключает экранные эффекты: тошноту, огонь, затемнение Хранителя, поплавок удочки и др.", Category.RENDER);
        INSTANCE = this;
    }

    @Override public void onDisable() { restoreOptions(); }

    @Override
    public void onFrame() {
        if (mc.options == null) return;
        apply(mc.options.getDistortionEffectScale(), 0, nausea.get());
        apply(mc.options.getDarknessEffectScale(), 1, darkness.get());
        apply(mc.options.getFovEffectScale(), 2, fovEffects.get());
    }

    private void apply(SimpleOption<Double> opt, int i, boolean on) {
        if (on) {
            if (saved[i] == null) saved[i] = opt.getValue();
            if (opt.getValue() != 0.0) opt.setValue(0.0);
        } else if (saved[i] != null) {
            opt.setValue(saved[i]);
            saved[i] = null;
        }
    }

    /** Возвращает настройки доступности игры к исходным значениям. */
    public void restoreOptions() {
        if (mc.options == null) return;
        if (saved[0] != null) mc.options.getDistortionEffectScale().setValue(saved[0]);
        if (saved[1] != null) mc.options.getDarknessEffectScale().setValue(saved[1]);
        if (saved[2] != null) mc.options.getFovEffectScale().setValue(saved[2]);
        saved[0] = saved[1] = saved[2] = null;
    }

    private static boolean on(BoolSetting s) {
        return INSTANCE != null && INSTANCE.isEnabled() && s.get();
    }

    public static boolean noFire()     { return INSTANCE != null && on(INSTANCE.fire); }
    public static boolean noWater()    { return INSTANCE != null && on(INSTANCE.water); }
    public static boolean noInWall()   { return INSTANCE != null && on(INSTANCE.inWall); }
    public static boolean noPumpkin()  { return INSTANCE != null && on(INSTANCE.pumpkin); }
    public static boolean noSnow()     { return INSTANCE != null && on(INSTANCE.snow); }
    public static boolean noVignette() { return INSTANCE != null && on(INSTANCE.vignette); }
    public static boolean noPortal()   { return INSTANCE != null && on(INSTANCE.portal); }
    public static boolean noHurtTilt() { return INSTANCE != null && on(INSTANCE.hurtTilt); }
    public static boolean noTotem()    { return INSTANCE != null && on(INSTANCE.totem); }
    public static boolean noSpyglass() { return INSTANCE != null && on(INSTANCE.spyglass); }
    public static boolean noBobber()   { return INSTANCE != null && on(INSTANCE.bobber); }

    /**
     * Поплавок скрывается только когда он мешает обзору: зацепился за тебя или находится у самой камеры
     * (в PvP на тебя «накидывают» удочку, и поплавок закрывает экран). Остальные поплавки — свои вдали и чужие — видны как обычно.
     * x, y, z — позиция камеры.
     */
    public static boolean hideBobber(FishingBobberEntity b, double x, double y, double z) {
        if (!noBobber()) return false;
        net.minecraft.client.MinecraftClient c = net.minecraft.client.MinecraftClient.getInstance();
        if (c.player != null && b.getHookedEntity() == c.player) return true;
        double r = INSTANCE.bobberNear.get();
        return b.squaredDistanceTo(x, y, z) < r * r;
    }
}
