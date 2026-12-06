package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.CombatAnalyticsScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.CombatStats;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Combat Analytics: точность, криты, спринт-удары, слабые удары, урон и CPS по каждому бою.
 * HUD показывает текущий бой, по клавише открывается история с графиком.
 */
public class CombatAnalyticsModule extends HudModule {
    public static CombatAnalyticsModule INSTANCE;

    private final BoolSetting playersOnly = add(new BoolSetting("Только бои с игроками", true));
    private final NumberSetting idle = add(new NumberSetting("Конец боя после паузы (с)", 8, 3, 30, 1));
    private final NumberSetting keep = add(new NumberSetting("Показывать итог боя (с)", 20, 0, 120, 5));
    private final BoolSetting lAcc = add(new BoolSetting("Строка: точность", true));
    private final BoolSetting lCrit = add(new BoolSetting("Строка: криты", true));
    private final BoolSetting lSprint = add(new BoolSetting("Строка: спринт-удары", true));
    private final BoolSetting lWeak = add(new BoolSetting("Строка: слабые удары (перезарядка)", true));
    private final BoolSetting lDmg = add(new BoolSetting("Строка: урон нанесён / получен", true));
    private final BoolSetting lCps = add(new BoolSetting("Строка: средний CPS и комбо", true));
    private final KeybindSetting openKey = add(new KeybindSetting("Открыть историю", GLFW.GLFW_KEY_K));

    public CombatAnalyticsModule() {
        super("Combat Analytics", "Статистика боёв: точность, криты, урон, спринт-удары и история с графиком", Category.PVP);
        INSTANCE = this;
        setEnabled(true);
    }

    public boolean playersOnly() { return playersOnly.get(); }
    public long idleMs() { return (long) idle.get() * 1000L; }

    @Override public void onDisable() { CombatStats.reset(); }

    @Override
    public void onFrame() { CombatStats.frame(); }

    @Override
    public void onTick() {
        CombatStats.tick();
        if (openKey.consumePress(mc.getWindow().handle(), Mc26.screen() == null)) {
            Mc26.setScreen(new CombatAnalyticsScreen());
        }
    }

    private List<String[]> lines(CombatStats.Fight f) {
        List<String[]> r = new ArrayList<>();   // {текст, цвет-hex}
        if (lAcc.get()) {
            int pct = (int) Math.round(f.accuracy() * 100);
            r.add(new String[]{String.format(Locale.ROOT, "Точность  %d%%  (%d/%d)", pct, f.hits, f.swings),
                    Integer.toString(Hud.ratioColor((float) f.accuracy()))});
        }
        if (lCrit.get()) r.add(new String[]{"Криты  " + f.crits + " из " + f.hits, Integer.toString(0xFFFFD34D)});
        if (lSprint.get()) {
            int pct = f.hits == 0 ? 0 : Math.round(100f * f.sprintHits / f.hits);
            r.add(new String[]{"Спринт-удары  " + pct + "%", Integer.toString(Hud.ratioColor(pct / 100f))});
        }
        if (lWeak.get()) {
            int weakPct = f.attacks == 0 ? 0 : Math.round(100f * f.weakHits / Math.max(1, f.hits));
            r.add(new String[]{"Слабые удары  " + f.weakHits + " (" + weakPct + "%)",
                    Integer.toString(Hud.ratioColor(1f - weakPct / 100f))});
        }
        if (lDmg.get()) {
            r.add(new String[]{String.format(Locale.ROOT, "Урон  +%.1f / -%.1f", f.dealt / 2f, f.taken / 2f) + " \u2665",
                    Integer.toString(f.dealt >= f.taken ? 0xFF6BE675 : 0xFFFF6B6B)});
        }
        if (lCps.get()) {
            r.add(new String[]{String.format(Locale.ROOT, "CPS  %.1f   комбо  %d", f.cps(), f.maxCombo), Integer.toString(Theme.TEXT)});
        }
        return r;
    }

    @Override
    public int[] hudBounds() {
        CombatStats.Fight f = CombatStats.view((long) keep.get() * 1000L);
        int n = f == null ? 1 : lines(f).size() + 1;
        return new int[]{6, 90, 150, 6 + n * 11};
    }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        CombatStats.Fight f = CombatStats.view((long) keep.get() * 1000L);
        if (f == null) return;
        List<String[]> ls = lines(f);
        int[] b = hudBounds();
        int w = b[2];
        for (String[] l : ls) w = Math.max(w, mc.font.width(l[0]) + 14);
        Hud.panel(ctx, b[0], b[1], w, b[3]);
        boolean live = CombatStats.current != null;
        String head = (live ? "Бой: " : "Итог: ") + f.opponent + (live ? "" : "  " + f.result);
        ctx.text(mc.font, head, b[0] + 7, b[1] + 4, live ? Theme.ACCENT : Theme.TEXT_DIM, true);
        int y = b[1] + 15;
        for (String[] l : ls) {
            ctx.text(mc.font, l[0], b[0] + 7, y, Integer.parseInt(l[1]), true);
            y += 11;
        }
    }
}
