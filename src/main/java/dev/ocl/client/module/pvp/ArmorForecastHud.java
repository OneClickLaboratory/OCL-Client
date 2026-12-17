package dev.ocl.client.module.pvp;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.EnchantUtil;
import dev.ocl.client.util.Gradient;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Armor Forecast: сколько ударов (и секунд боя) ещё выдержит каждая часть брони. Прогноз строится по тому,
 * как реально изнашивалась броня за последнее время; пока данных мало — по ожидаемому урону врага и чарам «Прочность».
 */
public class ArmorForecastHud extends HudModule {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final String[] NAMES = {"Шлем", "Нагрудник", "Поножи", "Ботинки"};

    private static final class Track {
        Item item;
        int lastDamage = -1;
        final ArrayDeque<long[]> events = new ArrayDeque<>();   // {время, потеря прочности}
    }

    private final NumberSetting window = add(new NumberSetting("Окно наблюдения (с)", 60, 15, 300, 5));
    private final NumberSetting assumed = add(new NumberSetting("Ожидаемый урон врага (если данных нет)", 8, 2, 20, 1));
    private final NumberSetting warnHits = add(new NumberSetting("Предупреждать при ударах ≤", 6, 1, 30, 1));
    private final BoolSetting alert = add(new BoolSetting("Предупреждение о скорой поломке", true));
    private final BoolSetting sound = add(new BoolSetting("Звук предупреждения", true));
    private final BoolSetting time = add(new BoolSetting("Оценка времени боя", true));

    private final Track[] tracks = {new Track(), new Track(), new Track(), new Track()};

    public ArmorForecastHud() {
        super("Armor Forecast", "Сколько ударов ещё выдержит каждая часть брони", Category.PVP);
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        long now = System.currentTimeMillis();
        long keep = (long) window.get() * 1000L;
        for (int i = 0; i < 4; i++) {
            Track t = tracks[i];
            ItemStack s = mc.player.getEquippedStack(SLOTS[i]);
            if (s.isEmpty() || !s.isDamageable() || s.getMaxDamage() <= 0) {
                t.item = null; t.lastDamage = -1; t.events.clear();
                continue;
            }
            if (t.item != s.getItem()) {
                t.item = s.getItem(); t.lastDamage = -1; t.events.clear();
            }
            int d = s.getDamage();
            if (t.lastDamage >= 0) {
                if (d > t.lastDamage) t.events.addLast(new long[]{now, d - t.lastDamage});
                else if (d < t.lastDamage) t.events.clear();   // починка
            }
            t.lastDamage = d;
            while (!t.events.isEmpty() && now - t.events.peekFirst()[0] > keep) t.events.pollFirst();
        }
        if (alert.get()) {
            for (int i = 0; i < 4; i++) {
                float hits = hitsLeft(i);
                if (hits >= 0 && hits <= warnHits.get() && !tracks[i].events.isEmpty()
                        && now - tracks[i].events.peekLast()[0] < 15000) {
                    Alerts.raise("armor_forecast_" + i, String.format(Locale.ROOT, "%s скоро сломается (~%d уд.)",
                            NAMES[i], Math.max(0, Math.round(hits))), 0xFFFF5555, sound.get(), 8000);
                }
            }
        }
    }

    /** Средняя потеря прочности за один удар по этой части. */
    private double lossPerHit(int i, ItemStack s) {
        Track t = tracks[i];
        if (t.events.size() >= 2) {
            double sum = 0;
            for (long[] e : t.events) sum += e[1];
            return Math.max(0.1, sum / t.events.size());
        }
        double base = Math.max(1, Math.floor(assumed.get() / 4.0));
        double unb = 0.6 + 0.4 / (EnchantUtil.level(s, "unbreaking") + 1);
        return base * unb;
    }

    private boolean measured(int i) { return tracks[i].events.size() >= 2; }

    /** Ударов до поломки или -1, если брони нет. */
    private float hitsLeft(int i) {
        ItemStack s = mc.player.getEquippedStack(SLOTS[i]);
        if (s.isEmpty() || !s.isDamageable() || s.getMaxDamage() <= 0) return -1f;
        double remaining = s.getMaxDamage() - s.getDamage();
        return (float) (remaining / lossPerHit(i, s));
    }

