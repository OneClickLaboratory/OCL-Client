package dev.ocl.client.module.misc;

import dev.ocl.client.mixin.extra.HandledScreenAccessor;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.InvTemplates;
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
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Автосортировка инвентаря или контейнера (сундук, бочка, шалкер, раздатчик, воронка) по выбранному шаблону.
 * Запуск: кнопки справа от окна, либо клавиша (сортирует то, над чем стоит курсор).
 * Предметы переставляются обычными кликами, по несколько действий за тик — так же, как это делал бы игрок.
 */
public class AutoSortModule extends Module {
    public static AutoSortModule INSTANCE;

    public static final String[] BUILTIN = {"По категориям", "PvP", "Выживание", "По алфавиту", "По количеству"};
    /** Свои раскладки в списке шаблонов отличаются этим префиксом. */
    public static final String USER_PREFIX = "★ ";

    public final ModeSetting template = add(new ModeSetting("Шаблон", "По категориям", BUILTIN));
    private final KeybindSetting key = add(new KeybindSetting("Клавиша сортировки", KeybindSetting.NONE));
    private final BoolSetting hotbar = add(new BoolSetting("Сортировать и хотбар", false));
    private final BoolSetting buttons = add(new BoolSetting("Кнопки рядом с окном", true));
    private final NumberSetting speed = add(new NumberSetting("Шагов за тик", 2, 1, 6, 1));

    private List<Slot> slots;
    private int syncId = -1;
    private List<ItemStack> target;
    private boolean merged;
    private int guard;
    /** Встроенный порядок, по которому сейчас сортируем (для раскладки — порядок «лишних» предметов). */
    private String mode = "По категориям";
    /** Своя раскладка (слоты, куда какой предмет должен попасть) или null. */
    private InvTemplates.Tpl layout;

    public AutoSortModule() {
        super("Автосортировка", "Сортирует инвентарь или сундук по шаблону: по категориям, PvP, выживание, алфавит, количество", Category.PLAYER);
        INSTANCE = this;
        InvTemplates.SORT.onChange = this::refreshModes;
        refreshModes();
        setEnabled(true);
        add(new ButtonSetting("Настроить шаблоны сортировки", this::openTemplates));
    }

    /** Обновляет список шаблонов в настройке: встроенные + свои раскладки. */
    public void refreshModes() {
        List<String> l = new ArrayList<>(Arrays.asList(BUILTIN));
        for (InvTemplates.Tpl t : InvTemplates.SORT.all()) l.add(USER_PREFIX + t.name);
        template.setModes(l.toArray(new String[0]));
    }

