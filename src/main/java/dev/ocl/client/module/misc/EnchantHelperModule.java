package dev.ocl.client.module.misc;

import dev.ocl.client.gui.EnchantHelperScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.ComponentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.EnchantmentTags;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

        public int invIndex(PlayerInventory inv) {
            return switch (this) {
                case HAND -> inv.selectedSlot;
                case OFFHAND -> 40;
                case HEAD -> 39;
                case CHEST -> 38;
                case LEGS -> 37;
                case FEET -> 36;
            };
        }

        public int containerSlot(PlayerInventory inv) { return this == HAND ? 36 + inv.selectedSlot : containerSlot; }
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
        setStatus(Status.UPDATED);
        setEnabled(true);
        add(new ButtonSetting("Открыть меню зачарований", this::openMenu));
    }

    public void openMenu() {
        if (mc.player == null) return;
        mc.setScreen(new EnchantHelperScreen(mc.currentScreen));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        boolean down = key.isDown(mc.getWindow().getHandle());
        if (down && !prevDown && mc.currentScreen == null) openMenu();
        prevDown = down;
    }

    // ------------------------------------------------------------ чтение

    private static MinecraftClient client() { return MinecraftClient.getInstance(); }

    public static ItemStack stackOf(Target t) {
        MinecraftClient mc = client();
        if (mc.player == null) return ItemStack.EMPTY;
        PlayerInventory inv = mc.player.getInventory();
        return inv.getStack(t.invIndex(inv));
    }

    private static ComponentType<ItemEnchantmentsComponent> type(ItemStack s) {
        return s.isOf(Items.ENCHANTED_BOOK) ? DataComponentTypes.STORED_ENCHANTMENTS : DataComponentTypes.ENCHANTMENTS;
    }

    public static int levelOf(ItemStack s, RegistryEntry<Enchantment> e) {
        return s.getOrDefault(type(s), ItemEnchantmentsComponent.DEFAULT).getLevel(e);
    }

    public static String path(RegistryEntry<Enchantment> e) {
        return e.getKey().map(k -> k.getValue().getPath()).orElse("");
    }

    public static boolean conflicts(RegistryEntry<Enchantment> a, RegistryEntry<Enchantment> b) {
        return !a.equals(b) && (a.value().exclusiveSet().contains(b) || b.value().exclusiveSet().contains(a));
    }

    /** Зачарования, которые подходят предмету (для книги — все), важные — выше. */
    public static List<RegistryEntry<Enchantment>> applicable(ItemStack s) {
        List<RegistryEntry<Enchantment>> r = new ArrayList<>();
        MinecraftClient mc = client();
        if (mc.world == null || s.isEmpty()) return r;
        Registry<Enchantment> reg = mc.world.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
        boolean book = s.isOf(Items.ENCHANTED_BOOK) || s.isOf(Items.BOOK);
        reg.streamEntries().forEach(e -> { if (book || e.value().isSupportedItem(s)) r.add(e); });
        List<String> pr = Arrays.asList(PRIORITY);
        r.sort((a, b) -> Integer.compare(rank(pr, a), rank(pr, b)));
        return r;
    }

    private static int rank(List<String> pr, RegistryEntry<Enchantment> e) {
        int i = pr.indexOf(path(e));
        return i < 0 ? 1000 : i;
    }

    public int maxLevel(RegistryEntry<Enchantment> e) {
        return overMax.get() ? Math.max(10, e.value().getMaxLevel()) : e.value().getMaxLevel();
    }

    // ------------------------------------------------------------ изменение предмета

    /** Копия предмета с заданным уровнем зачарования (0 — убрать); несовместимые зачарования убираются. */
    public static ItemStack withLevel(ItemStack s, RegistryEntry<Enchantment> e, int level) {
        ItemStack n = s.copy();
        ComponentType<ItemEnchantmentsComponent> t = type(n);
        ItemEnchantmentsComponent.Builder b = new ItemEnchantmentsComponent.Builder(n.getOrDefault(t, ItemEnchantmentsComponent.DEFAULT));
        b.remove(x -> x.equals(e));
        if (level > 0) {
            b.remove(x -> conflicts(x, e));
            b.set(e, level);
        }
        ItemEnchantmentsComponent c = b.build();
        if (c.isEmpty()) n.remove(t); else n.set(t, c);
        return n;
    }

    /** Копия предмета с пресетом: "max" (все подходящие на максимум), "basic" (основные), "clear". */
    public ItemStack withPreset(ItemStack s, String preset) {
        ItemStack n = s.copy();
        ComponentType<ItemEnchantmentsComponent> t = type(n);
        n.remove(t);
        if (preset.equals("clear")) return n;
        ItemEnchantmentsComponent.Builder b = new ItemEnchantmentsComponent.Builder(ItemEnchantmentsComponent.DEFAULT);
        List<RegistryEntry<Enchantment>> chosen = new ArrayList<>();
        outer:
        for (RegistryEntry<Enchantment> e : applicable(s)) {
            if (!curses.get() && e.isIn(EnchantmentTags.CURSE)) continue;
            if (preset.equals("basic") && !BASIC.contains(path(e))) continue;
            for (RegistryEntry<Enchantment> c : chosen) if (conflicts(c, e)) continue outer;
            b.set(e, e.value().getMaxLevel());
            chosen.add(e);
        }
        ItemEnchantmentsComponent c = b.build();
        if (!c.isEmpty()) n.set(t, c);
        return n;
    }

    // ------------------------------------------------------------ применение

    public boolean isDirect() {
        MinecraftClient mc = client();
        String m = method.get();
        return m.equals("Креатив") || (m.equals("Авто") && mc.player != null && mc.player.isCreative());
    }

    /** Записывает изменённый предмет: в креативе напрямую, иначе командой /enchant (только предмет в руке, только добавление/повышение). */
    public void commit(Target t, ItemStack result) {
        MinecraftClient mc = client();
        if (mc.player == null || mc.interactionManager == null) return;
        PlayerInventory inv = mc.player.getInventory();
        if (isDirect()) {
            if (!mc.player.isCreative()) { Toasts.push("Enchant helper: способ «Креатив» работает только в творческом режиме"); return; }
            inv.setStack(t.invIndex(inv), result);
            mc.interactionManager.clickCreativeStack(result, t.containerSlot(inv));
            return;
        }
        if (t != Target.HAND) { Toasts.push("Без креатива зачаровать можно только предмет в руке"); return; }
        if (mc.getNetworkHandler() == null) return;
        ItemStack cur = inv.getStack(t.invIndex(inv));
        ItemEnchantmentsComponent now = cur.getOrDefault(type(cur), ItemEnchantmentsComponent.DEFAULT);
        ItemEnchantmentsComponent want = result.getOrDefault(type(result), ItemEnchantmentsComponent.DEFAULT);
        boolean removal = false;
        for (RegistryEntry<Enchantment> e : now.getEnchantments()) if (want.getLevel(e) == 0) removal = true;
        for (RegistryEntry<Enchantment> e : want.getEnchantments()) {
            int lvl = want.getLevel(e);
            if (lvl == now.getLevel(e)) continue;
            String id = e.getKey().map(k -> k.getValue().toString()).orElse(null);
            if (id != null) mc.getNetworkHandler().sendChatCommand("enchant @s " + id + " " + lvl);
        }
        if (removal) Toasts.push("Убрать зачарование командой нельзя — нужен креатив");
    }
}
