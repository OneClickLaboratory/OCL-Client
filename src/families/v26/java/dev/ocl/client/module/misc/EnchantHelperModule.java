package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.EnchantHelperScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Enchant helper: по клавише открывается меню зачарований для предмета в руке (и для брони на тебе).
 * В креативе предмет меняется напрямую; без креатива — командой /enchant (нужны права оператора, только предмет в руке).
 */
public class EnchantHelperModule extends Module {
    public static EnchantHelperModule INSTANCE;

    public enum Target {
        HAND("Рука", 36), OFFHAND("Левая рука", 45), HEAD("Шлем", 5), CHEST("Нагрудник", 6), LEGS("Поножи", 7), FEET("Ботинки", 8);
        public final String title;
        private final int containerSlot;
        Target(String title, int containerSlot) { this.title = title; this.containerSlot = containerSlot; }

        public int invIndex(Inventory inv) {
            return switch (this) {
                case HAND -> inv.getSelectedSlot();
                case OFFHAND -> 40;
                case HEAD -> 39;
                case CHEST -> 38;
                case LEGS -> 37;
                case FEET -> 36;
            };
        }

        public int containerSlot(Inventory inv) { return this == HAND ? 36 + inv.getSelectedSlot() : containerSlot; }
    }

    private static final String[] PRIORITY = {
            "protection", "sharpness", "power", "efficiency", "fortune", "looting", "unbreaking", "mending",
            "density", "impaling", "loyalty", "channeling", "quick_charge", "piercing"};
    private static final Set<String> BASIC = new HashSet<>(Arrays.asList(
            "protection", "sharpness", "power", "efficiency", "fortune", "looting", "unbreaking", "mending", "feather_falling"));

    public final KeybindSetting key = add(new KeybindSetting("Клавиша: меню зачарований", GLFW.GLFW_KEY_J));
    public final ModeSetting method = add(new ModeSetting("Способ", "Авто", "Авто", "Креатив", "Команда"));
    public final BoolSetting overMax = add(new BoolSetting("Уровни выше максимума (креатив)", false));
    public final BoolSetting curses = add(new BoolSetting("Проклятия в пресетах", false));
    private boolean prevDown;

    public EnchantHelperModule() {
        super("Enchant helper", "Быстрое зачарование предмета в руке и брони по клавише", Category.PLAYER);
        INSTANCE = this;
        setEnabled(true);
        add(new ButtonSetting("Открыть меню зачарований", this::openMenu));
    }

    public void openMenu() {
        if (mc.player == null) return;
        Mc26.setScreen(new EnchantHelperScreen(Mc26.screen()));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        boolean down = key.isDown(mc.getWindow().handle());
        if (down && !prevDown && Mc26.screen() == null) openMenu();
        prevDown = down;
    }

    // ------------------------------------------------------------ чтение

    private static Minecraft client() { return Minecraft.getInstance(); }

    public static ItemStack stackOf(Target t) {
        Minecraft mc = client();
        if (mc.player == null) return ItemStack.EMPTY;
        Inventory inv = mc.player.getInventory();
        return inv.getItem(t.invIndex(inv));
    }

    private static DataComponentType<ItemEnchantments> type(ItemStack s) {
        return s.is(Items.ENCHANTED_BOOK) ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS;
    }

    public static int levelOf(ItemStack s, Holder<Enchantment> e) {
        return s.getOrDefault(type(s), ItemEnchantments.EMPTY).getLevel(e);
    }

    public static String path(Holder<Enchantment> e) {
        return e.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
    }

    public static boolean conflicts(Holder<Enchantment> a, Holder<Enchantment> b) {
        return !a.equals(b) && (a.value().exclusiveSet().contains(b) || b.value().exclusiveSet().contains(a));
    }

    /** Зачарования, которые подходят предмету (для книги — все), важные — выше. */
    public static List<Holder<Enchantment>> applicable(ItemStack s) {
        List<Holder<Enchantment>> r = new ArrayList<>();
        Minecraft mc = client();
        if (mc.level == null || s.isEmpty()) return r;
        Registry<Enchantment> reg = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        boolean book = s.is(Items.ENCHANTED_BOOK) || s.is(Items.BOOK);
        reg.listElements().forEach(e -> { if (book || e.value().isSupportedItem(s)) r.add(e); });
        List<String> pr = Arrays.asList(PRIORITY);
        r.sort((a, b) -> Integer.compare(rank(pr, a), rank(pr, b)));
        return r;
    }

