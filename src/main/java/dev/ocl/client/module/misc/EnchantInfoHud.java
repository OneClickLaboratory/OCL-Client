package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.render.EnchantGlintModule;
import dev.ocl.client.module.render.EnchantGlintModule.Ench;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
        setStatus(Status.BETA);
    }

    private static String key(ItemStack s) {
        if (s == null || s.isEmpty()) return "";
        List<Ench> l = EnchantGlintModule.enchants(s);
        if (l.isEmpty()) return "";
        StringBuilder b = new StringBuilder(Registries.ITEM.getId(s.getItem()).toString());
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
        if (mc.player == null || mc.world == null) { prev = null; lastSlot = -1; return; }
        PlayerInventory inv = mc.player.getInventory();
        if (lastWorld != mc.world) { lastWorld = mc.world; prev = null; lastSlot = -1; }

        // --- подбор: в инвентаре появился зачарованный предмет, которого не было
        Map<String, Integer> now = new HashMap<>();
        Map<String, ItemStack> sample = new HashMap<>();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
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
        ItemStack held = mc.player.getMainHandStack();
        String hk = key(held);
        boolean changed = inv.selectedSlot != lastSlot || !hk.equals(lastHeld);
        if (changed && lastSlot != -1 && !picked && onHold.get() && !hk.isEmpty()) show(held);
        lastSlot = inv.selectedSlot;
        lastHeld = hk;
    }

    @Override
    public int[] hudBounds() { return new int[]{Hud.sw() / 2 - 90, Hud.sh() - 150, 180, 80}; }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            renderPreview(ctx);
            return;
        }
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

        Text title = shown.getName();
        int tw = mc.textRenderer.getWidth(title);
        int tx = cx - tw / 2;
        if (showIcon.get()) { ctx.drawItem(shown, tx - 20, y - 4); }
        ctx.drawText(mc.textRenderer, title, tx, y, Hud.withAlpha(0xFFFFFF, alpha), true);
        y += 11;
        for (int i = 0; i < n; i++) {
            Ench e = list.get(i);
            String name = Enchantment.getName(e.entry(), e.level()).getString();
            int rgb = colored.get() ? EnchantGlintModule.colorOf(e.id()) : 0xAAAAAA;
            Text t = Text.literal(name).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)));
            ctx.drawText(mc.textRenderer, t, cx - mc.textRenderer.getWidth(t) / 2, y, Hud.withAlpha(rgb, alpha), true);
            y += 10;
        }
        if (list.size() > n) {
            Text more = Text.literal("… ещё " + (list.size() - n));
            ctx.drawText(mc.textRenderer, more, cx - mc.textRenderer.getWidth(more) / 2, y, Hud.withAlpha(0x888888, alpha), true);
        }
    }

    private void renderPreview(DrawContext ctx) {
        int cx = Hud.sw() / 2;
        int y = Hud.sh() - 136;
        ItemStack icon = new ItemStack(Items.DIAMOND_SWORD);
        Text title = Text.literal("Алмазный меч");
        int tw = mc.textRenderer.getWidth(title);
        int tx = cx - tw / 2;
        if (showIcon.get()) ctx.drawItem(icon, tx - 20, y - 4);
        ctx.drawText(mc.textRenderer, title, tx, y, Hud.withAlpha(0xFFFFFF, 255), true);
        y += 11;
        String[] names = {"Острота V", "Прочность III", "Разрушение II"};
        int[] colors = {0xAAAAAA, 0x55FF55, 0x55FFFF};
        for (int i = 0; i < names.length; i++) {
            int rgb = colored.get() ? colors[i] : 0xAAAAAA;
            Text t = Text.literal(names[i]).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)));
            ctx.drawText(mc.textRenderer, t, cx - mc.textRenderer.getWidth(t) / 2, y, Hud.withAlpha(rgb, 255), true);
            y += 10;
        }
    }
}
