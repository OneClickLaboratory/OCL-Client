package dev.ocl.client.module.movement;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import net.minecraft.client.player.LocalPlayer;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.render.FreeLookModule;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.GLFW;

/** Quick Turn: по клавише резко разворачивает назад (или на заданный угол) и сразу возвращает прежнее направление. */
public class QuickTurnModule extends Module {
    private enum State { IDLE, OUT, HOLD, BACK }

    private final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_Z));
    private final ModeSetting mode = add(new ModeSetting("Режим", "Авто-возврат", "Авто-возврат", "Удержание"));
    private final ModeSetting dir = add(new ModeSetting("Направление", "Вправо", "Вправо", "Влево"));
    private final NumberSetting angle = add(new NumberSetting("Угол (°)", 180, 30, 180, 5));
    private final NumberSetting turnMs = add(new NumberSetting("Время поворота (мс, 0 = мгновенно)", 40, 0, 400, 10));
    private final NumberSetting holdMs = add(new NumberSetting("Пауза сзади (мс, для авто-возврата)", 120, 0, 1500, 10));
    private final NumberSetting backMs = add(new NumberSetting("Время возврата (мс, 0 = мгновенно)", 40, 0, 400, 10));

    private State st = State.IDLE;
    private double applied;
    private boolean wasDown;
    private long last = System.nanoTime(), holdStart;

    public QuickTurnModule() {
        super("QuickTurn", "Резкий разворот назад и возврат в исходное направление", Category.MOVEMENT);
    }

    @Override
    public void onDisable() {
        if (applied != 0 && mc.player != null) rotate(-applied);
        applied = 0;
        st = State.IDLE;
    }

    @Override
    public void onFrame() {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;
        LocalPlayer p = mc.player;
        if (p == null) { st = State.IDLE; applied = 0; return; }

        boolean down = Mc26.screen() == null && key.isDown(mc.getWindow().handle());
        boolean pressed = down && !wasDown;
        wasDown = down;
        FreeLookModule fl = FreeLookModule.INSTANCE;
        boolean freeLook = fl != null && fl.isActive();

        double target = (dir.is("Вправо") ? 1 : -1) * angle.get();
        if (st == State.IDLE) {
            if (pressed && !freeLook) st = State.OUT;
            else return;
        }
        if (Mc26.screen() != null && st != State.BACK) st = State.BACK;

        double next = applied;
        switch (st) {
            case OUT -> {
                if (mode.is("Удержание") && !down) { st = State.BACK; break; }
                next = approach(applied, target, step(turnMs.get(), angle.get(), dt));
                if (next == target) { st = State.HOLD; holdStart = System.currentTimeMillis(); }
            }
            case HOLD -> {
                boolean release = mode.is("Удержание") ? !down : System.currentTimeMillis() - holdStart >= holdMs.get();
                if (release) st = State.BACK;
            }
            case BACK -> {
                next = approach(applied, 0, step(backMs.get(), angle.get(), dt));
                if (next == 0) st = State.IDLE;
            }
            default -> {}
        }
        if (next != applied) {
            rotate(next - applied);
            applied = next;
        }
        if (st == State.BACK && applied == 0) st = State.IDLE;
    }

    private static double step(double ms, double deg, double dt) {
        return ms <= 0 ? Double.MAX_VALUE : deg * dt / (ms / 1000.0);
    }

    private static double approach(double cur, double tgt, double step) {
        if (Math.abs(tgt - cur) <= step) return tgt;
        return cur + Math.signum(tgt - cur) * step;
    }

    /** Поворот на delta градусов без рывка при интерполяции камеры. */
    private void rotate(double delta) {
        LocalPlayer p = mc.player;
        if (p == null) return;
        float d = (float) delta;
        p.setYRot(p.getYRot() + d);
        Compat.addPrevYaw(p, d);
    }
}
