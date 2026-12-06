package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ocl.client.gui.InvTilesScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.InvTemplates;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import dev.ocl.client.util.GLFW;

/**
 * Creative helper: сохранение и загрузка инвентарей для стройки (только в творческом режиме).
 * По клавише открывается меню; ЛКМ по инвентарю заменяет текущий, ПКМ — контекстное меню (заменить / добавить).
 * Предметы всегда встают в те же слоты, что и в сохранённом инвентаре.
 */
public class CreativeHelperModule extends Module {
    public static CreativeHelperModule INSTANCE;

    public final KeybindSetting key = add(new KeybindSetting("Клавиша: меню инвентарей", GLFW.GLFW_KEY_U));
    // ---- полёт в творческом режиме ----
    private final BoolSetting noDoubleJump = add(new BoolSetting("Полёт: не включать и не выключать двойным прыжком", false));
    private final KeybindSetting flyKey = add(new KeybindSetting("Полёт: клавиша включить / выключить", KeybindSetting.NONE));
    private final KeybindSetting downKey = add(new KeybindSetting("Полёт: клавиша «вниз» (приседание в полёте)", KeybindSetting.NONE));

    private boolean prevDown;
    private Boolean expectedFlying;
    private boolean sneakByUs, sneakWasDown;
    private static long lastClosed;

    public CreativeHelperModule() {
        super("Creative helper", "Сохранённые инвентари для стройки (вместе с бронёй, второй рукой и слотом в руке) и настройки полёта: свои клавиши полёта и «вниз», без двойного прыжка", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
        add(new ButtonSetting("Открыть меню инвентарей", this::openMenu));
    }

    public static InvTilesScreen createScreen(net.minecraft.client.gui.screens.Screen parent) {
        return new InvTilesScreen(InvTemplates.BUILD, true, parent, "Creative helper — инвентари",
                "Инвентарь для стройки", "ЛКМ по слоту — предмет, ПКМ — очистить, колесо — количество");
    }

    public void openMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Mc26.setScreen(createScreen(Mc26.screen()));
    }

    @Override
    public void onDisable() { releaseSneak(); expectedFlying = null; }

    /** В начале тика: клавиша полёта и клавиша «вниз». */
    @Override
    public void onPreTick() {
        if (mc.player == null) { expectedFlying = null; return; }
        var ab = mc.player.getAbilities();
        long w = mc.getWindow().handle();
        boolean free = Mc26.screen() == null;

        if (flyKey.consumePress(w, free) && ab.mayfly) {
            boolean on = !ab.flying;
            ab.flying = on;
            if (on && mc.player.onGround()) { // с земли ванильный полёт тут же сбрасывается — подбрасываем вверх
                Vec3 v = mc.player.getDeltaMovement();
                mc.player.setDeltaMovement(v.x, 0.3, v.z);
            }
            mc.player.onUpdateAbilities();
        }
        // что должно остаться к концу тика, если ванильный двойной прыжок попытается переключить полёт
        expectedFlying = noDoubleJump.get() && ab.mayfly ? Boolean.valueOf(ab.flying) : null;

        boolean want = ab.mayfly && ab.flying && free && downKey.isDown(w);
        if (want && !sneakByUs) {
            sneakByUs = true;
            sneakWasDown = mc.options.keyShift.isDown();
            if (!sneakWasDown) mc.options.keyShift.setDown(true); // в режиме «переключать» это включает приседание
        } else if (!want && sneakByUs) {
            releaseSneak();
        }
    }

    private void releaseSneak() {
        if (!sneakByUs) return;
        sneakByUs = false;
        if (sneakWasDown || mc.options == null) return;
        KeyMapping sneak = mc.options.keyShift;
        if (mc.options.toggleCrouch().get()) sneak.setDown(true); // второе нажатие выключает приседание
        else sneak.setDown(physicallyDown(sneak));
    }

