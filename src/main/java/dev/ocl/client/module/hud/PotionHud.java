package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.render.FullbrightModule;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.effect.StatusEffectInstance;

public class PotionHud extends HudModule {
    public PotionHud() { super("Эффекты", "Активные эффекты зелий и время до конца"); }

    private static boolean isFake(StatusEffectInstance e) {
        FullbrightModule f = FullbrightModule.INSTANCE;
        return f != null && f.isOurs(e);
    }

    @Override
    public int[] hudBounds() {
        int n = 0, w = 110;
        if (mc.player != null) {
            for (StatusEffectInstance e : mc.player.getStatusEffects()) {
                if (isFake(e)) continue;
                n++;
                w = Math.max(w, mc.textRenderer.getWidth(e.getEffectType().value().getName().getString() + " 10  10:00") + 12);
            }
        }
        return new int[]{6, 70, w, Math.max(16, n * 18 - 2)};
    }

    @Override
    public void render(DrawContext ctx) {
        if (mc.player == null) return;
        int y = 70;
        for (StatusEffectInstance e : mc.player.getStatusEffects()) {
            if (isFake(e)) continue;
            String name = e.getEffectType().value().getName().getString();
            String time;
            int sec = e.getDuration() / 20;
            if (e.isInfinite()) time = "\u221E";
            else time = String.format("%d:%02d", sec / 60, sec % 60);
            String text = name + " " + (e.getAmplifier() + 1) + "  " + time;
            int w = mc.textRenderer.getWidth(text) + 12;
            Render2D.round(ctx, 6, y, w, 16, Theme.hudBg());
            ctx.fill(6, y, 8, y + 16, !e.isInfinite() && sec < 10 ? 0xFFFF5555 : Theme.ACCENT);
            ctx.drawText(mc.textRenderer, text, 12, y + 4, Theme.TEXT, true);
            y += 18;
        }
    }
}
