package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Счётчик расходников для PvP: тотемы, кристаллы, яблоки, жемчуг. */
public class ItemCounterHud extends HudModule {
    private final BoolSetting totems = add(new BoolSetting("Тотемы", true));
    private final BoolSetting crystals = add(new BoolSetting("Кристаллы", true));
    private final BoolSetting apples = add(new BoolSetting("Золотые яблоки", true));
    private final BoolSetting pearls = add(new BoolSetting("Жемчуг", true));

    public ItemCounterHud() { super("Счётчик предметов", "Тотемы, кристаллы, яблоки и жемчуг в инвентаре"); }

    private int count(Item item) {
        Inventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) n += s.getCount();
        }
        return n;
    }

    @Override
    public int[] hudBounds() {
        int total = 8;
        int n = 0;
        if (mc.player != null) {
            for (Item it : enabledItems()) {
                total += 18 + mc.font.width(String.valueOf(count(it))) + 8;
                n++;
            }
        }
        if (n == 0) total = 100;
        return new int[]{mc.getWindow().getGuiScaledWidth() - total - 6, mc.getWindow().getGuiScaledHeight() - 26, total, 22};
    }

    private List<Item> enabledItems() {
        List<Item> items = new ArrayList<>();
        if (totems.get()) items.add(Items.TOTEM_OF_UNDYING);
        if (crystals.get()) items.add(Items.END_CRYSTAL);
        if (apples.get()) items.add(Items.GOLDEN_APPLE);
        if (pearls.get()) items.add(Items.ENDER_PEARL);
        return items;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        if (mc.player == null) return;
        List<Item> items = new ArrayList<>();
        if (totems.get()) items.add(Items.TOTEM_OF_UNDYING);
        if (crystals.get()) items.add(Items.END_CRYSTAL);
        if (apples.get()) items.add(Items.GOLDEN_APPLE);
        if (pearls.get()) items.add(Items.ENDER_PEARL);
        if (items.isEmpty()) return;

        int total = 8;
        List<String> texts = new ArrayList<>();
        for (Item it : items) {
            String t = String.valueOf(count(it));
            texts.add(t);
            total += 18 + mc.font.width(t) + 8;
        }
        int h = mc.getWindow().getGuiScaledHeight();
        int x = mc.getWindow().getGuiScaledWidth() - total - 6;
        int y = h - 26;
        Render2D.round(ctx, x, y, total, 22, Theme.hudBg());
        int cx = x + 6;
        for (int i = 0; i < items.size(); i++) {
            ctx.item(new ItemStack(items.get(i)), cx, y + 3);
            String t = texts.get(i);
            ctx.text(mc.font, t, cx + 18, y + 7, t.equals("0") ? Theme.TEXT_DIM : Theme.TEXT, true);
            cx += 18 + mc.font.width(t) + 8;
        }
    }
}
