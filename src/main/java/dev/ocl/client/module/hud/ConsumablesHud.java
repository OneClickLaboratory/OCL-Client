package dev.ocl.client.module.hud;

import dev.ocl.client.gui.ItemPickerScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Расходники: показывает, сколько выбранных предметов лежит в инвентаре.
 * Список предметов настраивается кнопкой в настройках модуля и хранится в config/oclclient/consumables.json.
 */
public class ConsumablesHud extends HudModule {
    private static final String FILE = "consumables.json";
    private static final int PAD = 4;
    private static final int ROW_H = 18;
    private static final int ICON = 16;

    private static final String[] DEFAULT_ITEMS = {
            "minecraft:golden_apple",
            "minecraft:enchanted_golden_apple",
            "minecraft:ender_pearl",
            "minecraft:totem_of_undying",
            "minecraft:wind_charge",
            "minecraft:splash_potion"
    };

    private static final class State {
        LinkedHashSet<String> items = new LinkedHashSet<>(Arrays.asList(DEFAULT_ITEMS));
    }

    private record Row(Item item, int count) {}

    private final BoolSetting icons = add(new BoolSetting("Иконки предметов", true));
    private final BoolSetting names = add(new BoolSetting("Названия предметов", true));
    private final BoolSetting showZero = add(new BoolSetting("Показывать нули", true));

    private State state;

    public ConsumablesHud() {
        super("Расходники", "Сколько выбранных расходников лежит в инвентаре");
        add(new ButtonSetting("Выбрать предметы…", () ->
                mc.setScreen(new ItemPickerScreen(mc.currentScreen, "Расходники: выбери предметы",
                        selectedItems(), this::resetItems, this::saveItems))));
        add(new ButtonSetting("Сбросить список", this::resetItems));
    }

    private State state() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state == null) state = new State();
            if (state.items == null) state.items = new LinkedHashSet<>();
        }
        return state;
    }

    public Set<String> selectedItems() { return state().items; }

    private void saveItems() { DataStore.save(FILE, state()); }

    private void resetItems() {
        state().items.clear();
        state().items.addAll(Arrays.asList(DEFAULT_ITEMS));
        saveItems();
    }

    private List<Item> itemList() {
        List<Item> out = new ArrayList<>();
        for (String id : selectedItems()) {
            Identifier ident = Identifier.tryParse(id);
            if (ident == null || !Registries.ITEM.containsId(ident)) continue;
            Item item = Registries.ITEM.get(ident);
            if (item != Items.AIR) out.add(item);
        }
        return out;
    }

    private int count(Item item) {
        if (HudStyleRuntime.editorPreview()) return sampleCount(item);
        if (mc.player == null) return 0;
        PlayerInventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && s.isOf(item)) n += s.getCount();
        }
        return n;
    }

    private static int sampleCount(Item item) {
        if (item == Items.GOLDEN_APPLE) return 8;
        if (item == Items.ENCHANTED_GOLDEN_APPLE) return 2;
        if (item == Items.ENDER_PEARL) return 16;
        if (item == Items.TOTEM_OF_UNDYING) return 3;
        if (item == Items.WIND_CHARGE) return 12;
        if (item == Items.SPLASH_POTION) return 5;
        if (item == Items.LINGERING_POTION) return 4;
        if (item == Items.EXPERIENCE_BOTTLE) return 32;
        return 6;
    }

    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        boolean preview = HudStyleRuntime.editorPreview();
        for (Item item : itemList()) {
            int n = count(item);
            if (!showZero.get() && n <= 0 && !preview) continue;
            out.add(new Row(item, n));
        }
        return out;
    }

    private int panelWidth(List<Row> rows) {
        int w = 70;
        for (Row row : rows) {
            int nameW = names.get() ? mc.textRenderer.getWidth(row.item.getName().getString()) : 0;
            int countW = mc.textRenderer.getWidth(String.valueOf(row.count));
            int rowW = PAD + (icons.get() ? ICON + 4 : 0) + (names.get() ? nameW + 8 : 0) + countW + PAD;
            w = Math.max(w, rowW);
        }
        return w;
    }

    @Override
    public int[] hudBounds() {
        List<Row> rows = rows();
        int w = rows.isEmpty() ? 150 : panelWidth(rows);
        int h = rows.isEmpty() ? 22 : PAD * 2 + rows.size() * ROW_H;
        return new int[]{Hud.sw() - w - 6, 70, w, h};
    }

    @Override
    public void render(DrawContext ctx) {
        List<Row> rows = rows();
        boolean preview = HudStyleRuntime.editorPreview();
        if (rows.isEmpty() && !preview) return;

        int[] b = hudBounds();
        Hud.bg(ctx, b[0], b[1], b[2], b[3]);
        if (rows.isEmpty()) {
            ctx.drawText(mc.textRenderer, "Выбери предметы", b[0] + PAD, b[1] + 7, Theme.TEXT_DIM, true);
            return;
        }

        int y = b[1] + PAD;
        for (Row row : rows) {
            int color = row.count > 0 ? Theme.TEXT : Theme.TEXT_DIM;
            if (icons.get()) ctx.drawItem(new ItemStack(row.item), b[0] + PAD, y + 1);
            int tx = b[0] + PAD + (icons.get() ? ICON + 4 : 0);
            if (names.get()) {
                ctx.drawText(mc.textRenderer, row.item.getName().getString(), tx, y + 5, color, false);
            }
            String text = String.valueOf(row.count);
            int cx = b[0] + b[2] - PAD - mc.textRenderer.getWidth(text);
            ctx.drawText(mc.textRenderer, text, cx, y + 5, color, true);
            y += ROW_H;
        }
    }
}
