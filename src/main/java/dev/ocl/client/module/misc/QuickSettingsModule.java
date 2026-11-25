package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

/** FOV, чувствительность и громкость на горячие клавиши. */
public class QuickSettingsModule extends Module {
    private final KeybindSetting fovUp = add(new KeybindSetting("FOV +", GLFW.GLFW_KEY_KP_ADD));
    private final KeybindSetting fovDown = add(new KeybindSetting("FOV -", GLFW.GLFW_KEY_KP_SUBTRACT));
    private final KeybindSetting sensUp = add(new KeybindSetting("Чувствительность +", GLFW.GLFW_KEY_KP_9));
    private final KeybindSetting sensDown = add(new KeybindSetting("Чувствительность -", GLFW.GLFW_KEY_KP_7));
    private final KeybindSetting volUp = add(new KeybindSetting("Громкость +", GLFW.GLFW_KEY_KP_6));
    private final KeybindSetting volDown = add(new KeybindSetting("Громкость -", GLFW.GLFW_KEY_KP_4));
    private final KeybindSetting mute = add(new KeybindSetting("Выключить звук", GLFW.GLFW_KEY_KP_5));
    private final NumberSetting fovStep = add(new NumberSetting("Шаг FOV", 5, 1, 20, 1));
    private final NumberSetting sensStep = add(new NumberSetting("Шаг чувствительности (%)", 5, 1, 20, 1));
    private final NumberSetting volStep = add(new NumberSetting("Шаг громкости (%)", 10, 1, 25, 1));

    private double beforeMute = -1;

    public QuickSettingsModule() {
        super("Быстрые настройки", "FOV, чувствительность и громкость на хоткей", Category.UTIL);
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.options == null) return;
        long w = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;
        boolean changed = false;

        if (fovUp.consumePress(w, free)) { changed |= fov(fovStep.getInt()); }
        if (fovDown.consumePress(w, free)) { changed |= fov(-fovStep.getInt()); }
        if (sensUp.consumePress(w, free)) { changed |= sens(sensStep.get() / 100.0); }
        if (sensDown.consumePress(w, free)) { changed |= sens(-sensStep.get() / 100.0); }
        if (volUp.consumePress(w, free)) { changed |= vol(volStep.get() / 100.0); }
        if (volDown.consumePress(w, free)) { changed |= vol(-volStep.get() / 100.0); }
        if (mute.consumePress(w, free)) {
            var opt = mc.options.getSoundVolumeOption(SoundCategory.MASTER);
            if (beforeMute < 0 && opt.getValue() > 0) {
                beforeMute = opt.getValue();
                opt.setValue(0.0);
                Toasts.push("Звук выключен");
            } else {
                double v = beforeMute > 0 ? beforeMute : 0.5;
                opt.setValue(v);
                beforeMute = -1;
                Toasts.push("Громкость: " + (int) Math.round(v * 100) + "%");
            }
            changed = true;
        }
        if (changed) mc.options.write();
    }

    private boolean fov(int d) {
        int v = MathHelper.clamp(mc.options.getFov().getValue() + d, 30, 110);
        mc.options.getFov().setValue(v);
        Toasts.push("FOV: " + v);
        return true;
    }

    private boolean sens(double d) {
        double v = MathHelper.clamp(mc.options.getMouseSensitivity().getValue() + d, 0.0, 1.0);
        mc.options.getMouseSensitivity().setValue(v);
        Toasts.push("Чувствительность: " + (int) Math.round(v * 200) + "%");
        return true;
    }

    private boolean vol(double d) {
        var opt = mc.options.getSoundVolumeOption(SoundCategory.MASTER);
        double v = MathHelper.clamp(opt.getValue() + d, 0.0, 1.0);
        opt.setValue(v);
        beforeMute = -1;
        Toasts.push("Громкость: " + (int) Math.round(v * 100) + "%");
        return true;
    }
}
