package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;

public class WatermarkHud extends HudModule {
    private final BoolSetting showName = add(new BoolSetting("Показывать ник", true));

    public WatermarkHud() { super("Watermark", "Название клиента в углу экрана"); setEnabled(true); }

    private String text() {
        String text = "OCL-Client";
        if (showName.get() && mc.player != null) text += "  |  " + mc.player.getName().getString();
        return text;
    }

    @Override
    public int[] hudBounds() { return new int[]{6, 6, mc.textRenderer.getWidth(text()) + 12, 16}; }

    @Override
    public void render(DrawContext ctx) {
        String text = text();
        int w = mc.textRenderer.getWidth(text) + 12;
        Render2D.round(ctx, 6, 6, w, 16, Theme.hudBg());
        ctx.fill(6, 6, 8, 22, Theme.ACCENT);
        ctx.drawText(mc.textRenderer, text, 12, 10, Theme.TEXT, true);
    }
}
