package dev.ocl.client.module.render;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.GLFW;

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
    private final BoolSetting distance = add(new BoolSetting("Показывать расстояние до цели", true));

    /** Предел безлимитного зума (колесом): дальше float-проекция всё равно не растёт. */
    private static final double MAX_ZOOM = 1_000_000.0;

    private boolean wasDown, toggled, active, wasActive;
    /** Текущий уровень зума: стартует с настройки «Приближение», колесом меняется без верхнего предела. */
    private double userLevel = 4;
    private double current = 1.0;
    private long last = System.nanoTime();
    private double savedSens = -1;

    public ZoomModule() {
        super("Zoom", "Подзорная труба: безлимитное приближение колесом и расстояние до цели", Category.RENDER);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override public void onDisable() { restoreSens(); current = 1.0; toggled = false; }

    /** Вызывается из миксина GameRenderer.getFov один-два раза за кадр. */
    public double modifyFov(double fov) {
        if (!isEnabled()) return fov;

        boolean down = Mc26.screen() == null && key.isDown(mc.getWindow().handle());
        if (mode.is("Удержание")) {
            active = down;
        } else {
            if (down && !wasDown) toggled = !toggled;
            active = toggled;
        }
        wasDown = down;
        if (Mc26.screen() != null && mode.is("Удержание")) active = false;

        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;

        if (active && !wasActive) userLevel = level.get();
        wasActive = active;

        double target = active ? userLevel : 1.0;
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
        if (!isEnabled() || !scroll.get() || !active || Mc26.screen() != null) return false;
        // множитель вместо сложения: приближать можно бесконечно, и чем сильнее зум, тем быстрее колесо
        double f = Math.pow(1.18, vertical);
        userLevel = Math.max(1.05, Math.min(MAX_ZOOM, userLevel * f));
        return true;
    }

    private void updateSens() {
        if (!lowerSens.get() || mc.options == null) { restoreSens(); return; }
        OptionInstance<Double> opt = mc.options.sensitivity();
        if (current > 1.001) {
            if (savedSens < 0) savedSens = opt.get();
            double f = Math.sqrt(current);
            double eff = (0.6 * savedSens + 0.2) / Math.cbrt(f);
            opt.set(Math.max(0.0, (eff - 0.2) / 0.6));
        } else {
            restoreSens();
        }
    }

    public void restoreSens() {
        if (savedSens >= 0 && mc.options != null) {
            mc.options.sensitivity().set(savedSens);
            savedSens = -1;
        }
    }

    /** Чёрная рамка с круглым окном, как у подзорной трубы. */
    public void renderOverlay(GuiGraphicsExtractor ctx) {
        if (!isEnabled()) return;
        if (distance.get() && current > 1.01) renderDistance(ctx);
        if (!overlay.get()) return;
        double t = (current - 1.0) / Math.max(0.01, Math.max(level.get(), userLevel) - 1.0);
        t = Math.max(0, Math.min(1, t));
        if (current <= 1.01) return;

        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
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

    // ---------- расстояние до блока / сущности под прицелом ----------

    private void renderDistance(GuiGraphicsExtractor ctx) {
        Entity cam = mc.getCameraEntity();
        if (cam == null || mc.level == null || mc.options == null) return;
        float td = Compat.tickDelta(mc);
        double maxDist = Math.max(32, mc.options.getEffectiveRenderDistance() * 16.0);

        Vec3 eye = cam.getEyePosition(td);
        Vec3 look = cam.getViewVector(td);
        Vec3 end = eye.add(look.scale(maxDist));

        String label = null;
        double blockDist = Double.MAX_VALUE;
        try {
            HitResult hr = cam.pick(maxDist, td, false);
            if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK) {
                blockDist = eye.distanceTo(hr.getLocation());
                label = mc.level.getBlockState(bhr.getBlockPos()).getBlock().getName().getString();
            }
        } catch (Throwable ignored) {}

        double entDist = Double.MAX_VALUE;
        String entLabel = null;
        try {
            AABB box = cam.getBoundingBox().expandTowards(look.scale(maxDist)).inflate(1.0);
            EntityHitResult ehr = ProjectileUtil.getEntityHitResult(cam, eye, end, box, e -> !e.isSpectator() && e.isPickable(), maxDist * maxDist);
            if (ehr != null) {
                entDist = eye.distanceTo(ehr.getLocation());
                entLabel = ehr.getEntity().getName().getString();
            }
        } catch (Throwable ignored) {}

        double d;
        if (entLabel != null && entDist <= blockDist) { d = entDist; label = entLabel; }
        else if (label != null) d = blockDist;
        else return;

        String text = label + " — " + String.format(java.util.Locale.ROOT, d >= 100 ? "%.0f" : "%.1f", d) + " бл.";
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        int tw = mc.font.width(text);
        int x = w / 2 - tw / 2, y = h / 2 + 14;
        ctx.fill(x - 3, y - 2, x + tw + 3, y + 10, 0xA0000000);
        ctx.text(mc.font, text, x, y, 0xFFFFFFFF, true);
        String zt = "x" + (userLevel >= 100 ? String.valueOf(Math.round(userLevel)) : String.format(java.util.Locale.ROOT, "%.1f", userLevel));
        ctx.text(mc.font, zt, w / 2 - mc.font.width(zt) / 2, y + 14, 0xFFB0B0C0, true);
    }
}
