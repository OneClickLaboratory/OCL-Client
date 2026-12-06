package dev.ocl.client.gui;

import dev.ocl.client.util.CombatStats;
import dev.ocl.client.util.Hud;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** История боёв: таблица последних боёв и график нанесённого/полученного урона. */
public class CombatAnalyticsScreen extends OclScreen {
    private static final int ROWS = 10;
    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm");

    public CombatAnalyticsScreen() { super(Component.literal("Combat Analytics")); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        CombatStats.ensureLoaded();
        addRenderableWidget(Button.builder(Component.literal("Очистить историю"), b -> { CombatStats.clearHistory(); })
                .bounds(width / 2 - 125, height - 28, 120, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                .bounds(width / 2 + 5, height - 28, 120, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        super.extractRenderState(ctx, mx, my, delta);
        int w = Math.min(width - 20, 520);
        int x = (width - w) / 2;
        ctx.centeredText(font, "Combat Analytics", width / 2, 10, Theme.TEXT);

        List<CombatStats.Fight> all = CombatStats.HISTORY;
        if (all.isEmpty()) {
            ctx.centeredText(font, "Боёв пока нет — история появится после первого боя", width / 2, 60, Theme.TEXT_DIM);
            return;
        }

        // итоги по всем боям
        int hits = 0, swings = 0, crits = 0, wins = 0;
        float dealt = 0, taken = 0;
        for (CombatStats.Fight f : all) {
            hits += f.hits; swings += f.swings; crits += f.crits; dealt += f.dealt; taken += f.taken;
            if (f.result.equals("Победа")) wins++;
        }
        String sum = String.format(Locale.ROOT, "Боёв: %d   побед: %d   точность: %d%%   криты: %d   урон: +%.0f / -%.0f \u2665",
                all.size(), wins, swings == 0 ? 0 : Math.min(100, Math.round(100f * hits / swings)), crits, dealt / 2f, taken / 2f);
        ctx.centeredText(font, sum, width / 2, 24, Theme.ACCENT);

        // таблица
        int y = 40;
        ctx.fill(x, y, x + w, y + 12 + ROWS * 12, 0xB0101014);
        String[] cols = {"Время", "Соперник", "Итог", "Длит.", "Точн.", "Крит", "Урон +/-"};
        int[] cx = {4, 44, 150, 215, 255, 295, 335};
        for (int i = 0; i < cols.length; i++) ctx.text(font, cols[i], x + cx[i], y + 2, Theme.TEXT_DIM, false);
        int start = Math.max(0, all.size() - ROWS);
        int row = 0;
        for (int i = all.size() - 1; i >= start; i--, row++) {
            CombatStats.Fight f = all.get(i);
            int ry = y + 14 + row * 12;
            int resCol = f.result.equals("Победа") ? 0xFF6BE675 : f.result.equals("Поражение") ? 0xFFFF6B6B : Theme.TEXT_DIM;
            ctx.text(font, TIME.format(new Date(f.start)), x + cx[0], ry, Theme.TEXT_DIM, false);
            ctx.text(font, font.plainSubstrByWidth(f.opponent, 100), x + cx[1], ry, Theme.TEXT, false);
            ctx.text(font, f.result, x + cx[2], ry, resCol, false);
            ctx.text(font, String.format(Locale.ROOT, "%.0fс", f.seconds()), x + cx[3], ry, Theme.TEXT, false);
            int pct = (int) Math.round(f.accuracy() * 100);
            ctx.text(font, pct + "%", x + cx[4], ry, Hud.ratioColor((float) f.accuracy()), false);
            ctx.text(font, String.valueOf(f.crits), x + cx[5], ry, Theme.TEXT, false);
            ctx.text(font, String.format(Locale.ROOT, "+%.1f / -%.1f", f.dealt / 2f, f.taken / 2f), x + cx[6], ry, Theme.TEXT, false);
        }

        // график: нанесённый (зелёный) и полученный (красный) урон по боям
        int gy = y + 14 + ROWS * 12 + 14;
        int gh = Math.max(40, height - gy - 40);
        ctx.fill(x, gy, x + w, gy + gh, 0xB0101014);
        ctx.text(font, "Урон по боям: зелёный — нанесён, красный — получен", x + 4, gy + 3, Theme.TEXT_DIM, false);
        int n = Math.min(all.size(), 24);
        float max = 1f;
        for (int i = all.size() - n; i < all.size(); i++) max = Math.max(max, Math.max(all.get(i).dealt, all.get(i).taken));
        int slot = (w - 8) / n;
        int base = gy + gh - 4;
        int usable = gh - 22;
        for (int i = 0; i < n; i++) {
            CombatStats.Fight f = all.get(all.size() - n + i);
            int bx = x + 4 + i * slot;
            int bw = Math.max(2, slot / 2 - 1);
            int h1 = Math.round(usable * f.dealt / max), h2 = Math.round(usable * f.taken / max);
            ctx.fill(bx, base - h1, bx + bw, base, 0xFF4CD964);
            ctx.fill(bx + bw + 1, base - h2, bx + bw * 2 + 1, base, 0xFFFF5252);
        }
    }
}
