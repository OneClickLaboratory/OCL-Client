package dev.ocl.client.module.hud;

import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.LivingEntity;

import java.util.Locale;

/**
 * HealthPoint: показывает здоровье противника под прицелом.
 * По умолчанию расположен под прицелом и без фона; цвет может быть
 * разноцветным (зелёный → жёлтый → оранжевый → красный по мере убывания HP)
 * или однотонным (свой цвет).
 */
public class HealthPointHud extends HudModule {
    private static final String PREVIEW_TEXT = "14.5 HP";

    private final ModeSetting colorMode = add(new ModeSetting("Тип цвета", "Разноцветный",
            "Разноцветный", "Свой цвет"));
    private final ColorSetting customColor = add(new ColorSetting("Цвет", 0x55FF55));

    public HealthPointHud() {
        super("HealthPoint", "Здоровье противника под прицелом");
        setEnabled(true);
    }

    private LivingEntity target() {
        if (mc.targetedEntity instanceof LivingEntity le && le != mc.player && !le.isRemoved() && le.isAlive()) {
            return le;
        }
        return null;
    }

    private String hpText(LivingEntity t) {
        if (t == null) return "0 HP";
        float hp = Math.max(0f, t.getHealth());
        if (Math.abs(hp - Math.round(hp)) < 0.05f) return Math.round(hp) + " HP";
        return String.format(Locale.ROOT, "%.1f HP", hp);
    }

    private int colorFor(float ratio) {
        ratio = Math.max(0f, Math.min(1f, ratio));
        if (!colorMode.is("Разноцветный")) return 0xFF000000 | customColor.get();
        if (ratio >= 0.75f) return 0xFF55FF55;
        if (ratio >= 0.5f) return 0xFFFFFF55;
        if (ratio >= 0.25f) return 0xFFFFA500;
        return 0xFFFF5555;
    }

    private boolean wantsBackground() {
        String mode = hudBgMode();
        if ("Без фона".equals(mode)) return false;
        return !"Как в модуле".equals(mode) || hudBgBorderEnabled() || hudAccentBarEnabled();
    }

    private void drawHudBg(DrawContext ctx, int x, int y, int w, int h) {
        if (!wantsBackground()) return;
        Hud.bg(ctx, x, y, w, h);
        Hud.accentBar(ctx, x, y, 2, h);
    }

    @Override
    public int[] hudBounds() {
        String text = HudStyleRuntime.editorPreview() ? PREVIEW_TEXT : hpText(target());
        int w = mc.textRenderer.getWidth(text);
        int pad = wantsBackground() ? 4 : 0;
        int x = Hud.sw() / 2 - w / 2 - pad;
        int y = Hud.sh() / 2 + 12 - pad;
        return new int[]{x, y, w + pad * 2, 9 + pad * 2};
    }

    @Override
    public void render(DrawContext ctx) {
        boolean preview = HudStyleRuntime.editorPreview();
        LivingEntity t = preview ? null : target();
        if (!preview && t == null) return;

        String text = preview ? PREVIEW_TEXT : hpText(t);
        float hp = preview ? 14.5f : Math.max(0f, t.getHealth());
        float max = preview ? 20f : Math.max(1f, t.getMaxHealth());
        int color = colorFor(hp / max);

        int w = mc.textRenderer.getWidth(text);
        int pad = wantsBackground() ? 4 : 0;
        int x = Hud.sw() / 2 - w / 2 - pad;
        int y = Hud.sh() / 2 + 12 - pad;
        drawHudBg(ctx, x, y, w + pad * 2, 9 + pad * 2);
        ctx.drawText(mc.textRenderer, text, x + pad, y + pad, color, true);
    }
}
