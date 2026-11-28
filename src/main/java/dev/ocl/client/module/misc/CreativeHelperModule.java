package dev.ocl.client.module.misc;

import dev.ocl.client.gui.InvTilesScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.InvTemplates;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Creative helper: сохранение и загрузка инвентарей для стройки (только в творческом режиме).
 * По клавише открывается меню; ЛКМ по инвентарю заменяет текущий, ПКМ — контекстное меню (заменить / добавить).
 * Предметы всегда встают в те же слоты, что и в сохранённом инвентаре.
 */
public class CreativeHelperModule extends Module {
    public static CreativeHelperModule INSTANCE;

    public final KeybindSetting key = add(new KeybindSetting("Клавиша: меню инвентарей", GLFW.GLFW_KEY_U));
    private boolean prevDown;
    private static long lastClosed;

    public CreativeHelperModule() {
        super("Creative helper", "Сохранённые инвентари для стройки: заменить или добавить к текущему в те же слоты", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
        add(new ButtonSetting("Открыть меню инвентарей", this::openMenu));
    }

    public static InvTilesScreen createScreen(net.minecraft.client.gui.screen.Screen parent) {
        return new InvTilesScreen(InvTemplates.BUILD, true, parent, "Creative helper — инвентари",
                "Инвентарь для стройки", "ЛКМ по слоту — предмет, ПКМ — очистить, колесо — количество");
    }

    public void openMenu() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        mc.setScreen(createScreen(mc.currentScreen));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        boolean down = key.isDown(mc.getWindow().getHandle());
        boolean free = mc.currentScreen == null;
        if (down && !prevDown && free) openMenu();
        prevDown = down;
    }

    // ------------------------------------------------------------ действия с инвентарём

    private static boolean requireCreative() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.interactionManager == null) return false;
        if (!mc.player.isCreative()) {
            Toasts.push("Creative helper: нужен творческий режим");
            return false;
        }
        return true;
    }

    /** Кладёт стак в слот инвентаря игрока (индексы PlayerInventory) и сообщает серверу. */
    private static void setSlot(int invIndex, ItemStack stack) {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.player.getInventory().setStack(invIndex, stack);
        int containerSlot = invIndex < 9 ? 36 + invIndex : invIndex;
        mc.interactionManager.clickCreativeStack(stack, containerSlot);
    }

    /** Полностью заменяет инвентарь (36 слотов) сохранённым: пустые слоты шаблона очищают слоты игрока. */
    public static boolean replaceInventory(InvTemplates.Tpl t) {
        if (!requireCreative()) return false;
        for (int i = 0; i < InvTemplates.SIZE; i++) setSlot(i, t.get(i).copy());
        Toasts.push("Инвентарь заменён: " + t.name);
        return true;
    }

    /**
     * Добавляет предметы шаблона к текущему инвентарю. Сначала — в те же слоты (пустые или с таким же предметом);
     * то, что не встало в свой слот, кладётся в первые свободные.
     */
    public static boolean addToInventory(InvTemplates.Tpl t) {
        if (!requireCreative()) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        PlayerInventory inv = mc.player.getInventory();
        java.util.List<ItemStack> leftover = new java.util.ArrayList<>();

        for (int i = 0; i < InvTemplates.SIZE; i++) {
            ItemStack want = t.get(i).copy();
            if (want.isEmpty()) continue;
            ItemStack cur = inv.getStack(i);
            if (cur.isEmpty()) {
                setSlot(i, want);
            } else if (ItemStack.areItemsAndComponentsEqual(cur, want) && cur.getCount() < cur.getMaxCount()) {
                int move = Math.min(want.getCount(), cur.getMaxCount() - cur.getCount());
                ItemStack merged = cur.copy();
                merged.setCount(cur.getCount() + move);
                setSlot(i, merged);
                want.setCount(want.getCount() - move);
                if (want.getCount() > 0) leftover.add(want);
            } else {
                leftover.add(want);
            }
        }

        int lost = 0;
        for (ItemStack s : leftover) {
            int free = -1;
            for (int i = 9; i < 36 && free < 0; i++) if (inv.getStack(i).isEmpty()) free = i;
            for (int i = 0; i < 9 && free < 0; i++) if (inv.getStack(i).isEmpty()) free = i;
            if (free < 0) { lost++; continue; }
            setSlot(free, s);
        }
        Toasts.push(lost == 0 ? "Добавлено к инвентарю: " + t.name : "Добавлено, не поместилось стаков: " + lost);
        return true;
    }
}
