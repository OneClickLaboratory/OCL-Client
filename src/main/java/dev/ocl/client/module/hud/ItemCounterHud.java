package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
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
import java.util.List;

/** Счётчик расходников для PvP: тотемы, кристаллы, яблоки, жемчуг. */
public class ItemCounterHud extends HudModule {
    private final BoolSetting totems = add(new BoolSetting("Тотемы", true));
    private final BoolSetting crystals = add(new BoolSetting("Кристаллы", true));
    private final BoolSetting apples = add(new BoolSetting("Золотые яблоки", true));
    private final BoolSetting pearls = add(new BoolSetting("Жемчуг", true));

    public ItemCounterHud() { super("Счётчик предметов", "Тотемы, кристаллы, яблоки и жемчуг в инвентаре"); }

    private int count(Item item) {
        if (HudStyleRuntime.editorPreview()) {
            if (item == Items.TOTEM_OF_UNDYING) return 2;
            if (item == Items.END_CRYSTAL) return 64;
            if (item == Items.GOLDEN_APPLE) return 8;
            if (item == Items.ENDER_PEARL) return 16;
            return 1;
        }
        if (mc.player == null) return 0;
        PlayerInventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isOf(item)) n += s.getCount();
        }
        return n;
    }

    @Override
    public int[] hudBounds() {
        int total = 8;
        int n = 0;
        if (mc.player != null || HudStyleRuntime.editorPreview()) {
            for (Item it : enabledItems()) {
                total += 18 + mc.textRenderer.getWidth(String.valueOf(count(it))) + 8;
                n++;
            }
        }
        if (n == 0) total = 100;
        return new int[]{mc.getWindow().getScaledWidth() - total - 6, mc.getWindow().getScaledHeight() - 26, total, 22};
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
    public void render(DrawContext ctx) {
        boolean preview = HudStyleRuntime.editorPreview();
        if (mc.player == null && !preview) return;
        List<Item> items = new ArrayList<>();
        if (totems.get()) items.add(Items.TOTEM_OF_UNDYING);
        if (crystals.get()) items.add(Items.END_CRYSTAL);
        if (apples.get()) items.add(Items.GOLDEN_APPLE);
        if (pearls.get()) items.add(Items.ENDER_PEARL);
        if (items.isEmpty()) {
            if (!preview) return;
            int[] b = hudBounds();
            Hud.bg(ctx, b[0], b[1], b[2], b[3]);
            ctx.drawText(mc.textRenderer, "Счётчик предметов", b[0] + 6, b[1] + 7, Theme.TEXT_DIM, true);
            return;
        }

        int total = 8;
        List<String> texts = new ArrayList<>();
        for (Item it : items) {
            String t = String.valueOf(count(it));
            texts.add(t);
            total += 18 + mc.textRenderer.getWidth(t) + 8;
        }
        int h = mc.getWindow().getScaledHeight();
        int x = mc.getWindow().getScaledWidth() - total - 6;
        int y = h - 26;
        Hud.bg(ctx, x, y, total, 22);
        int cx = x + 6;
        for (int i = 0; i < items.size(); i++) {
            ctx.drawItem(new ItemStack(items.get(i)), cx, y + 3);
            String t = texts.get(i);
            ctx.drawText(mc.textRenderer, t, cx + 18, y + 7, t.equals("0") ? Theme.TEXT_DIM : Theme.TEXT, true);
            cx += 18 + mc.textRenderer.getWidth(t) + 8;
        }
    }
}
