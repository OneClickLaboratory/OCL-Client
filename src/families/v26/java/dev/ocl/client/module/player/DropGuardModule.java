package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ItemClass;
import dev.ocl.client.util.Toasts;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Защита от случайного выброса: чтобы выбросить предмет, нужно нажать выброс 2–3 раза подряд.
 * Работает для клавиши Q, Ctrl+Q и выброса из инвентаря/контейнера (в том числе кликом вне окна).
 * Можно защитить всё или только выбранные типы предметов (меч, топор, броня, тотем…).
 */
public class DropGuardModule extends Module {
    public static DropGuardModule INSTANCE;
    /** Включается на время собственных выбросов клиента (например, «Мусор»), чтобы защита их не блокировала. */
    public static boolean bypass;

    private final NumberSetting presses = add(new NumberSetting("Нажатий для выброса", 2, 2, 3, 1));
    private final NumberSetting window = add(new NumberSetting("Время между нажатиями (мс)", 800, 200, 2000, 100));
    private final ModeSetting scope = add(new ModeSetting("Что защищать", "Только выбранное", "Всё", "Только выбранное"));
    private final BoolSetting swords = add(new BoolSetting("Мечи", true));
    private final BoolSetting axes = add(new BoolSetting("Топоры", true));
    private final BoolSetting tools = add(new BoolSetting("Кирки, лопаты, мотыги", false));
    private final BoolSetting ranged = add(new BoolSetting("Лук, арбалет, трезубец, булава", false));
    private final BoolSetting armor = add(new BoolSetting("Броня, элитры, щит", true));
    private final BoolSetting totems = add(new BoolSetting("Тотемы", true));
    private final BoolSetting apples = add(new BoolSetting("Золотые яблоки", false));
    private final BoolSetting pearls = add(new BoolSetting("Эндер-жемчуг", false));
    private final BoolSetting shulkers = add(new BoolSetting("Шалкеры", true));
    private final BoolSetting valuables = add(new BoolSetting("Алмазы, незерит, изумруды", false));
    private final BoolSetting enchanted = add(new BoolSetting("Любые зачарованные", true));

    private String lastKey = "";
    private int count;
    private long lastTime;

    public DropGuardModule() {
        super("Защита выброса", "Чтобы выбросить предмет, надо нажать выброс 2–3 раза; можно выбрать, какие предметы защищать", Category.PLAYER);
        INSTANCE = this;
    }

    private boolean protects(ItemStack s) {
        if (scope.is("Всё")) return true;
        return (swords.get() && ItemClass.isSword(s))
                || (axes.get() && ItemClass.isAxe(s))
                || (tools.get() && (ItemClass.isPickaxe(s) || ItemClass.isShovelOrHoe(s)))
                || (ranged.get() && ItemClass.isRanged(s))
                || (armor.get() && ItemClass.isArmor(s))
                || (totems.get() && s.is(Items.TOTEM_OF_UNDYING))
                || (apples.get() && (s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)))
                || (pearls.get() && s.is(Items.ENDER_PEARL))
                || (shulkers.get() && ItemClass.isShulker(s))
                || (valuables.get() && ItemClass.isValuable(s))
                || (enchanted.get() && ItemClass.isEnchanted(s));
    }

    /** true — выброс разрешён; false — отменить и показать подсказку. */
    public boolean allowDrop(ItemStack stack, String where) {
        if (!isEnabled() || bypass || stack == null || stack.isEmpty() || !protects(stack)) return true;
        String key = where + ":" + ItemClass.id(stack);
        long now = System.currentTimeMillis();
        if (!key.equals(lastKey) || now - lastTime > window.getInt()) count = 0;
        lastKey = key;
        lastTime = now;
        count++;
        int need = presses.getInt();
        if (count >= need) {
            count = 0;
            lastKey = "";
            return true;
        }
        Toasts.push("Защита выброса: " + stack.getHoverName().getString() + " — нажми ещё раз (" + count + "/" + need + ")");
        return false;
    }

    /** Для клика по слоту: нужно ли отменить действие. */
    public static boolean blocksClick(int slotId, ClickType type, Player player) {
        DropGuardModule g = INSTANCE;
        if (g == null || !g.isEnabled() || bypass || player == null) return false;
        AbstractContainerMenu h = player.containerMenu;
        if (type == ClickType.THROW) {
            if (slotId < 0 || slotId >= h.slots.size()) return false;
            return !g.allowDrop(h.getSlot(slotId).getItem(), "slot" + slotId);
        }
        if (type == ClickType.PICKUP && slotId == -999) { // клик вне окна: выбрасывает предмет с курсора
            return !g.allowDrop(h.getCarried(), "cursor");
        }
        return false;
    }
}
