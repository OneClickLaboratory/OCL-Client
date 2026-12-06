package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Hud;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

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
        if (mc.player == null || mc.level == null) { prev = null; return; }
        if (lastWorld != mc.level) { lastWorld = mc.level; prev = null; log.clear(); }
        Map<Item, Integer> now = new HashMap<>();
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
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
    public void render(GuiGraphicsExtractor ctx) {
        int[] b = hudBounds();
        long t = System.currentTimeMillis();
        int y = b[1] + b[3] - 12;
        for (int i = log.size() - 1; i >= 0; i--) {
            Entry e = log.get(i);
            long age = t - e.time;
            int a = age > 3500 ? (int) (255 - (age - 3500) * 255 / 1000) : 255;
            if (a < 10) continue;
            String txt = (e.delta > 0 ? "+" : "") + e.delta + " " + e.icon.getHoverName().getString();
            int color = Hud.withAlpha(e.delta > 0 ? 0x55FF55 : 0xFF5555, a);
            int x = b[0];
            if (icons.get()) { ctx.item(e.icon, x, y - 4); x += 18; }
            ctx.text(mc.font, txt, x, y, color, true);
            y -= icons.get() ? 17 : 12;
        }
    }
}
