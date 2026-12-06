package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.DeathRecapScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.FightLog;
import dev.ocl.client.util.Gradient;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Death Recap: после смерти показывает, как вы погибли — таймлайн здоровья, последние удары
 * (кто, чем, сколько), состояние брони и подсказки, что не было использовано.
 */
public class DeathRecapModule extends Module {
    public static DeathRecapModule INSTANCE;

    private final BoolSetting overlay = add(new BoolSetting("Показывать на экране смерти", true));
    private final BoolSetting chat = add(new BoolSetting("Краткая сводка в чат", true));
    private final BoolSetting hints = add(new BoolSetting("Подсказки «что можно было сделать»", true));
    private final KeybindSetting openKey = add(new KeybindSetting("Открыть последний recap", GLFW.GLFW_KEY_O));

    public DeathRecapModule() {
        super("Death Recap", "Разбор смерти: удары, оружие, график здоровья и подсказки", Category.PVP);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (openKey.consumePress(mc.getWindow().handle(), Mc26.screen() == null) && FightLog.last != null) {
            Mc26.setScreen(new DeathRecapScreen());
        }
    }

    public boolean overlayOn() { return overlay.get(); }

    /** Вызывается из FightLog в момент смерти. */
    public static void onReport(FightLog.Report r) {
        DeathRecapModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.chat.get()) return;
        String who = r.killer.isEmpty() ? "неизвестно" : r.killer;
        ChatUtil.info(String.format(Locale.ROOT, "\u00A7cВы погибли:\u00A7r %s \u00A77(%s)\u00A7r, получено %.1f\u2665 за %.1fс, ударов: %d. Нажмите %s для разбора.",
                who, r.cause, r.total / 2f, r.fightMs / 1000f, r.hits.size(), m.openKey.displayName()));
    }

    /** Оверлей справа на экране смерти. */
    public void drawOnDeathScreen(GuiGraphicsExtractor ctx) {
        if (!isEnabled() || !overlay.get() || FightLog.last == null) return;
        int w = Math.min(250, Minecraft.getInstance().getWindow().getGuiScaledWidth() / 2 - 10);
        if (w < 160) return;
        draw(ctx, FightLog.last, Minecraft.getInstance().getWindow().getGuiScaledWidth() - w - 8, 8, w, hints.get());
    }

    public boolean hintsOn() { return hints.get(); }

    // ---------- отрисовка (общая для оверлея и окна) ----------

    /** Рисует recap, возвращает использованную высоту. */
    public static int draw(GuiGraphicsExtractor ctx, FightLog.Report r, int x, int y, int w, boolean withHints) {
        Minecraft mc = Minecraft.getInstance();
        Font tr = mc.font;
        List<String[]> hintLines = withHints ? hintsFor(r) : new ArrayList<>();
        int shown = Math.min(7, r.hits.size());
        int graphH = 38;
        int h = 14 + 14 + graphH + 10 + shown * 18 + 14 + (hintLines.isEmpty() ? 0 : 12 + hintLines.size() * 10) + 6;

        Render2D.round(ctx, x, y, w, h, 0xE0101014);
        ctx.fill(x, y, x + 2, y + h, 0xFFFF5252);
        int cy = y + 4;
        String title = r.killer.isEmpty() ? "Вы погибли" : "Вас убил: " + r.killer;
        ctx.text(tr, tr.plainSubstrByWidth(title, w - 12), x + 7, cy, 0xFFFF6B6B, true);
        cy += 12;
        String meta = String.format(Locale.ROOT, "%s · получено %.1f\u2665 за %.1fс · броня %d · пинг %dмс",
                r.cause.isEmpty() ? "—" : r.cause, r.total / 2f, r.fightMs / 1000f, r.armorPoints, r.ping);
        ctx.text(tr, tr.plainSubstrByWidth(meta, w - 12), x + 7, cy, Theme.TEXT_DIM, false);
        cy += 12;

        drawGraph(ctx, r, x + 7, cy, w - 14, graphH);
        cy += graphH + 10;

        for (int i = r.hits.size() - shown; i < r.hits.size(); i++) {
            FightLog.Hit hit = r.hits.get(i);
            if (!hit.weapon.isEmpty()) ctx.item(hit.weapon, x + 5, cy);
            String left = String.format(Locale.ROOT, "-%.1fс", (r.deathTime - hit.time) / 1000f);
            ctx.text(tr, left, x + 24, cy, Theme.TEXT_DIM, false);
            String src = hit.attacker.isEmpty() ? hit.typeRu : hit.attacker + " · " + hit.typeRu;
            ctx.text(tr, tr.plainSubstrByWidth(src, w - 140), x + 24, cy + 9, Theme.TEXT, false);
            String dmg = String.format(Locale.ROOT, "-%.1f\u2665", hit.amount / 2f);
            int dc = Gradient.durability(Math.max(0f, 1f - hit.amount / 12f));
            ctx.text(tr, dmg, x + w - 62, cy, 0xFF000000 | dc, true);
            String left2 = String.format(Locale.ROOT, "осталось %.1f", hit.hpAfter / 2f);
            ctx.text(tr, left2, x + w - 62, cy + 9, Theme.TEXT_DIM, false);
            cy += 18;
        }
        if (r.hits.isEmpty()) {
            ctx.text(tr, "Источник урона не определён", x + 7, cy, Theme.TEXT_DIM, false);
            cy += 18;
        }

        String armor = "Броня: " + armorStr(r.armorPct[0]) + " шлем · " + armorStr(r.armorPct[1]) + " нагр. · "
                + armorStr(r.armorPct[2]) + " понож. · " + armorStr(r.armorPct[3]) + " бот.";
        ctx.text(tr, tr.plainSubstrByWidth(armor, w - 12), x + 7, cy, Theme.TEXT_DIM, false);
        cy += 12;

        if (!hintLines.isEmpty()) {
            ctx.text(tr, "Что можно было сделать:", x + 7, cy, Theme.ACCENT, false);
            cy += 12;
            for (String[] hl : hintLines) {
                ctx.text(tr, tr.plainSubstrByWidth("• " + hl[0], w - 12), x + 7, cy, Integer.parseInt(hl[1]), false);
                cy += 10;
            }
        }
        return h;
    }

    private static String armorStr(int pct) { return pct < 0 ? "—" : pct + "%"; }

    private static void drawGraph(GuiGraphicsExtractor ctx, FightLog.Report r, int x, int y, int w, int h) {
        ctx.fill(x, y, x + w, y + h, 0xFF17171D);
        if (r.ts.length < 2) return;
        long t0 = r.ts[0], t1 = Math.max(r.deathTime, r.ts[r.ts.length - 1]);
        long span = Math.max(1, t1 - t0);
        float max = 20f;
        for (float v : r.hp) max = Math.max(max, v);
        int idx = 0;
        for (int px = 0; px < w; px++) {
            long t = t0 + span * px / Math.max(1, w - 1);
            while (idx < r.ts.length - 1 && r.ts[idx + 1] <= t) idx++;
            float v = r.hp[idx];
            int bar = Math.round(h * Math.min(1f, v / max));
            if (bar > 0) ctx.fill(x + px, y + h - bar, x + px + 1, y + h, 0xFF000000 | Gradient.durability(v / max));
        }
        for (FightLog.Hit hit : r.hits) {
            int px = (int) ((hit.time - t0) * (w - 1) / span);
            if (px >= 0 && px < w) ctx.fill(x + px, y, x + px + 1, y + h, 0xCCFF3030);
        }
    }

    private static List<String[]> hintsFor(FightLog.Report r) {
        List<String[]> l = new ArrayList<>();
        int amber = 0xFFFFC04C, red = 0xFFFF6B6B, dim = 0xFFB0B0BA;
        if (r.totems > 0 && !r.totemInHand) l.add(new String[]{"Тотем лежал в инвентаре, но не в руке (" + r.totems + ")", Integer.toString(red)});
        if (r.popped > 0) l.add(new String[]{"Тотемов потеряно за сессию: " + r.popped, Integer.toString(dim)});
        if (r.egapples > 0) l.add(new String[]{"Не съедено чар. яблок: " + r.egapples, Integer.toString(amber)});
        if (r.gapples > 0) l.add(new String[]{"Не съедено золотых яблок: " + r.gapples, Integer.toString(amber)});
        if (r.potions > 0) l.add(new String[]{"Не использовано зелий: " + r.potions, Integer.toString(amber)});
        if (r.pearls > 0 && r.cause.equals("Удар")) l.add(new String[]{"Была жемчужина Края (" + r.pearls + ") — можно было отступить", Integer.toString(dim)});
        String[] names = {"шлем", "нагрудник", "поножи", "ботинки"};
        for (int i = 0; i < 4; i++) {
            if (r.armorPct[i] >= 0 && r.armorPct[i] < 25) {
                l.add(new String[]{"Броня изношена: " + names[i] + " " + r.armorPct[i] + "%", Integer.toString(red)});
            }
        }
        if (r.hitsDealt == 0 && !r.hits.isEmpty()) l.add(new String[]{"Вы не успели нанести ни одного удара", Integer.toString(dim)});
        if (r.cause.equals("Падение")) l.add(new String[]{"Урон от падения: ведро воды или элитры спасли бы", Integer.toString(amber)});
        if (r.cause.equals("Взрыв")) l.add(new String[]{"Взрыв: держите дистанцию и тотем в руке", Integer.toString(amber)});
        if (l.size() > 6) l = l.subList(0, 6);
        return l;
    }
}
