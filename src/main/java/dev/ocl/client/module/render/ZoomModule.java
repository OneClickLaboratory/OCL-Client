package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.SimpleOption;
import org.lwjgl.glfw.GLFW;

/** Zoom как подзорная труба: бинд клавиши, плавность, колесо мыши, круглая виньетка. */
public class ZoomModule extends Module {
    public static ZoomModule INSTANCE;

    private final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_C));
    private final ModeSetting mode = add(new ModeSetting("Режим", "Удержание", "Удержание", "Переключение"));
    private final NumberSetting level = add(new NumberSetting("Приближение", 4, 1.5, 30, 0.5));
    private final BoolSetting smooth = add(new BoolSetting("Плавность", true));
    private final BoolSetting scroll = add(new BoolSetting("Колесо меняет зум", true));
    private final BoolSetting overlay = add(new BoolSetting("Круглая виньетка (труба)", true));
    private final BoolSetting lowerSens = add(new BoolSetting("Снижать чувствительность", true));

    private boolean wasDown, toggled, active;
    private double current = 1.0;
    private long last = System.nanoTime();
    private double savedSens = -1;

    public ZoomModule() {
        super("Zoom", "Подзорная труба: приближение по нажатию клавиши", Category.RENDER);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override public void onDisable() { restoreSens(); current = 1.0; toggled = false; }

    /** Вызывается из миксина GameRenderer.getFov один-два раза за кадр. */
    public double modifyFov(double fov) {
        if (!isEnabled()) return fov;

        boolean down = mc.currentScreen == null && key.isDown(mc.getWindow().getHandle());
        if (mode.is("Удержание")) {
            active = down;
        } else {
            if (down && !wasDown) toggled = !toggled;
            active = toggled;
        }
        wasDown = down;
        if (mc.currentScreen != null && mode.is("Удержание")) active = false;

        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;

        double target = active ? level.get() : 1.0;
        if (smooth.get()) current += (target - current) * Math.min(1.0, dt * 12.0);
        else current = target;
        if (Math.abs(current - target) < 0.002) current = target;

        updateSens();

        if (current <= 1.0001) return fov;
        // зум через тангенс — как у настоящего телеобъектива
        double half = Math.tan(Math.toRadians(fov) / 2.0) / current;
        return Math.toDegrees(2.0 * Math.atan(half));
    }

    /** Колесо мыши во время зума. true — событие поглощено (хотбар не листается). */
    public boolean onScroll(double vertical) {
        if (!isEnabled() || !scroll.get() || !active || mc.currentScreen != null) return false;
        level.set(level.get() + vertical);
        return true;
    }

    private void updateSens() {
        if (!lowerSens.get() || mc.options == null) { restoreSens(); return; }
        SimpleOption<Double> opt = mc.options.getMouseSensitivity();
        if (current > 1.001) {
            if (savedSens < 0) savedSens = opt.getValue();
            double f = Math.sqrt(current);
            double eff = (0.6 * savedSens + 0.2) / Math.cbrt(f);
            opt.setValue(Math.max(0.0, (eff - 0.2) / 0.6));
        } else {
            restoreSens();
        }
    }

    public void restoreSens() {
        if (savedSens >= 0 && mc.options != null) {
            mc.options.getMouseSensitivity().setValue(savedSens);
            savedSens = -1;
        }
    }

    /** Чёрная рамка с круглым окном, как у подзорной трубы. */
    public void renderOverlay(DrawContext ctx) {
        if (!isEnabled() || !overlay.get()) return;
        double t = (current - 1.0) / Math.max(0.01, level.get() - 1.0);
        t = Math.max(0, Math.min(1, t));
        if (current <= 1.01) return;

        int w = mc.getWindow().getScaledWidth(), h = mc.getWindow().getScaledHeight();
        int cx = w / 2, cy = h / 2;
        double small = Math.min(w, h) * 0.5 * 0.92;
        double big = Math.hypot(w, h) * 0.5;
        double eased = t * t * (3 - 2 * t);
        double r = big + (small - big) * eased;
        int black = 0xFF000000;

        for (int y = 0; y < h; y++) {
            int dy = y - cy;
            if (Math.abs(dy) >= r) { ctx.fill(0, y, w, y + 1, black); continue; }
            int half = (int) Math.sqrt(r * r - (double) dy * dy);
            if (cx - half > 0) ctx.fill(0, y, cx - half, y + 1, black);
            if (cx + half < w) ctx.fill(cx + half, y, w, y + 1, black);
        }
        if (t > 0.9) {
            int line = 0x90000000;
            ctx.fill(cx - (int) r, cy, cx + (int) r, cy + 1, line);
            ctx.fill(cx, cy - (int) r, cx + 1, cy + (int) r, line);
        }
    }
}
