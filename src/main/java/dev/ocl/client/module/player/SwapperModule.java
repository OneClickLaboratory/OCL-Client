package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Swapper: по клавише меняет элитры ↔ нагрудник, а также предмет во второй руке / в основной руке
 * (например, тотем ↔ золотое яблоко). Каждое правило настраивается: клавиша, рука, два предмета.
 */
public class SwapperModule extends Module {
    private static final Map<String, Item[]> ITEMS = new LinkedHashMap<>();
    static {
        ITEMS.put("Тотем бессмертия", new Item[]{Items.TOTEM_OF_UNDYING});
        ITEMS.put("Золотое яблоко", new Item[]{Items.GOLDEN_APPLE});
        ITEMS.put("Зачарованное яблоко", new Item[]{Items.ENCHANTED_GOLDEN_APPLE});
        ITEMS.put("Эндер-жемчуг", new Item[]{Items.ENDER_PEARL});
        ITEMS.put("Щит", new Item[]{Items.SHIELD});
        ITEMS.put("Пузырёк опыта", new Item[]{Items.EXPERIENCE_BOTTLE});
        ITEMS.put("Ветряной заряд", new Item[]{Items.WIND_CHARGE});
        ITEMS.put("Фейерверк", new Item[]{Items.FIREWORK_ROCKET});
        ITEMS.put("Кристалл края", new Item[]{Items.END_CRYSTAL});
        ITEMS.put("Обсидиан", new Item[]{Items.OBSIDIAN});
        ITEMS.put("Паутина", new Item[]{Items.COBWEB});
        ITEMS.put("Булава", new Item[]{Items.MACE});
        ITEMS.put("Меч (любой)", new Item[]{Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.IRON_SWORD, Items.GOLDEN_SWORD, Items.STONE_SWORD, Items.WOODEN_SWORD});
        ITEMS.put("Топор (любой)", new Item[]{Items.NETHERITE_AXE, Items.DIAMOND_AXE, Items.IRON_AXE, Items.GOLDEN_AXE, Items.STONE_AXE, Items.WOODEN_AXE});
        ITEMS.put("Арбалет", new Item[]{Items.CROSSBOW});
        ITEMS.put("Лук", new Item[]{Items.BOW});
        ITEMS.put("Лава", new Item[]{Items.LAVA_BUCKET});
        ITEMS.put("Вода", new Item[]{Items.WATER_BUCKET});
    }
    private static final String[] NAMES = ITEMS.keySet().toArray(new String[0]);

    private static final Item[] CHEST_ORDER = {Items.NETHERITE_CHESTPLATE, Items.DIAMOND_CHESTPLATE, Items.IRON_CHESTPLATE,
            Items.CHAINMAIL_CHESTPLATE, Items.GOLDEN_CHESTPLATE, Items.LEATHER_CHESTPLATE};

    private final BoolSetting toast = add(new BoolSetting("Уведомления", true));

    private final KeybindSetting elytraKey = add(new KeybindSetting("Элитры ↔ нагрудник: клавиша", KeybindSetting.NONE));
    private final ModeSetting chestPref = add(new ModeSetting("Нагрудник", "Лучший", "Лучший", "Незеритовый", "Алмазный", "Железный", "Кольчужный", "Золотой", "Кожаный"));

    private static class Rule {
        final KeybindSetting key;
        final ModeSetting hand, a, b;
        Rule(KeybindSetting key, ModeSetting hand, ModeSetting a, ModeSetting b) { this.key = key; this.hand = hand; this.a = a; this.b = b; }
    }
    private final Rule[] rules = new Rule[3];

