package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.render.EnchantGlintModule;
import dev.ocl.client.module.render.EnchantGlintModule.Ench;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Пишет зачарования над хотбаром, когда берёшь предмет в руку или подбираешь/забираешь зачарованный предмет. */
public class EnchantInfoHud extends HudModule {
    private final NumberSetting seconds = add(new NumberSetting("Сколько секунд показывать", 3, 1, 10, 0.5));
    private final BoolSetting onHold = add(new BoolSetting("При взятии предмета в руку", true));
    private final BoolSetting onPickup = add(new BoolSetting("При подборе / получении предмета", true));
    private final BoolSetting colored = add(new BoolSetting("Цвета зачарований (как у блеска)", true));
    private final BoolSetting showIcon = add(new BoolSetting("Иконка предмета", true));
    private final NumberSetting maxLines = add(new NumberSetting("Максимум строк", 8, 1, 20, 1));

    private ItemStack shown = ItemStack.EMPTY;
    private long shownAt;
    private int lastSlot = -1;
    private String lastHeld = "";
    private Map<String, Integer> prev;
    private Object lastWorld;

    public EnchantInfoHud() {
        super("Зачарования при взятии", "Пишет зачарования предмета над хотбаром, когда берёшь его в руку или подбираешь", Category.PLAYER);
    }

    private static String key(ItemStack s) {
        if (s == null || s.isEmpty()) return "";
        List<Ench> l = EnchantGlintModule.enchants(s);
        if (l.isEmpty()) return "";
        StringBuilder b = new StringBuilder(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
        l.stream().sorted((a, c) -> a.id().compareTo(c.id())).forEach(e -> b.append('|').append(e.id()).append(':').append(e.level()));
        return b.toString();
    }

    private void show(ItemStack s) {
        shown = s.copy();
        shown.setCount(1);
        shownAt = System.currentTimeMillis();
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) { prev = null; lastSlot = -1; return; }
        Inventory inv = mc.player.getInventory();
        if (lastWorld != mc.level) { lastWorld = mc.level; prev = null; lastSlot = -1; }

        // --- подбор: в инвентаре появился зачарованный предмет, которого не было
        Map<String, Integer> now = new HashMap<>();
        Map<String, ItemStack> sample = new HashMap<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            String k = key(s);
            if (k.isEmpty()) continue;
            now.merge(k, s.getCount(), Integer::sum);
            sample.putIfAbsent(k, s);
        }
        boolean picked = false;
        if (prev != null && onPickup.get()) {
            for (Map.Entry<String, Integer> e : now.entrySet()) {
                if (e.getValue() > prev.getOrDefault(e.getKey(), 0)) {
                    show(sample.get(e.getKey()));
                    picked = true;
                    break;
                }
            }
        }
        prev = now;

        // --- взятие в руку (смена слота или предмета в слоте)
        ItemStack held = mc.player.getMainHandItem();
        String hk = key(held);
        boolean changed = inv.getSelectedSlot() != lastSlot || !hk.equals(lastHeld);
        if (changed && lastSlot != -1 && !picked && onHold.get() && !hk.isEmpty()) show(held);
        lastSlot = inv.getSelectedSlot();
        lastHeld = hk;
    }

    @Override
    public int[] hudBounds() { return new int[]{Hud.sw() / 2 - 90, Hud.sh() - 150, 180, 80}; }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        if (shown.isEmpty() || mc.player == null) return;
        long ms = (long) (seconds.get() * 1000);
        long age = System.currentTimeMillis() - shownAt;
        if (age > ms) return;
        int alpha = age > ms - 500 ? (int) (255 * (ms - age) / 500.0) : 255;
        if (alpha < 12) return;

        List<Ench> list = EnchantGlintModule.enchants(shown);
        if (list.isEmpty()) return;
        int n = Math.min(list.size(), maxLines.getInt());
        int cx = Hud.sw() / 2;
        int y = Hud.sh() - 64 - (n + 1) * 10;

        Component title = shown.getHoverName();
        int tw = mc.font.width(title);
        int tx = cx - tw / 2;
        if (showIcon.get()) { ctx.item(shown, tx - 20, y - 4); }
        ctx.text(mc.font, title, tx, y, Hud.withAlpha(0xFFFFFF, alpha), true);
        y += 11;
        for (int i = 0; i < n; i++) {
            Ench e = list.get(i);
            String name = Enchantment.getFullname(e.entry(), e.level()).getString();
            int rgb = colored.get() ? EnchantGlintModule.colorOf(e.id()) : 0xAAAAAA;
            Component t = Component.literal(name).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)));
            ctx.text(mc.font, t, cx - mc.font.width(t) / 2, y, Hud.withAlpha(rgb, alpha), true);
            y += 10;
        }
        if (list.size() > n) {
            Component more = Component.literal("… ещё " + (list.size() - n));
            ctx.text(mc.font, more, cx - mc.font.width(more) / 2, y, Hud.withAlpha(0x888888, alpha), true);
        }
    }
}
