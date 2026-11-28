package dev.ocl.client.module.misc;

import dev.ocl.client.gui.InvTilesScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.InvTemplates;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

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
    public void onDisable() { releaseSneak(); expectedFlying = null; }

    /** В начале тика: клавиша полёта и клавиша «вниз». */
    @Override
    public void onPreTick() {
        if (mc.player == null) { expectedFlying = null; return; }
        var ab = mc.player.getAbilities();
        long w = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;

        if (flyKey.consumePress(w, free) && ab.allowFlying) {
            boolean on = !ab.flying;
            ab.flying = on;
            if (on && mc.player.isOnGround()) { // с земли ванильный полёт тут же сбрасывается — подбрасываем вверх
                Vec3d v = mc.player.getVelocity();
                mc.player.setVelocity(v.x, 0.3, v.z);
            }
            mc.player.sendAbilitiesUpdate();
        }
        // что должно остаться к концу тика, если ванильный двойной прыжок попытается переключить полёт
        expectedFlying = noDoubleJump.get() && ab.allowFlying ? Boolean.valueOf(ab.flying) : null;

        boolean want = ab.allowFlying && ab.flying && free && downKey.isDown(w);
        if (want && !sneakByUs) {
            sneakByUs = true;
            sneakWasDown = mc.options.sneakKey.isPressed();
            if (!sneakWasDown) mc.options.sneakKey.setPressed(true); // в режиме «переключать» это включает приседание
        } else if (!want && sneakByUs) {
            releaseSneak();
        }
    }

    private void releaseSneak() {
        if (!sneakByUs) return;
        sneakByUs = false;
        if (sneakWasDown || mc.options == null) return;
        KeyBinding sneak = mc.options.sneakKey;
        if (mc.options.getSneakToggled().getValue()) sneak.setPressed(true); // второе нажатие выключает приседание
        else sneak.setPressed(physicallyDown(sneak));
    }

    private boolean physicallyDown(KeyBinding kb) {
        try {
            InputUtil.Key k = InputUtil.fromTranslationKey(kb.getBoundKeyTranslationKey());
            long w = mc.getWindow().getHandle();
            if (k.getCategory() == InputUtil.Type.MOUSE) return GLFW.glfwGetMouseButton(w, k.getCode()) == GLFW.GLFW_PRESS;
            if (k.getCategory() == InputUtil.Type.KEYSYM) return GLFW.glfwGetKey(w, k.getCode()) == GLFW.GLFW_PRESS;
        } catch (Throwable ignored) {}
        return false;
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        // двойной прыжок отключён: возвращаем состояние полёта, которое было в начале тика (приземление не трогаем)
        if (expectedFlying != null) {
            var ab = mc.player.getAbilities();
            if (ab.flying != expectedFlying && !(expectedFlying && mc.player.isOnGround())) {
                ab.flying = expectedFlying;
                mc.player.sendAbilitiesUpdate();
            }
            expectedFlying = null;
        }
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
        mc.interactionManager.clickCreativeStack(stack, containerSlot(invIndex));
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
        if (t.selected >= 0 && t.selected < 9) MinecraftClient.getInstance().player.getInventory().selectedSlot = t.selected;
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

        // броня и вторая рука: надеваем только в свободные слоты, чужую экипировку не снимаем
        for (int i = InvTemplates.SIZE; i < InvTemplates.END; i++) {
            ItemStack want = t.get(i).copy();
            if (!want.isEmpty() && inv.getStack(i).isEmpty()) setSlot(i, want);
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
