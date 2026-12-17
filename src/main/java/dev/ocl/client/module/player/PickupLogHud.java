package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Лог подбора и расхода предметов: сравнивает инвентарь каждый тик. */
public class PickupLogHud extends HudModule {
    private static final class Entry {
        Item item; ItemStack icon; int delta; long time;
    }

    private final BoolSetting spent = add(new BoolSetting("Показывать расход", true));
    private final BoolSetting icons = add(new BoolSetting("Иконки", true));

    private Map<Item, Integer> prev;
    private Object lastWorld;
    private final List<Entry> log = new ArrayList<>();

    public PickupLogHud() { super("Лог подбора", "Что и сколько подобрал или потратил", Category.PLAYER); }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) { prev = null; return; }
        if (lastWorld != mc.world) { lastWorld = mc.world; prev = null; log.clear(); }
        Map<Item, Integer> now = new HashMap<>();
        PlayerInventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty()) now.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        if (prev != null) {
            Map<Item, Integer> diff = new HashMap<>();
            for (Map.Entry<Item, Integer> e : now.entrySet()) diff.put(e.getKey(), e.getValue() - prev.getOrDefault(e.getKey(), 0));
            for (Map.Entry<Item, Integer> e : prev.entrySet()) if (!now.containsKey(e.getKey())) diff.put(e.getKey(), -e.getValue());
            for (Map.Entry<Item, Integer> e : diff.entrySet()) {
                int d = e.getValue();
                if (d == 0 || (d < 0 && !spent.get())) continue;
                add(e.getKey(), d);
            }
        }
        prev = now;
        long t = System.currentTimeMillis();
        log.removeIf(e -> t - e.time > 4500 || e.delta == 0);
        while (log.size() > 7) log.remove(0);
    }

    private void add(Item item, int d) {
        long t = System.currentTimeMillis();
        for (Entry e : log) {
            if (e.item == item && t - e.time < 1500 && (e.delta > 0) == (d > 0)) { e.delta += d; e.time = t; return; }
        }
        Entry e = new Entry();
        e.item = item; e.icon = new ItemStack(item); e.delta = d; e.time = t;
        log.add(e);
    }

    @Override
    public int[] hudBounds() { return new int[]{6, Hud.sh() - 130, 150, 7 * 12}; }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            int[] b = hudBounds();
            ItemStack[] items = {new ItemStack(Items.DIAMOND), new ItemStack(Items.ENDER_PEARL), new ItemStack(Items.GOLDEN_APPLE)};
            int[] deltas = {2, 16, -1};
            int y = b[1] + b[3] - 12;
            for (int i = 0; i < items.length; i++) {
                int d = deltas[i];
                String txt = (d > 0 ? "+" : "") + d + " " + items[i].getName().getString();
                int color = d > 0 ? 0xFF55FF55 : 0xFFFF5555;
                int x = b[0];
                if (icons.get()) { ctx.drawItem(items[i], x, y - 4); x += 18; }
                ctx.drawText(mc.textRenderer, txt, x, y, color, true);
                y -= icons.get() ? 17 : 12;
            }
            return;
        }
        int[] b = hudBounds();
        long t = System.currentTimeMillis();
        int y = b[1] + b[3] - 12;
        for (int i = log.size() - 1; i >= 0; i--) {
            Entry e = log.get(i);
            long age = t - e.time;
            int a = age > 3500 ? (int) (255 - (age - 3500) * 255 / 1000) : 255;
            if (a < 10) continue;
            String txt = (e.delta > 0 ? "+" : "") + e.delta + " " + e.icon.getName().getString();
            int color = Hud.withAlpha(e.delta > 0 ? 0x55FF55 : 0xFF5555, a);
            int x = b[0];
            if (icons.get()) { ctx.drawItem(e.icon, x, y - 4); x += 18; }
            ctx.drawText(mc.textRenderer, txt, x, y, color, true);
            y -= icons.get() ? 17 : 12;
        }
    }
}
