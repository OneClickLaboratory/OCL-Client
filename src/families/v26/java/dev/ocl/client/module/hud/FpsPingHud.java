package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;

public class FpsPingHud extends HudModule {
    private final BoolSetting showPing = add(new BoolSetting("Показывать пинг", true));

    public FpsPingHud() { super("FPS / Ping", "FPS и задержка до сервера"); setEnabled(true); }

    private String text() {
        String text = mc.getFps() + " FPS";
        if (showPing.get() && mc.player != null && mc.getConnection() != null) {
            PlayerInfo e = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (e != null) text += "  |  " + e.getLatency() + " ms";
        }
        return text;
    }

    @Override
    public int[] hudBounds() { return new int[]{6, 26, mc.font.width(text()) + 12, 16}; }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        String text = text();
        int w = mc.font.width(text) + 12;
        Render2D.round(ctx, 6, 26, w, 16, Theme.hudBg());
        ctx.fill(6, 26, 8, 42, Theme.ACCENT);
        ctx.text(mc.font, text, 12, 30, Theme.TEXT, true);
    }
}
