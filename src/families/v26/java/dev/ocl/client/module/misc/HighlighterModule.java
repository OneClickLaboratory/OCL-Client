package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.gui.HighlighterScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.DataStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Highlighter: слоты с выбранными предметами красятся в свой цвет в инвентаре и контейнерах.
 * Группы «цвет → набор предметов» настраиваются в отдельном окне, хранятся в config/oclclient/highlighter.json.
 */
public class HighlighterModule extends Module {
    public static HighlighterModule INSTANCE;
    private static final String FILE = "highlighter.json";

    /** Группа: один цвет и список предметов (id вида minecraft:totem_of_undying). */
    public static final class Group {
        public int rgb = 0x4C8DFF;
        public Set<String> items = new LinkedHashSet<>();

        public Group() {}
        public Group(int rgb, String... ids) {
            this.rgb = rgb;
            for (String s : ids) items.add(s);
        }
    }

    private final NumberSetting alpha = add(new NumberSetting("Непрозрачность цвета (%)", 85, 20, 100, 5));
    private List<Group> groups;
    private Map<Item, Integer> lookup;

    public HighlighterModule() {
        super("Highlighter", "Красит слоты с выбранными предметами в инвентаре в свои цвета", Category.PLAYER);
        INSTANCE = this;
        setEnabled(true);
        add(new ButtonSetting("Настроить цвета и предметы", () -> Mc26.setScreen(new HighlighterScreen(Mc26.screen()))));
    }

    public List<Group> groups() {
        if (groups == null) {
            List<Group> def = new ArrayList<>();
            def.add(new Group(0xF5C518, "minecraft:totem_of_undying"));
            def.add(new Group(0x2BC4C4, "minecraft:ender_pearl"));
            def.add(new Group(0xFF9A1F, "minecraft:golden_apple", "minecraft:enchanted_golden_apple"));
            groups = DataStore.load(FILE, new TypeToken<List<Group>>() {}.getType(), def);
            for (Group g : groups) if (g.items == null) g.items = new LinkedHashSet<>();
        }
        return groups;
    }

    /** Вызвать после любого изменения групп: сохраняет файл и сбрасывает кэш. */
    public void changed() {
        lookup = null;
        if (groups != null) DataStore.save(FILE, groups);
    }

    private Map<Item, Integer> lookup() {
        if (lookup == null) {
            Map<Item, Integer> m = new HashMap<>();
            for (Group g : groups()) {
                for (String id : g.items) {
                    net.minecraft.resources.Identifier ident = net.minecraft.resources.Identifier.tryParse(id);
                    if (ident == null) continue;
                    Item it = BuiltInRegistries.ITEM.getValue(ident);
                    m.put(it, g.rgb); // у предмета в нескольких группах — цвет последней
                }
            }
            lookup = m;
        }
        return lookup;
    }

    /** Вызывается миксином перед отрисовкой предмета в слоте. */
    public static void drawSlot(GuiGraphicsExtractor ctx, Slot slot) {
        HighlighterModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return;
        ItemStack s = slot.getItem();
        if (s.isEmpty()) return;
        Integer rgb = m.lookup().get(s.getItem());
        if (rgb == null) return;
        int a = (int) (255 * m.alpha.get() / 100.0);
        ctx.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, (a << 24) | (rgb & 0xFFFFFF));
    }
}