    private static int rank(List<String> pr, Holder<Enchantment> e) {
        int i = pr.indexOf(path(e));
        return i < 0 ? 1000 : i;
    }

    public int maxLevel(Holder<Enchantment> e) {
        return overMax.get() ? Math.max(10, e.value().getMaxLevel()) : e.value().getMaxLevel();
    }

    // ------------------------------------------------------------ изменение предмета

    /** Копия предмета с заданным уровнем зачарования (0 — убрать); несовместимые зачарования убираются. */
    public static ItemStack withLevel(ItemStack s, Holder<Enchantment> e, int level) {
        ItemStack n = s.copy();
        DataComponentType<ItemEnchantments> t = type(n);
        ItemEnchantments.Mutable b = new ItemEnchantments.Mutable(n.getOrDefault(t, ItemEnchantments.EMPTY));
        b.removeIf(x -> x.equals(e));
        if (level > 0) {
            b.removeIf(x -> conflicts(x, e));
            b.set(e, level);
        }
        ItemEnchantments c = b.toImmutable();
        if (c.isEmpty()) n.remove(t); else n.set(t, c);
        return n;
    }

    /** Копия предмета с пресетом: "max" (все подходящие на максимум), "basic" (основные), "clear". */
    public ItemStack withPreset(ItemStack s, String preset) {
        ItemStack n = s.copy();
        DataComponentType<ItemEnchantments> t = type(n);
        n.remove(t);
        if (preset.equals("clear")) return n;
        ItemEnchantments.Mutable b = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        List<Holder<Enchantment>> chosen = new ArrayList<>();
        outer:
        for (Holder<Enchantment> e : applicable(s)) {
            if (!curses.get() && e.is(EnchantmentTags.CURSE)) continue;
            if (preset.equals("basic") && !BASIC.contains(path(e))) continue;
            for (Holder<Enchantment> c : chosen) if (conflicts(c, e)) continue outer;
            b.set(e, e.value().getMaxLevel());
            chosen.add(e);
        }
        ItemEnchantments c = b.toImmutable();
        if (!c.isEmpty()) n.set(t, c);
        return n;
    }

    // ------------------------------------------------------------ применение

    public boolean isDirect() {
        Minecraft mc = client();
        String m = method.get();
        return m.equals("Креатив") || (m.equals("Авто") && mc.player != null && mc.player.isCreative());
    }

    /** Записывает изменённый предмет: в креативе напрямую, иначе командой /enchant (только предмет в руке, только добавление/повышение). */
    public void commit(Target t, ItemStack result) {
        Minecraft mc = client();
        if (mc.player == null || mc.gameMode == null) return;
        Inventory inv = mc.player.getInventory();
        if (isDirect()) {
            if (!mc.player.isCreative()) { Toasts.push("Enchant helper: способ «Креатив» работает только в творческом режиме"); return; }
            inv.setItem(t.invIndex(inv), result);
            mc.gameMode.handleCreativeModeItemAdd(result, t.containerSlot(inv));
            return;
        }
        if (t != Target.HAND) { Toasts.push("Без креатива зачаровать можно только предмет в руке"); return; }
        if (mc.getConnection() == null) return;
        ItemStack cur = inv.getItem(t.invIndex(inv));
        ItemEnchantments now = cur.getOrDefault(type(cur), ItemEnchantments.EMPTY);
        ItemEnchantments want = result.getOrDefault(type(result), ItemEnchantments.EMPTY);
        boolean removal = false;
        for (Holder<Enchantment> e : now.keySet()) if (want.getLevel(e) == 0) removal = true;
        for (Holder<Enchantment> e : want.keySet()) {
            int lvl = want.getLevel(e);
            if (lvl == now.getLevel(e)) continue;
            String id = e.unwrapKey().map(k -> k.identifier().toString()).orElse(null);
            if (id != null) mc.getConnection().sendCommand("enchant @s " + id + " " + lvl);
        }
        if (removal) Toasts.push("Убрать зачарование командой нельзя — нужен креатив");
    }
}
