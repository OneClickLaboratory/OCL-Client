package dev.ocl.client.module.pvp;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Кулдауны предметов: жемчуг, хорус, щит, золотые яблоки, ветряной заряд. */
public class CooldownsHud extends HudModule {
    private record Entry(ItemStack stack, int ticks, BoolSetting on) {}

    private final List<Entry> entries = new ArrayList<>();

    public CooldownsHud() {
        super("Кулдауны", "Кулдауны жемчуга, хоруса, щита и яблок", Category.PVP);
        entries.add(new Entry(new ItemStack(Items.ENDER_PEARL), 20, add(new BoolSetting("Жемчуг", true))));
        entries.add(new Entry(new ItemStack(Items.CHORUS_FRUIT), 20, add(new BoolSetting("Хорус", true))));
        entries.add(new Entry(new ItemStack(Items.SHIELD), 100, add(new BoolSetting("Щит", true))));
        entries.add(new Entry(new ItemStack(Items.GOLDEN_APPLE), 0, add(new BoolSetting("Золотое яблоко", true))));
        entries.add(new Entry(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE), 0, add(new BoolSetting("Зачар. яблоко", true))));
        entries.add(new Entry(new ItemStack(Items.WIND_CHARGE), 10, add(new BoolSetting("Ветряной заряд", true))));
    }

    @Override
    public int[] hudBounds() {
        return new int[]{Hud.sw() / 2 - 60, Hud.sh() / 2 + 36, 120, 30};
    }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            renderPreview(ctx);
            return;
        }
        if (mc.player == null) return;
        List<float[]> active = new ArrayList<>();
        List<Entry> act = new ArrayList<>();
        for (Entry e : entries) {
            if (!e.on.get()) continue;
            float p = mc.player.getItemCooldownManager().getCooldownProgress(e.stack, 0f);
            if (p > 0.001f) { act.add(e); active.add(new float[]{p}); }
        }
        if (act.isEmpty()) return;
        int cell = 30;
        int[] b = hudBounds();
        int x0 = b[0] + b[2] / 2 - act.size() * cell / 2;
        for (int i = 0; i < act.size(); i++) {
            Entry e = act.get(i);
            float p = active.get(i)[0];
            int x = x0 + i * cell, y = b[1];
            ctx.drawItem(e.stack, x + 7, y);
            ctx.fill(x + 3, y + 18, x + cell - 3, y + 21, 0xFF2A2A30);
            ctx.fill(x + 3, y + 18, x + 3 + (int) ((cell - 6) * (1f - p)), y + 21, 0xFF4C8DFF);
            String t = e.ticks > 0 ? String.format(Locale.ROOT, "%.1fс", p * e.ticks / 20f) : (int) (p * 100) + "%";
            ctx.drawText(mc.textRenderer, t, x + (cell - mc.textRenderer.getWidth(t)) / 2, y + 23, 0xFFFFFFFF, true);
        }
    }

    private void renderPreview(DrawContext ctx) {
        List<Entry> act = new ArrayList<>();
        for (Entry e : entries) {
            if (e.on.get()) act.add(e);
            if (act.size() >= 3) break;
        }
        int cell = 30;
        int[] b = hudBounds();
        if (act.isEmpty()) {
            String t = "Кулдауны";
            ctx.drawText(mc.textRenderer, t, b[0] + (b[2] - mc.textRenderer.getWidth(t)) / 2, b[1] + 10, 0xFFFFFFFF, true);
            return;
        }
        float[] demo = {0.35f, 0.6f, 0.75f};
        int x0 = b[0] + b[2] / 2 - act.size() * cell / 2;
        for (int i = 0; i < act.size(); i++) {
            Entry e = act.get(i);
            float p = demo[i % demo.length];
            int x = x0 + i * cell, y = b[1];
            ctx.drawItem(e.stack, x + 7, y);
            ctx.fill(x + 3, y + 18, x + cell - 3, y + 21, 0xFF2A2A30);
            ctx.fill(x + 3, y + 18, x + 3 + (int) ((cell - 6) * (1f - p)), y + 21, 0xFF4C8DFF);
            String t = e.ticks > 0 ? String.format(Locale.ROOT, "%.1fс", p * e.ticks / 20f) : (int) (p * 100) + "%";
            ctx.drawText(mc.textRenderer, t, x + (cell - mc.textRenderer.getWidth(t)) / 2, y + 23, 0xFFFFFFFF, true);
        }
    }
}
