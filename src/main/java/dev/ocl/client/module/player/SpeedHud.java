package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;

import java.util.Locale;

/** Скорость в блоках/с или км/ч (считается по перемещению, работает на элитре, лодке и т.д.). */
public class SpeedHud extends HudModule {
    private final ModeSetting unit = add(new ModeSetting("Единицы", "блоков/с", "блоков/с", "км/ч"));
    private final BoolSetting vertical = add(new BoolSetting("Учитывать вертикаль", false));

    private final double[] ring = new double[5];
    private int ri;
    private double px, py, pz;
    private boolean has;
    private double speed;

    public SpeedHud() { super("Скорость", "Текущая скорость движения", Category.MOVEMENT); }

    @Override
    public void onTick() {
        if (mc.player == null) { has = false; return; }
        double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
        if (has) {
            double dx = x - px, dy = y - py, dz = z - pz;
            double v = Math.sqrt(dx * dx + dz * dz + (vertical.get() ? dy * dy : 0)) * 20.0;
            if (v > 300) v = 0; // телепорт
            ring[ri++ % ring.length] = v;
            double sum = 0;
            for (double d : ring) sum += d;
            speed = sum / ring.length;
        }
        px = x; py = y; pz = z; has = true;
    }

    private String text() {
        boolean kmh = unit.is("км/ч");
        return String.format(Locale.ROOT, "%.1f %s", kmh ? speed * 3.6 : speed, kmh ? "км/ч" : "бл/с");
    }

    @Override
    public int[] hudBounds() {
        int w = mc.textRenderer.getWidth(text()) + 12;
        return new int[]{Hud.right(w), 108, w, 16};
    }

    @Override
    public void render(DrawContext ctx) {
        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        ctx.drawText(mc.textRenderer, text(), b[0] + 7, b[1] + 4, 0xFFFFFFFF, true);
    }
}
