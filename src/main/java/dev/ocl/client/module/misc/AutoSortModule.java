package dev.ocl.client.module.misc;

import dev.ocl.client.mixin.extra.HandledScreenAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ItemClass;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.Generic3x3ContainerScreenHandler;
import net.minecraft.screen.HopperScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Автосортировка инвентаря или контейнера (сундук, бочка, шалкер, раздатчик, воронка) по выбранному шаблону.
 * Запуск: кнопки справа от окна, либо клавиша (сортирует то, над чем стоит курсор).
 * Предметы переставляются обычными кликами, по несколько действий за тик — так же, как это делал бы игрок.
 */
public class AutoSortModule extends Module {
    public static AutoSortModule INSTANCE;

    public final ModeSetting template = add(new ModeSetting("Шаблон", "По категориям",
            "По категориям", "PvP", "Выживание", "По алфавиту", "По количеству"));
    private final KeybindSetting key = add(new KeybindSetting("Клавиша сортировки", KeybindSetting.NONE));
    private final BoolSetting hotbar = add(new BoolSetting("Сортировать и хотбар", false));
    private final BoolSetting buttons = add(new BoolSetting("Кнопки рядом с окном", true));
    private final NumberSetting speed = add(new NumberSetting("Шагов за тик", 2, 1, 6, 1));

    private List<Slot> slots;
    private int syncId = -1;
    private List<ItemStack> target;
    private boolean merged;
    private int guard;

    public AutoSortModule() {
        super("Автосортировка", "Сортирует инвентарь или сундук по шаблону: по категориям, PvP, выживание, алфавит, количество", Category.PLAYER);
        INSTANCE = this;
        setEnabled(true);
    }

    public boolean showButtons() { return buttons.get(); }

    @Override public void onDisable() { slots = null; }

    // ---------------------------------------------------------------- секции

    public static boolean supportsContainer(ScreenHandler h) {
        return h instanceof GenericContainerScreenHandler || h instanceof ShulkerBoxScreenHandler
                || h instanceof Generic3x3ContainerScreenHandler || h instanceof HopperScreenHandler;
    }

    public static boolean usable(HandledScreen<?> hs) {
        return !(hs instanceof CreativeInventoryScreen);
    }

    private List<Slot> inventorySlots(ScreenHandler h) {
        List<Slot> r = new ArrayList<>();
        if (hotbar.get()) {
            for (Slot s : h.slots) if (s.inventory == mc.player.getInventory() && s.getIndex() >= 0 && s.getIndex() <= 8) r.add(s);
            r.sort(Comparator.comparingInt(Slot::getIndex));
        }
        List<Slot> main = new ArrayList<>();
        for (Slot s : h.slots) if (s.inventory == mc.player.getInventory() && s.getIndex() >= 9 && s.getIndex() <= 35) main.add(s);
        main.sort(Comparator.comparingInt(Slot::getIndex));
        r.addAll(main);
        return r;
    }

    private List<Slot> containerSlots(ScreenHandler h) {
        List<Slot> r = new ArrayList<>();
        if (!supportsContainer(h)) return r;
        for (Slot s : h.slots) if (s.inventory != mc.player.getInventory()) r.add(s);
        r.sort(Comparator.comparingInt(s -> s.id));
        return r;
    }

    public void sortInventory() { begin(mc.player == null ? null : inventorySlots(mc.player.currentScreenHandler)); }
    public void sortContainer() { begin(mc.player == null ? null : containerSlots(mc.player.currentScreenHandler)); }

    private void begin(List<Slot> list) {
        if (mc.player == null || mc.interactionManager == null || list == null || list.isEmpty()) return;
        ScreenHandler h = mc.player.currentScreenHandler;
        if (!h.getCursorStack().isEmpty()) {
            Toasts.push("Автосортировка: сначала положи предмет с курсора");
            return;
        }
        slots = list;
        syncId = h.syncId;
        target = null;
        merged = false;
        guard = 0;
    }

    // ---------------------------------------------------------------- тик

    @Override
    public void onTick() {
        if (mc.player == null || mc.interactionManager == null) { slots = null; return; }
        if (mc.currentScreen instanceof HandledScreen<?> hs && usable(hs)) {
            boolean typing = hs.getFocused() instanceof TextFieldWidget;
            if (key.consumePress(mc.getWindow().getHandle(), !typing)) sortUnderCursor(hs);
        } else {
            key.consumePress(mc.getWindow().getHandle(), false);
        }
        run();
    }

    private void sortUnderCursor(HandledScreen<?> hs) {
        ScreenHandler h = hs.getScreenHandler();
        Slot f = null;
        try { f = ((HandledScreenAccessor) hs).ocl$getFocusedSlot(); } catch (ClassCastException ignored) {}
        boolean hoverInv = f != null && f.inventory == mc.player.getInventory();
        if (f == null || hoverInv || !supportsContainer(h)) {
            if (f == null && supportsContainer(h)) sortContainer(); else sortInventory();
        } else {
            sortContainer();
        }
    }

    private void run() {
        if (slots == null) return;
        if (mc.player.currentScreenHandler.syncId != syncId || !(mc.currentScreen instanceof HandledScreen<?>)) {
            slots = null; // окно закрыли или сменили
            return;
        }
        for (int n = 0; n < speed.getInt(); n++) {
            if (!step()) {
                if (guard > 1) Toasts.push("Отсортировано: " + template.get());
                slots = null;
                return;
            }
        }
    }

