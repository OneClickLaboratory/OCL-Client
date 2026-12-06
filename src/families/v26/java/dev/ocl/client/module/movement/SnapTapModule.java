package dev.ocl.client.module.movement;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.GLFW;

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

        void update(KeyMapping a, KeyMapping b, long window) {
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

        void restore(KeyMapping a, KeyMapping b, long window) {
            set(a, physical(a, window));
            set(b, physical(b, window));
            reset();
        }
    }

    public SnapTapModule() {
        super("SnapTap", "Последняя нажатая из противоположных клавиш движения имеет приоритет", Category.MOVEMENT);
    }

    private static void set(KeyMapping k, boolean v) { if (k.isDown() != v) k.setDown(v); }

    private static boolean physical(KeyMapping kb, long window) {
        InputConstants.Key key = InputConstants.getKey(kb.saveString());
        if (key == InputConstants.UNKNOWN) return false;
        if (key.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        if (key.getType() == InputConstants.Type.KEYSYM) return Compat.keyDown(key.getValue());
        return false;
    }

    @Override
    public void onDisable() {
        if (mc.options == null || mc.getWindow() == null) return;
        long w = mc.getWindow().handle();
        side.restore(mc.options.keyLeft, mc.options.keyRight, w);
        forward.restore(mc.options.keyUp, mc.options.keyDown, w);
    }

    /** До обработки движения игрока в этом тике. */
    @Override
    public void onPreTick() {
        if (mc.player == null || Mc26.screen() != null) { side.reset(); forward.reset(); return; }
        long w = mc.getWindow().handle();
        if (sides.get()) side.update(mc.options.keyLeft, mc.options.keyRight, w);
        if (depth.get()) forward.update(mc.options.keyUp, mc.options.keyDown, w);
    }
}
