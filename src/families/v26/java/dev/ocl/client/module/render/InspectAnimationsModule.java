package dev.ocl.client.module.render;

import dev.ocl.client.util.Mc26;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import dev.ocl.client.util.GLFW;

/**
 * Осмотр предмета в руке: по клавише предмет приближается к камере и красиво поворачивается (вращение, наклоны или подбрасывание).
 * Прерывается ударом/использованием, сменой предмета в руке и сменой слота.
 */
public class InspectAnimationsModule extends Module {
    public static InspectAnimationsModule INSTANCE;

    private final KeybindSetting key = add(new KeybindSetting("Клавиша осмотра", GLFW.GLFW_KEY_Y));
    private final ModeSetting style = add(new ModeSetting("Анимация", "Вращение", "Вращение", "Наклоны", "Подбрасывание"));
    private final NumberSetting duration = add(new NumberSetting("Длительность (сек)", 2.0, 0.8, 5.0, 0.1));
    private final BoolSetting cancel = add(new BoolSetting("Прерывать при ударе / использовании", true));

    private long start = -1;
    private ItemStack stack = ItemStack.EMPTY;
    private static boolean pushed;

    public InspectAnimationsModule() {
        super("Осмотр предмета", "Осмотр предмета в руке с анимацией по клавише (по умолчанию Y)", Category.RENDER);
        INSTANCE = this;
    }

    @Override public void onDisable() { start = -1; }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.getWindow() == null) { start = -1; return; }
        ItemStack held = mc.player.getMainHandItem();
        if (key.consumePress(mc.getWindow().handle(), Mc26.screen() == null) && !held.isEmpty()) {
            start = System.currentTimeMillis();
            stack = held.copy();
        }
        if (start >= 0) {
            long age = System.currentTimeMillis() - start;
            if (age > duration.get() * 1000
                    || !ItemStack.matches(held, stack)
                    || (cancel.get() && (mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()))) {
                start = -1;
            }
        }
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static float smooth(float v) { v = clamp01(v); return v * v * (3f - 2f * v); }

    /** Из HeldItemRendererMixin: до отрисовки предмета в руке. */
    public static void begin(InteractionHand hand, AbstractClientPlayer player, ItemStack item, PoseStack m) {
        pushed = false;
        InspectAnimationsModule me = INSTANCE;
        if (me == null || !me.isEnabled() || me.start < 0 || hand != InteractionHand.MAIN_HAND || item == null || item.isEmpty()) return;
        float t = clamp01((System.currentTimeMillis() - me.start) / (float) (me.duration.get() * 1000));
        float in = smooth(t / 0.2f) * (1f - smooth((t - 0.8f) / 0.2f));
        float side = player.getMainArm() == HumanoidArm.RIGHT ? 1f : -1f;
        float px = 0.56f * side, py = -0.45f, pz = -0.75f;

        m.pushPose();
        pushed = true;
        m.translate(-side * 0.30f * in, 0.12f * in, 0.20f * in);
        m.translate(px, py, pz);
        switch (me.style.get()) {
            case "Наклоны" -> {
                float s1 = (float) Math.sin(t * Math.PI * 3.0);
                float s2 = (float) Math.sin(t * Math.PI * 2.0 + 0.8);
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(55f * s1 * in)));
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(28f * s2 * in)));
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotationDegrees(-10f * in)));
            }
            case "Подбрасывание" -> {
                float p = smooth((t - 0.15f) / 0.7f);
                m.translate(0f, 0.25f * (float) Math.sin(p * Math.PI) * in, 0f);
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotationDegrees(360f * p)));
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(-12f * in)));
            }
            default -> {
                float p = smooth((t - 0.2f) / 0.6f);
                float ang = 360f * p;
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(ang)));
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotationDegrees(-12f * in + 8f * in * (float) Math.sin(Math.toRadians(ang)))));
                m.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(-15f * in)));
            }
        }
        m.translate(-px, -py, -pz);
    }

    /** Из HeldItemRendererMixin: после отрисовки (до ViewModelModule.end). */
    public static void end(PoseStack m) {
        if (pushed) { m.popPose(); pushed = false; }
    }
}
