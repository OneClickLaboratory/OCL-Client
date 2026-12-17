package dev.ocl.client.module.misc;

import dev.ocl.client.gui.HotbarDragScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;

/**
 * Перестановка хотбара: по клавише появляется курсор, предметы хотбара перетаскиваются мышью.
 *
 * Обмен делается ТОЛЬКО тем, что умеет обычный игрок (без кликов по контейнеру — их серверы режут):
 * выбор слота хотбара + «поменять предметы местами с левой рукой» (клавиша F).
 * Перестановка A↔B (в левой руке изначально лежит X):
 *   1) выбрать слот A, F   -> в руке a, в слоте A лежит X
 *   2) выбрать слот B, F   -> в руке b, в слоте B теперь a
 *   3) выбрать слот A, F   -> в слот A уходит b, в руке снова X
 *   4) вернуть слот, который был выбран до перестановки.
 * Шаги выполняются по одному за тик (пауза настраивается), пакеты идут в порядке «слот -> F».
 */
public class HotbarDragModule extends Module {
    public static HotbarDragModule INSTANCE;

    public final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_G));
    private final NumberSetting delay = add(new NumberSetting("Пауза между шагами (тики)", 1, 1, 10, 1));

    /** Шаг: {1 — сначала нажать F (обмен с левой рукой), потом выбрать слот; иначе только выбрать слот}. */
    private final ArrayDeque<int[]> steps = new ArrayDeque<>();
    private int wait;
    private Object lastPlayer;
    private boolean wasDown;

    public HotbarDragModule() {
        super("Перестановка хотбара", "Удерживай клавишу — появляется курсор: перетаскивай предметы хотбара, они меняются местами через левую руку (выбор слота + F) — даже на бегу", Category.PLAYER);
        INSTANCE = this;
        setEnabled(true);
    }

    /** Идёт ли сейчас перестановка. */
    public boolean busy() { return !steps.isEmpty(); }

    /** Поставить в очередь обмен слотов хотбара a и b (0..8). */
    public void requestSwap(int a, int b) {
        if (mc.player == null || busy() || a == b || a < 0 || a > 8 || b < 0 || b > 8) return;
        int orig = mc.player.getInventory().selectedSlot;
        steps.add(new int[]{0, a});     // выбрать A
        steps.add(new int[]{1, b});     // F (A<->рука), выбрать B
        steps.add(new int[]{1, a});     // F (B<->рука), выбрать A
        steps.add(new int[]{1, orig});  // F (A<->рука), вернуть прежний слот
        wait = 0;
    }

    private void run(int[] s) {
        ClientPlayNetworkHandler h = mc.getNetworkHandler();
        if (h == null || mc.player == null) { steps.clear(); return; }
        if (s[0] == 1) {
            h.sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ORIGIN, Direction.DOWN));
        }
        // слот ставим и локально, и пакетом — чтобы порядок «слот -> F» не зависел от момента тика
        mc.player.getInventory().selectedSlot = s[1];
        h.sendPacket(new UpdateSelectedSlotC2SPacket(s[1]));
    }

    @Override
    public void onTick() {
        if (mc.player == null) { steps.clear(); lastPlayer = null; return; }
        if (lastPlayer != mc.player) { lastPlayer = mc.player; steps.clear(); }

        if (!steps.isEmpty()) {
            if (wait > 0) wait--;
            else {
                run(steps.poll());
                wait = Math.max(0, delay.getInt() - 1);
            }
        }

        long win = mc.getWindow().getHandle();
        boolean down = key.isDown(win);
        if (!down) {
            if (mc.currentScreen instanceof HotbarDragScreen) mc.setScreen(null);
        } else if (!wasDown && mc.currentScreen == null) {
            mc.setScreen(new HotbarDragScreen());
        }
        wasDown = down;
    }

    @Override
    public void onDisable() {
        wasDown = false;
        if (mc.currentScreen instanceof HotbarDragScreen) mc.setScreen(null);
    }
}
