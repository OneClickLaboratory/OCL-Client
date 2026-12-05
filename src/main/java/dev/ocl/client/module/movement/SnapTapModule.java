package dev.ocl.client.module.movement;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Snap Tap: если зажаты две противоположные клавиши (A+D или W+S), побеждает та, что нажата последней.
 * Когда последнюю отпускаешь, а первая всё ещё зажата — движение сразу возвращается к ней.
 * Внимание: на многих серверах это считается читом.
 */
public class SnapTapModule extends Module {
    private static long seq;

    private final BoolSetting sides = add(new BoolSetting("Влево / вправо (A + D)", true));
    private final BoolSetting depth = add(new BoolSetting("Вперёд / назад (W + S)", true));

    private final Axis side = new Axis(), forward = new Axis();

    private static final class Axis {
        boolean pa, pb;
        long sa, sb;

        void reset() { pa = pb = false; sa = sb = 0; }

        void update(KeyBinding a, KeyBinding b, long window) {
            boolean na = physical(a, window), nb = physical(b, window);
            if (na && !pa) sa = ++seq;
            if (nb && !pb) sb = ++seq;
            pa = na;
            pb = nb;
            boolean da = na, db = nb;
            if (na && nb) { if (sa > sb) db = false; else da = false; }
            set(a, da);
            set(b, db);
        }

        void restore(KeyBinding a, KeyBinding b, long window) {
            set(a, physical(a, window));
            set(b, physical(b, window));
            reset();
        }
    }

    public SnapTapModule() {
        super("SnapTap", "Последняя нажатая из противоположных клавиш движения имеет приоритет", Category.MOVEMENT);
    }

    private static void set(KeyBinding k, boolean v) { if (k.isPressed() != v) k.setPressed(v); }

    private static boolean physical(KeyBinding kb, long window) {
        InputUtil.Key key = InputUtil.fromTranslationKey(kb.getBoundKeyTranslationKey());
        if (key == InputUtil.UNKNOWN_KEY) return false;
        if (key.getCategory() == InputUtil.Type.MOUSE) return GLFW.glfwGetMouseButton(window, key.getCode()) == GLFW.GLFW_PRESS;
        if (key.getCategory() == InputUtil.Type.KEYSYM) return Compat.keyDown(key.getCode());
        return false;
    }

    @Override
    public void onDisable() {
        if (mc.options == null || mc.getWindow() == null) return;
        long w = mc.getWindow().getHandle();
        side.restore(mc.options.leftKey, mc.options.rightKey, w);
        forward.restore(mc.options.forwardKey, mc.options.backKey, w);
    }

    /** До обработки движения игрока в этом тике. */
    @Override
    public void onPreTick() {
        if (mc.player == null || mc.currentScreen != null) { side.reset(); forward.reset(); return; }
        long w = mc.getWindow().getHandle();
        if (sides.get()) side.update(mc.options.leftKey, mc.options.rightKey, w);
        if (depth.get()) forward.update(mc.options.forwardKey, mc.options.backKey, w);
    }
}
