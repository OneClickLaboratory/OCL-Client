package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.render.FullbrightModule;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.effect.MobEffectInstance;

public class PotionHud extends HudModule {
    public PotionHud() { super("Эффекты", "Активные эффекты зелий и время до конца"); }

    private static boolean isFake(MobEffectInstance e) {
        FullbrightModule f = FullbrightModule.INSTANCE;
        return f != null && f.isOurs(e);
    }

    @Override
    public int[] hudBounds() {
        int n = 0, w = 110;
        if (mc.player != null) {
            for (MobEffectInstance e : mc.player.getActiveEffects()) {
                if (isFake(e)) continue;
                n++;
                w = Math.max(w, mc.font.width(e.getEffect().value().getDisplayName().getString() + " 10  10:00") + 12);
            }
        }
        return new int[]{6, 70, w, Math.max(16, n * 18 - 2)};
    }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        if (mc.player == null) return;
        int y = 70;
        for (MobEffectInstance e : mc.player.getActiveEffects()) {
            if (isFake(e)) continue;
            String name = e.getEffect().value().getDisplayName().getString();
            String time;
            int sec = e.getDuration() / 20;
            if (e.isInfiniteDuration()) time = "\u221E";
            else time = String.format("%d:%02d", sec / 60, sec % 60);
            String text = name + " " + (e.getAmplifier() + 1) + "  " + time;
            int w = mc.font.width(text) + 12;
            Render2D.round(ctx, 6, y, w, 16, Theme.hudBg());
            ctx.fill(6, y, 8, y + 16, !e.isInfiniteDuration() && sec < 10 ? 0xFFFF5555 : Theme.ACCENT);
            ctx.text(mc.font, text, 12, y + 4, Theme.TEXT, true);
            y += 18;
        }
    }
}
