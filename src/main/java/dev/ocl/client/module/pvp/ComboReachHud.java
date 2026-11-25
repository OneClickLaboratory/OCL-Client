package dev.ocl.client.module.pvp;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;

import java.util.Locale;

/** Текущее комбо, лучшее комбо и дистанция последнего удара. */
public class ComboReachHud extends HudModule {
    private final BoolSetting showBest = add(new BoolSetting("Лучшее комбо", true));
    private final BoolSetting showReach = add(new BoolSetting("Reach", true));

    public ComboReachHud() { super("Комбо / Reach", "Комбо и дистанция последнего удара", Category.PVP); }

    private String text() {
        StringBuilder sb = new StringBuilder("Комбо " + CombatTracker.combo);
        if (showBest.get()) sb.append(" (макс ").append(CombatTracker.bestCombo).append(")");
        if (showReach.get()) {
            sb.append("  |  Reach ");
            sb.append(CombatTracker.lastReach < 0 ? "-" : String.format(Locale.ROOT, "%.2f", CombatTracker.lastReach));
        }
        return sb.toString();
    }

    @Override
    public int[] hudBounds() {
        int w = mc.textRenderer.getWidth(text()) + 12;
        return new int[]{Hud.right(w), 90, w, 16};
    }

    @Override
    public void render(DrawContext ctx) {
        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        int color = CombatTracker.combo >= 5 ? 0xFFFFAA00 : Theme.TEXT;
        ctx.drawText(mc.textRenderer, text(), b[0] + 7, b[1] + 4, color, true);
    }
}