    /** Секунд боя до поломки по реальной частоте ударов или -1. */
    private float secondsLeft(int i, float hits) {
        Track t = tracks[i];
        if (t.events.size() < 3) return -1f;
        long span = t.events.peekLast()[0] - t.events.peekFirst()[0];
        if (span < 1500) return -1f;
        double rate = (t.events.size() - 1) * 1000.0 / span;
        return (float) (hits / rate);
    }

    @Override
    public int[] hudBounds() { return new int[]{Hud.right(150), 190, 150, 6 + 4 * 18 + 12}; }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            renderPreview(ctx);
            return;
        }
        if (mc.player == null) return;
        boolean any = false;
        for (int i = 0; i < 4; i++) if (hitsLeft(i) >= 0) any = true;
        if (!any) return;
        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        ctx.drawText(mc.textRenderer, "Прогноз брони", b[0] + 7, b[1] + 3, Theme.ACCENT, true);
        int y = b[1] + 14;
        for (int i = 0; i < 4; i++) {
            ItemStack s = mc.player.getEquippedStack(SLOTS[i]);
            float hits = hitsLeft(i);
            if (hits < 0) continue;
            float frac = (s.getMaxDamage() - s.getDamage()) / (float) s.getMaxDamage();
            ctx.drawItem(s, b[0] + 5, y - 1);
            int bx = b[0] + 26, bw = 60;
            ctx.fill(bx, y + 11, bx + bw, y + 14, 0xFF2A2A30);
            ctx.fill(bx, y + 11, bx + Math.max(1, Math.round(bw * frac)), y + 14, 0xFF000000 | Gradient.durability(frac));
            ctx.drawText(mc.textRenderer, NAMES[i], bx, y, Theme.TEXT_DIM, false);
            String txt = String.format(Locale.ROOT, "~%d уд.%s", Math.max(0, Math.round(hits)), measured(i) ? "" : "*");
            int col = hits <= warnHits.get() ? 0xFFFF5555 : Theme.TEXT;
            ctx.drawText(mc.textRenderer, txt, b[0] + b[2] - 6 - mc.textRenderer.getWidth(txt), y, col, true);
            if (time.get()) {
                float sec = secondsLeft(i, hits);
                if (sec >= 0) {
                    String ts = String.format(Locale.ROOT, "~%dс", Math.round(sec));
                    ctx.drawText(mc.textRenderer, ts, b[0] + b[2] - 6 - mc.textRenderer.getWidth(ts), y + 9, Theme.TEXT_DIM, false);
                }
            }
            y += 18;
        }
        ctx.drawText(mc.textRenderer, "* оценка по ожидаемому урону", b[0] + 7, b[1] + b[3] - 10, 0xFF6A6A74, false);
    }

    private void renderPreview(DrawContext ctx) {
        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        ctx.drawText(mc.textRenderer, "Прогноз брони", b[0] + 7, b[1] + 3, Theme.ACCENT, true);
        ItemStack[] gear = {new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
                new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS)};
        int[] hits = {120, 98, 76, 54};
        float[] frac = {0.95f, 0.78f, 0.56f, 0.34f};
        int y = b[1] + 14;
        for (int i = 0; i < 4; i++) {
            ctx.drawItem(gear[i], b[0] + 5, y - 1);
            int bx = b[0] + 26, bw = 60;
            ctx.fill(bx, y + 11, bx + bw, y + 14, 0xFF2A2A30);
            ctx.fill(bx, y + 11, bx + Math.max(1, Math.round(bw * frac[i])), y + 14, 0xFF000000 | Gradient.durability(frac[i]));
            ctx.drawText(mc.textRenderer, NAMES[i], bx, y, Theme.TEXT_DIM, false);
            String txt = "~" + hits[i] + " уд.";
            int col = hits[i] <= warnHits.get() ? 0xFFFF5555 : Theme.TEXT;
            ctx.drawText(mc.textRenderer, txt, b[0] + b[2] - 6 - mc.textRenderer.getWidth(txt), y, col, true);
            y += 18;
        }
        ctx.drawText(mc.textRenderer, "* оценка по ожидаемому урону", b[0] + 7, b[1] + b[3] - 10, 0xFF6A6A74, false);
    }
}
