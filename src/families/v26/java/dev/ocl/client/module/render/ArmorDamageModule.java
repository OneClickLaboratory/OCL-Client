package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Gradient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Окраска брони по прочности: зелёный → жёлтый → оранжевый → красный с плавным переходом. */
public class ArmorDamageModule extends Module {
    public static ArmorDamageModule INSTANCE;

    private final BoolSetting bar = add(new BoolSetting("Полоска прочности (инвентарь, хотбар)", true));
    private final BoolSetting allItems = add(new BoolSetting("Полоска для всех предметов, не только брони", false));
    private final BoolSetting slots = add(new BoolSetting("Подсветка слота с бронёй в инвентаре", true));
    private final BoolSetting hud = add(new BoolSetting("Подсветка в HUD брони", true));
    private final NumberSetting alpha = add(new NumberSetting("Яркость подсветки (%)", 45, 10, 100, 5));
    private final BoolSetting skipFull = add(new BoolSetting("Не красить целую броню", false));

    private final BoolSetting worn = add(new BoolSetting("Красить надетую броню (на игроках)", true));
    private final NumberSetting wornPower = add(new NumberSetting("Сила окраски модели (%)", 60, 10, 100, 5));

    /** Стек брони, которая рисуется прямо сейчас (выставляет миксин). */
    public static ItemStack currentWorn;

    public ArmorDamageModule() {
        super("ArmorDamage", "Цвет брони по прочности: зелёный → жёлтый → оранжевый → красный", Category.RENDER);
        INSTANCE = this;
        setEnabled(true);
    }

    public static boolean isArmor(ItemStack s) {
        if (s.isEmpty() || !s.isDamageableItem()) return false;
        var eq = s.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
        if (eq == null) return false;
        EquipmentSlot slot = eq.slot();
        return slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET;
    }

    private static float fraction(ItemStack s) {
        int max = s.getMaxDamage();
        return max <= 0 ? 1f : (max - s.getDamageValue()) / (float) max;
    }

    /** RGB для полоски прочности или -1, если стандартный цвет менять не нужно. */
    public static int barColor(ItemStack s) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.bar.get() || s.isEmpty() || !s.isDamageableItem()) return -1;
        if (!m.allItems.get() && !isArmor(s)) return -1;
        return Gradient.durability(fraction(s));
    }

    private boolean paints(ItemStack s) {
        return isArmor(s) && !(skipFull.get() && s.getDamageValue() == 0);
    }

    /** Цветная плашка под иконкой предмета в HUD. */
    public static void drawHudPlate(GuiGraphicsExtractor ctx, ItemStack s, int x, int y) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.hud.get() || !m.paints(s)) return;
        ctx.fill(x - 1, y - 1, x + 17, y + 17, plate(m, s));
    }

    /** Подсветка слота инвентаря (вызывается миксином перед отрисовкой предмета). */
    public static void drawSlotTint(GuiGraphicsExtractor ctx, Slot slot) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.slots.get()) return;
        ItemStack s = slot.getItem();
        if (!m.paints(s)) return;
        ctx.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, plate(m, s));
    }

    private static int plate(ArmorDamageModule m, ItemStack s) {
        int a = (int) (255 * m.alpha.get() / 100.0);
        return (a << 24) | Gradient.durability(fraction(s));
    }

    public static int colorOf(ItemStack s) { return 0xFF000000 | Gradient.durability(fraction(s)); }

    /** Умножает ARGB-цвет слоя брони на цвет прочности (с учётом силы окраски). */
    public static int tintWorn(int argb) {
        ArmorDamageModule m = INSTANCE;
        ItemStack s = currentWorn;
        if (m == null || !m.isEnabled() || !m.worn.get() || s == null || !m.paints(s)) return argb;
        int c = Gradient.durability(fraction(s));
        int white = 0xFFFFFF;
        int t = Gradient.lerp(white, c, (float) (m.wornPower.get() / 100.0));
        int r = ((argb >> 16) & 255) * ((t >> 16) & 255) / 255;
        int g = ((argb >> 8) & 255) * ((t >> 8) & 255) / 255;
        int b = (argb & 255) * (t & 255) / 255;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }
}