    // ---------------------------------------------------------------- алгоритм

    private void click(int slotId) {
        mc.interactionManager.clickSlot(syncId, slotId, 0, SlotActionType.PICKUP, mc.player);
    }

    private static boolean sameItem(ItemStack a, ItemStack b) {
        return !a.isEmpty() && !b.isEmpty() && ItemStack.areItemsAndComponentsEqual(a, b);
    }

    private static boolean sameExact(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return a.isEmpty() && b.isEmpty();
        return ItemStack.areItemsAndComponentsEqual(a, b) && a.getCount() == b.getCount();
    }

    /** Один шаг: true — что-то сделали, false — всё готово (или превысили лимит). */
    private boolean step() {
        if (++guard > 700) return false;
        ScreenHandler h = mc.player.currentScreenHandler;
        if (!h.getCursorStack().isEmpty()) return false;

        if (!merged) {
            if (mergeOnce()) return true;
            merged = true;
        }
        if (target == null) buildTarget();

        for (int i = 0; i < slots.size(); i++) {
            Slot si = slots.get(i);
            if (sameExact(si.getStack(), target.get(i))) continue;
            ItemStack want = target.get(i);
            if (want.isEmpty()) return false; // не должно случаться; не рискуем зациклиться
            for (int j = i + 1; j < slots.size(); j++) {
                Slot sj = slots.get(j);
                if (!sameExact(sj.getStack(), want)) continue;
                click(sj.id);
                click(si.id);
                if (!h.getCursorStack().isEmpty()) click(sj.id);
                return true;
            }
            return false; // нужного стака не нашлось (сервер расходится с клиентом) — останавливаемся
        }
        return false;
    }

    /** Склеивает недобранные стаки одного предмета. */
    private boolean mergeOnce() {
        ScreenHandler h = mc.player.currentScreenHandler;
        for (int a = 0; a < slots.size(); a++) {
            ItemStack sa = slots.get(a).getStack();
            if (sa.isEmpty() || sa.getCount() >= sa.getMaxCount()) continue;
            for (int b = a + 1; b < slots.size(); b++) {
                ItemStack sb = slots.get(b).getStack();
                if (sb.isEmpty() || sb.getCount() >= sb.getMaxCount() || !sameItem(sa, sb)) continue;
                click(slots.get(b).id);
                click(slots.get(a).id);
                if (!h.getCursorStack().isEmpty()) click(slots.get(b).id);
                return true;
            }
        }
        return false;
    }

    private void buildTarget() {
        List<ItemStack> items = new ArrayList<>();
        for (Slot s : slots) if (!s.getStack().isEmpty()) items.add(s.getStack().copy());
        items.sort(comparator());
        target = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) target.add(i < items.size() ? items.get(i) : ItemStack.EMPTY);
    }

    // ---------------------------------------------------------------- шаблоны

    private int rank(ItemStack s) {
        switch (template.get()) {
            case "PvP":
                if (ItemClass.isSword(s)) return 0;
                if (ItemClass.isAxe(s)) return 1;
                if (s.isOf(Items.TOTEM_OF_UNDYING)) return 2;
                if (s.isOf(Items.ENDER_PEARL)) return 3;
                if (s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE)) return 4;
                if (ItemClass.isPotion(s)) return 5;
                if (ItemClass.isRanged(s)) return 6;
                if (ItemClass.isArmor(s)) return 7;
                if (ItemClass.isFood(s)) return 8;
                if (ItemClass.isBlock(s)) return 9;
                return 10;
            case "Выживание":
                if (ItemClass.isTool(s)) return 0;
                if (ItemClass.isWeapon(s)) return 1;
                if (ItemClass.isFood(s)) return 2;
                if (ItemClass.isBlock(s)) return 3;
                if (ItemClass.isValuable(s)) return 4;
                if (ItemClass.isArmor(s)) return 5;
                if (ItemClass.isPotion(s)) return 6;
                return 7;
            case "По алфавиту":
            case "По количеству":
                return 0;
            default: // По категориям
                if (ItemClass.isWeapon(s)) return 0;
                if (ItemClass.isTool(s)) return 1;
                if (ItemClass.isArmor(s)) return 2;
                if (ItemClass.isFood(s)) return 3;
                if (ItemClass.isPotion(s)) return 4;
                if (ItemClass.isBlock(s)) return 5;
                return 6;
        }
    }

    private Comparator<ItemStack> comparator() {
        Comparator<ItemStack> c = Comparator.comparingInt(this::rank);
        if (template.is("По количеству")) {
            c = c.thenComparing((a, b) -> Integer.compare(b.getCount(), a.getCount()));
        }
        if (template.is("По алфавиту") || template.is("По количеству")) {
            c = c.thenComparing(s -> s.getName().getString().toLowerCase());
        } else {
            c = c.thenComparing(s -> ItemClass.id(s));
        }
        return c.thenComparing((a, b) -> Boolean.compare(ItemClass.isEnchanted(b), ItemClass.isEnchanted(a)))
                .thenComparingInt(s -> s.getComponents().hashCode())
                .thenComparing((a, b) -> Integer.compare(b.getCount(), a.getCount()));
    }
}
