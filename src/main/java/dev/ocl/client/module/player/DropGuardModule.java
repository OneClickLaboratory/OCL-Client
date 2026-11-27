package dev.ocl.client.module.player;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * Защита от выкидывания предмета: чтобы выбросить защищённый предмет,
 * нужно несколько раз подряд нажать клавишу дропа (Q / Ctrl+Q). Одиночное
 * нажатие ничего не выбрасывает — это страхует от случайного дропа.
 * Фильтр выбирает, какие предметы защищены (например, только мечи или топоры).
 */
public class DropGuardModule extends Module {
    public static DropGuardModule INSTANCE;

    private final NumberSetting presses = add(new NumberSetting("Нажатий для дропа", 2, 1, 5, 1));
    private final NumberSetting window = add(new NumberSetting("Окно нажатий (мс)", 1500, 300, 5000, 100));
    private final ModeSetting filter = add(new ModeSetting("Фильтр", "Всё",
            "Всё", "Ценные", "Оружие и инструменты", "Броня", "Мечи", "Топоры", "Ничего"));
    private final BoolSetting hint = add(new BoolSetting("Подсказка на экране", true));

    // ---- группы предметов (как в Swapper) ----
    private static final Item[] SWORDS = {Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD,
            Items.GOLDEN_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD};
    private static final Item[] AXES = {Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE,
            Items.GOLDEN_AXE, Items.DIAMOND_AXE, Items.NETHERITE_AXE};
    private static final Item[] PICKAXES = {Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE,
            Items.GOLDEN_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE};
    private static final Item[] SHOVELS = {Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL,
            Items.GOLDEN_SHOVEL, Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL};
    private static final Item[] HOES = {Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE,
            Items.GOLDEN_HOE, Items.DIAMOND_HOE, Items.NETHERITE_HOE};
    private static final Item[] WEAPONS = concat(SWORDS, AXES, PICKAXES, SHOVELS, HOES, new Item[]{
            Items.BOW, Items.CROSSBOW, Items.TRIDENT, Items.SHEARS, Items.FISHING_ROD,
            Items.FLINT_AND_STEEL, Items.MACE});
    private static final Item[] ARMOR = {
            Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS,
            Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS,
            Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
            Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS,
            Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
            Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS,
            Items.TURTLE_HELMET, Items.ELYTRA};
    private static final Item[] VALUABLE = {
            Items.TOTEM_OF_UNDYING, Items.ENDER_PEARL, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_APPLE,
            Items.ELYTRA, Items.OBSIDIAN, Items.SHULKER_BOX, Items.BEACON, Items.WIND_CHARGE, Items.END_CRYSTAL};

    private static Item[] concat(Item[]... lists) {
        int total = 0;
        for (Item[] l : lists) total += l.length;
        Item[] r = new Item[total];
        int i = 0;
        for (Item[] l : lists) for (Item x : l) r[i++] = x;
        return r;
    }

    // ---- состояние подтверждения ----
    private int count;
    private long lastTime = -1;
    private Item lastItem;
    private String lastItemName = "";

    public DropGuardModule() {
        super("Защита от дропа", "Чтобы выбросить предмет, нажми клавишу дропа несколько раз подряд", Category.PLAYER);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override
    public void onDisable() {
        count = 0;
        lastItem = null;
        lastItemName = "";
    }

    /**
     * Вызывается из миксина перед реальным дропом (Q — один предмет, Ctrl+Q — весь стак).
     * true — дроп заблокирован (ещё не набрано нажатий).
     */
    public boolean interceptDrop(boolean dropEntire) {
        if (!isEnabled() || mc.player == null) return false;
        // цель дропа — предмет в выбранном слоте хотбара
        ItemStack target = mc.player.getInventory().getMainHandStack();
        if (target.isEmpty()) { count = 0; return false; }
        if (!isProtected(target)) { count = 0; return false; }

        long now = System.currentTimeMillis();
        if (lastTime < 0 || now - lastTime > window.get()) count = 0;
        if (lastItem != null && target.getItem() != lastItem) count = 0;
        lastTime = now;
        lastItem = target.getItem();
        lastItemName = target.getName().getString();
        count++;

        if (count >= presses.getInt()) {
            count = 0; // подтверждено — разрешаем дроп и сбрасываем счётчик
            lastItem = null;
            return false;
        }
        return true; // ещё не хватает нажатий — блокируем
    }

    private boolean isProtected(ItemStack s) {
        if (s.isEmpty()) return false;
        return switch (filter.get()) {
            case "Ничего" -> false;
            case "Всё" -> true;
            case "Ценные" -> match(s, VALUABLE);
            case "Оружие и инструменты" -> match(s, WEAPONS);
            case "Броня" -> match(s, ARMOR);
            case "Мечи" -> match(s, SWORDS);
            case "Топоры" -> match(s, AXES);
            default -> false;
        };
    }

    private static boolean match(ItemStack s, Item[] items) {
        for (Item i : items) if (s.isOf(i)) return true;
        return false;
    }

    @Override
    public void renderHud(DrawContext ctx) {
        if (!hint.get() || count <= 0 || lastTime < 0) return;
        if (System.currentTimeMillis() - lastTime > window.get()) return;
        int remain = Math.max(0, presses.getInt() - count);
        if (remain <= 0) return;

        String s = "Дроп: нажми ещё " + remain + " (" + lastItemName + ")";
        int w = mc.textRenderer.getWidth(s) + 16;
        int x = mc.getWindow().getScaledWidth() / 2 - w / 2;
        int y = mc.getWindow().getScaledHeight() / 2 + 12;
        Render2D.round(ctx, x, y, w, 16, Theme.HUD_BG);
        ctx.drawText(mc.textRenderer, s, x + 8, y + 4, Theme.TEXT, true);
    }
}