    public SwapperModule() {
        super("Swapper", "Свап элитр/брони и предметов в руках по клавише", Category.PLAYER);
        String[] defA = {"Тотем бессмертия", "Эндер-жемчуг", "Щит"};
        String[] defB = {"Зачарованное яблоко", "Золотое яблоко", "Тотем бессмертия"};
        for (int i = 0; i < rules.length; i++) {
            int n = i + 1;
            rules[i] = new Rule(
                    add(new KeybindSetting("Правило " + n + ": клавиша", KeybindSetting.NONE)),
                    add(new ModeSetting("Правило " + n + ": рука", "Вторая", "Вторая", "Основная")),
                    add(new ModeSetting("Правило " + n + ": предмет A", defA[i], NAMES)),
                    add(new ModeSetting("Правило " + n + ": предмет B", defB[i], NAMES)));
        }
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.interactionManager == null) return;
        long w = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;
        if (elytraKey.consumePress(w, free)) swapElytra();
        for (Rule r : rules) {
            if (r.key.consumePress(w, free)) swapHand(r);
        }
    }

    // ---------- индексы слотов ----------
    /** Номер слота в PlayerScreenHandler для индекса инвентаря игрока (0-8 хотбар, 9-35 основной). */
    private static int handlerSlot(int invIndex) { return invIndex < 9 ? 36 + invIndex : invIndex; }

    private void click(int slot, int button, SlotActionType type) {
        mc.interactionManager.clickSlot(mc.player.playerScreenHandler.syncId, slot, button, type, mc.player);
    }

    // ---------- элитры ----------
    private Item preferredChest() {
        return switch (chestPref.get()) {
            case "Незеритовый" -> Items.NETHERITE_CHESTPLATE;
            case "Алмазный" -> Items.DIAMOND_CHESTPLATE;
            case "Железный" -> Items.IRON_CHESTPLATE;
            case "Кольчужный" -> Items.CHAINMAIL_CHESTPLATE;
            case "Золотой" -> Items.GOLDEN_CHESTPLATE;
            case "Кожаный" -> Items.LEATHER_CHESTPLATE;
            default -> null;
        };
    }

    private int findChestplate(PlayerInventory inv) {
        Item pref = preferredChest();
        if (pref != null) return findItem(inv, pref);
        for (Item it : CHEST_ORDER) {
            int i = findItem(inv, it);
            if (i >= 0) return i;
        }
        return -1;
    }

    private int findItem(PlayerInventory inv, Item item) {
        for (int i = 0; i < 36; i++) if (inv.getStack(i).isOf(item)) return i;
        return -1;
    }

    private void swapElytra() {
        PlayerInventory inv = mc.player.getInventory();
        ItemStack chest = mc.player.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST);
        int src;
        String msg;
        if (chest.isOf(Items.ELYTRA)) {
            src = findChestplate(inv);
            msg = "Нагрудник надет";
            if (src < 0) { note("Нет нагрудника в инвентаре"); return; }
        } else {
            src = findItem(inv, Items.ELYTRA);
            msg = "Элитры надеты";
            if (src < 0) { note("Нет элитр в инвентаре"); return; }
        }
        int slot = handlerSlot(src);
        // 3 клика: взять предмет → положить в слот нагрудника (6) → вернуть вытесненный на место
        click(slot, 0, SlotActionType.PICKUP);
        click(6, 0, SlotActionType.PICKUP);
        click(slot, 0, SlotActionType.PICKUP);
        note(msg);
    }

    // ---------- руки ----------
    private static boolean matches(ItemStack s, String name) {
        Item[] arr = ITEMS.get(name);
        if (arr == null || s.isEmpty()) return false;
        for (Item i : arr) if (s.isOf(i)) return true;
        return false;
    }

    private int find(PlayerInventory inv, String name) {
        // сначала хотбар, потом основной инвентарь
        for (int i = 0; i < 9; i++) if (matches(inv.getStack(i), name)) return i;
        for (int i = 9; i < 36; i++) if (matches(inv.getStack(i), name)) return i;
        return -1;
    }

    private void swapHand(Rule r) {
        PlayerInventory inv = mc.player.getInventory();
        boolean off = r.hand.is("Вторая");
        ItemStack cur = off ? mc.player.getOffHandStack() : mc.player.getMainHandStack();
        String a = r.a.get(), b = r.b.get();
        // если сейчас в руке A — берём B, иначе берём A
        String want = matches(cur, a) ? b : a;
        int src = find(inv, want);
        if (src < 0 && want.equals(a)) { want = b; src = find(inv, want); }
        if (src < 0) { note("Нет в инвентаре: " + a + " / " + b); return; }

        if (off) {
            // кнопка 40 у SWAP — вторая рука
            click(handlerSlot(src), 40, SlotActionType.SWAP);
        } else if (src < 9) {
            inv.selectedSlot = src;
        } else {
            click(handlerSlot(src), inv.selectedSlot, SlotActionType.SWAP);
        }
        note(want);
    }

    private void note(String s) { if (toast.get()) Toasts.push("Swapper: " + s); }
}
