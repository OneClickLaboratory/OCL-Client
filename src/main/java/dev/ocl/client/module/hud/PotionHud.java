package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.render.FullbrightModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.entry.RegistryEntry;

public class PotionHud extends HudModule {
    public static PotionHud INSTANCE;

    private static final int X = 6;
    private static final int Y = 70;
    private static final int ROW_GAP = 2;
    private static final int ICON_SIZE = 16;

    private final BoolSetting icons = add(new BoolSetting("Иконки эффектов", true));
    private final BoolSetting hideVanilla = add(new BoolSetting("Скрыть HUD эффектов Minecraft", true));

    public PotionHud() {
        super("Эффекты", "Активные эффекты зелий и время до конца");
        INSTANCE = this;
    }

    /** Нужно ли спрятать ванильный список эффектов справа сверху (вызывается из миксина). */
    public static boolean hidesVanillaHud() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.hideVanilla.get();
    }

    private static boolean isFake(StatusEffectInstance e) {
        FullbrightModule f = FullbrightModule.INSTANCE;
        return f != null && f.isOurs(e);
    }

    private static String timeText(int ticks, boolean infinite) {
        if (infinite) return "\u221E";
        int sec = ticks / 20;
        return String.format("%d:%02d", sec / 60, sec % 60);
    }

    private static String rowText(RegistryEntry<StatusEffect> effect, int amplifier, int ticks, boolean infinite) {
        String name = effect.value().getName().getString();
        return name + " " + (amplifier + 1) + "  " + timeText(ticks, infinite);
    }

    private int rowHeight() { return icons.get() ? 20 : 16; }
    private int rowStep() { return rowHeight() + ROW_GAP; }
    private int rowWidth(String text) { return mc.textRenderer.getWidth(text) + (icons.get() ? 30 : 12); }

    @Override
    public int[] hudBounds() {
        int n = 0;
        int w = 110;
        if (HudStyleRuntime.editorPreview()) {
            n = 2;
            w = Math.max(w, rowWidth(rowText(StatusEffects.SPEED, 0, 83 * 20, false)));
            w = Math.max(w, rowWidth(rowText(StatusEffects.STRENGTH, 1, 45 * 20, false)));
        } else if (mc.player != null) {
            for (StatusEffectInstance e : mc.player.getStatusEffects()) {
                if (isFake(e)) continue;
                n++;
                w = Math.max(w, rowWidth(rowText(e.getEffectType(), e.getAmplifier(), e.getDuration(), e.isInfinite())));
            }
        }
        int rowH = rowHeight();
        int h = Math.max(rowH, n * (rowH + ROW_GAP) - ROW_GAP);
        return new int[]{X, Y, w, h};
    }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            drawRow(ctx, X, Y, StatusEffects.SPEED, 0, 83 * 20, false);
            drawRow(ctx, X, Y + rowStep(), StatusEffects.STRENGTH, 1, 45 * 20, false);
            return;
        }
        if (mc.player == null) return;
        int y = Y;
        for (StatusEffectInstance e : mc.player.getStatusEffects()) {
            if (isFake(e)) continue;
            drawRow(ctx, X, y, e.getEffectType(), e.getAmplifier(), e.getDuration(), e.isInfinite());
            y += rowStep();
        }
    }

    private void drawRow(DrawContext ctx, int x, int y, RegistryEntry<StatusEffect> effect,
                         int amplifier, int ticks, boolean infinite) {
        String text = rowText(effect, amplifier, ticks, infinite);
        int rowH = rowHeight();
        int w = rowWidth(text);
        boolean low = !infinite && ticks / 20 < 10;
        Hud.bg(ctx, x, y, w, rowH);
        Hud.accentBar(ctx, x, y, 2, rowH, low ? 0xFFFF5555 : Theme.ACCENT);
        if (icons.get()) {
            Compat.effectIcon(ctx, x + 4, y + (rowH - ICON_SIZE) / 2, effect, ICON_SIZE);
            ctx.drawText(mc.textRenderer, text, x + 24, y + (rowH - 8) / 2, Theme.TEXT, true);
        } else {
            ctx.drawText(mc.textRenderer, text, x + 6, y + (rowH - 8) / 2, Theme.TEXT, true);
        }
    }
}
