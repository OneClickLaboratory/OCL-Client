package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;

public class CoordinatesHud extends HudModule {
    private final BoolSetting direction = add(new BoolSetting("Направление", true));

    public CoordinatesHud() { super("Координаты", "XYZ и направление взгляда"); setEnabled(true); }

    private String text() {
        if (mc.player == null) return "XYZ: 0 0 0";
        String text = String.format("XYZ: %d %d %d", mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
        if (direction.get()) text += "  |  " + mc.player.getHorizontalFacing().asString();
        return text;
    }

    @Override
    public int[] hudBounds() {
        return new int[]{6, mc.getWindow().getScaledHeight() - 22, mc.textRenderer.getWidth(text()) + 12, 16};
    }

    @Override
    public void render(DrawContext ctx) {
        if (mc.player == null && !HudStyleRuntime.editorPreview()) return;
        String text = text();
        int w = mc.textRenderer.getWidth(text) + 12;
        int y = mc.getWindow().getScaledHeight() - 22;
        Hud.bg(ctx, 6, y, w, 16);
        Hud.accentBar(ctx, 6, y, 2, 16);
        ctx.drawText(mc.textRenderer, text, 12, y + 4, Theme.TEXT, true);
    }
}