    private boolean physicallyDown(KeyMapping kb) {
        try {
            InputConstants.Key k = InputConstants.getKey(kb.saveString());
            long w = mc.getWindow().handle();
            if (k.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(w, k.getValue()) == GLFW.GLFW_PRESS;
            if (k.getType() == InputConstants.Type.KEYSYM) return GLFW.glfwGetKey(w, k.getValue()) == GLFW.GLFW_PRESS;
        } catch (Throwable ignored) {}
        return false;
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        // двойной прыжок отключён: возвращаем состояние полёта, которое было в начале тика (приземление не трогаем)
        if (expectedFlying != null) {
            var ab = mc.player.getAbilities();
            if (ab.flying != expectedFlying && !(expectedFlying && mc.player.onGround())) {
                ab.flying = expectedFlying;
                mc.player.onUpdateAbilities();
            }
            expectedFlying = null;
        }
        boolean down = key.isDown(mc.getWindow().handle());
        boolean free = Mc26.screen() == null;
        if (down && !prevDown && free) openMenu();
        prevDown = down;
    }

    // ------------------------------------------------------------ действия с инвентарём

    private static boolean requireCreative() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) return false;
        if (!mc.player.isCreative()) {
            Toasts.push("Creative helper: нужен творческий режим");
            return false;
        }
        return true;
    }

    /** Кладёт стак в слот инвентаря игрока (индексы PlayerInventory) и сообщает серверу. */
    private static void setSlot(int invIndex, ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        mc.player.getInventory().setItem(invIndex, stack);
        mc.gameMode.handleCreativeModeItemAdd(stack, containerSlot(invIndex));
    }

    /** Индекс PlayerInventory → слот экрана игрока: хотбар 36–44, броня 5–8 (шлем…ботинки), вторая рука 45. */
    private static int containerSlot(int invIndex) {
        if (invIndex < 9) return 36 + invIndex;
        if (invIndex < 36) return invIndex;
        if (invIndex < 40) return 44 - invIndex; // 36 ботинки → 8, 37 поножи → 7, 38 нагрудник → 6, 39 шлем → 5
        return 45;
    }

    /** Полностью заменяет инвентарь (36 слотов) сохранённым: пустые слоты шаблона очищают слоты игрока. */
    public static boolean replaceInventory(InvTemplates.Tpl t) {
        if (!requireCreative()) return false;
        for (int i = 0; i < InvTemplates.END; i++) setSlot(i, t.get(i).copy()); // 36–40: броня и вторая рука
        if (t.selected >= 0 && t.selected < 9) Minecraft.getInstance().player.getInventory().setSelectedSlot(t.selected);
        Toasts.push("Инвентарь заменён: " + t.name);
        return true;
    }

    /**
     * Добавляет предметы шаблона к текущему инвентарю. Сначала — в те же слоты (пустые или с таким же предметом);
     * то, что не встало в свой слот, кладётся в первые свободные.
     */
    public static boolean addToInventory(InvTemplates.Tpl t) {
        if (!requireCreative()) return false;
        Minecraft mc = Minecraft.getInstance();
        Inventory inv = mc.player.getInventory();
        java.util.List<ItemStack> leftover = new java.util.ArrayList<>();

        for (int i = 0; i < InvTemplates.SIZE; i++) {
            ItemStack want = t.get(i).copy();
            if (want.isEmpty()) continue;
            ItemStack cur = inv.getItem(i);
            if (cur.isEmpty()) {
                setSlot(i, want);
            } else if (ItemStack.isSameItemSameComponents(cur, want) && cur.getCount() < cur.getMaxStackSize()) {
                int move = Math.min(want.getCount(), cur.getMaxStackSize() - cur.getCount());
                ItemStack merged = cur.copy();
                merged.setCount(cur.getCount() + move);
                setSlot(i, merged);
                want.setCount(want.getCount() - move);
                if (want.getCount() > 0) leftover.add(want);
            } else {
                leftover.add(want);
            }
        }

        // броня и вторая рука: надеваем только в свободные слоты, чужую экипировку не снимаем
        for (int i = InvTemplates.SIZE; i < InvTemplates.END; i++) {
            ItemStack want = t.get(i).copy();
            if (!want.isEmpty() && inv.getItem(i).isEmpty()) setSlot(i, want);
        }

        int lost = 0;
        for (ItemStack s : leftover) {
            int free = -1;
            for (int i = 9; i < 36 && free < 0; i++) if (inv.getItem(i).isEmpty()) free = i;
            for (int i = 0; i < 9 && free < 0; i++) if (inv.getItem(i).isEmpty()) free = i;
            if (free < 0) { lost++; continue; }
            setSlot(free, s);
        }
        Toasts.push(lost == 0 ? "Добавлено к инвентарю: " + t.name : "Добавлено, не поместилось стаков: " + lost);
        return true;
    }
}