    public void openTemplates() {
        if (mc.player == null) return;
        net.minecraft.client.gui.screen.Screen parent = mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.InventoryScreen
                ? new net.minecraft.client.gui.screen.ingame.InventoryScreen(mc.player) : null;
        mc.setScreen(new dev.ocl.client.gui.InvTilesScreen(InvTemplates.SORT, false, parent, "Шаблоны сортировки",
                "Шаблон сортировки", "Предметы в слотах — куда они должны попасть при сортировке"));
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

    private List<Slot> inventorySlots(ScreenHandler h, boolean withHotbar) {
        List<Slot> r = new ArrayList<>();
        if (withHotbar) {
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

    public void sortInventory() { sortInventory(template.get()); }
    public void sortContainer() { sortContainer(template.get()); }

    /** Сортировка инвентаря игрока: встроенный шаблон по названию или своя раскладка («★ название»). */
    public void sortInventory(String tplName) {
        if (mc.player == null) return;
        InvTemplates.Tpl l = layoutFor(tplName);
        boolean withHotbar = hotbar.get() || (l != null && l.hasHotbar());
        begin(inventorySlots(mc.player.currentScreenHandler, withHotbar), builtin(tplName), l);
    }

    /** Сортировка контейнера: для своих раскладок (они только под инвентарь игрока) берётся порядок «По категориям». */
    public void sortContainer(String tplName) {
        if (mc.player == null) return;
        begin(containerSlots(mc.player.currentScreenHandler), builtin(tplName), null);
    }

    private static InvTemplates.Tpl layoutFor(String tplName) {
        if (tplName == null || !tplName.startsWith(USER_PREFIX)) return null;
        return InvTemplates.SORT.find(tplName.substring(USER_PREFIX.length()));
    }

    private static String builtin(String tplName) {
        return Arrays.asList(BUILTIN).contains(tplName) ? tplName : "По категориям";
    }

    private void begin(List<Slot> list, String order, InvTemplates.Tpl l) {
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
        mode = order;
        layout = l;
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
            for (int j = i + 1; j < slots.size(); j++) {
                Slot sj = slots.get(j);
                if (!sameExact(sj.getStack(), want)) continue;
                if (want.isEmpty()) {
                    // в слоте i должно быть пусто: просто переносим его стак в пустой слот j
                    click(si.id);
                    click(sj.id);
                    if (!h.getCursorStack().isEmpty()) click(si.id);
                    return true;
                }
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
        if (layout != null) { buildLayoutTarget(); return; }
        List<ItemStack> items = new ArrayList<>();
        for (Slot s : slots) if (!s.getStack().isEmpty()) items.add(s.getStack().copy());
        items.sort(comparator());
        target = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) target.add(i < items.size() ? items.get(i) : ItemStack.EMPTY);
    }

    // ---------------------------------------------------------------- шаблоны

    private int rank(ItemStack s) {
        switch (mode) {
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
        if (mode.equals("По количеству")) {
            c = c.thenComparing((a, b) -> Integer.compare(b.getCount(), a.getCount()));
        }
        if (mode.equals("По алфавиту") || mode.equals("По количеству")) {
            c = c.thenComparing(s -> s.getName().getString().toLowerCase());
        } else {
            c = c.thenComparing(s -> ItemClass.id(s));
        }
        return c.thenComparing((a, b) -> Boolean.compare(ItemClass.isEnchanted(b), ItemClass.isEnchanted(a)))
                .thenComparingInt(s -> s.getComponents().hashCode())
                .thenComparing((a, b) -> Integer.compare(b.getCount(), a.getCount()));
    }

    /**
     * Раскладка: каждый слот с «меткой» в шаблоне получает такой же предмет (сначала совпадающий с компонентами,
     * потом просто тот же тип). Остальное раскладывается по категориям в слоты без метки, основной инвентарь раньше хотбара.
     */
    private void buildLayoutTarget() {
        int n = slots.size();
        ItemStack[] tgt = new ItemStack[n];
        Arrays.fill(tgt, ItemStack.EMPTY);
        List<ItemStack> pool = new ArrayList<>();
        for (Slot s : slots) if (!s.getStack().isEmpty()) pool.add(s.getStack().copy());

        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                if (!tgt[i].isEmpty()) continue;
                ItemStack mark = layout.get(slots.get(i).getIndex());
                if (mark.isEmpty()) continue;
                for (Iterator<ItemStack> it = pool.iterator(); it.hasNext(); ) {
                    ItemStack p = it.next();
                    boolean ok = pass == 0 ? sameItem(mark, p) : mark.isOf(p.getItem());
                    if (!ok) continue;
                    tgt[i] = p;
                    it.remove();
                    break;
                }
            }
        }

        pool.sort(comparator());
        List<Integer> free = new ArrayList<>();
        for (int phase = 0; phase < 4; phase++) {
            for (int i = 0; i < n; i++) {
                if (!tgt[i].isEmpty()) continue;
                boolean marked = !layout.get(slots.get(i).getIndex()).isEmpty();
                boolean hot = slots.get(i).getIndex() < 9;
                int ph = (marked ? 2 : 0) + (hot ? 1 : 0);
                if (ph == phase) free.add(i);
            }
        }
        for (int k = 0; k < pool.size() && k < free.size(); k++) tgt[free.get(k)] = pool.get(k);
        target = new ArrayList<>(Arrays.asList(tgt));
    }
}
