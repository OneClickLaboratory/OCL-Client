package dev.ocl.client.util;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LightBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Динамический свет: вокруг игрока светит так, будто в этой точке стоит источник света (факел = 14).
 * Работает чисто на клиенте: в клиентском мире (сервер об этом не знает) в воздушном блоке у головы игрока ставится
 * невидимый блок «свет» нужной силы, а при смещении возвращается прежнее состояние блока. Освещение и перестройку чанков
 * делает обычный клиентский движок света. Несколько модулей могут просить свет одновременно — берётся максимум.
 */
public final class DynLight {
    private static final Map<String, Integer> REQ = new HashMap<>();
    private static ClientWorld world;
    private static BlockPos pos;
    private static BlockState original;
    private static int level;

    private DynLight() {}

    /** Модуль owner просит свет силой lvl (0 — не нужен). Вызывать каждый тик, пока свет нужен. */
    public static void update(String owner, int lvl) {
        if (lvl <= 0) REQ.remove(owner); else REQ.put(owner, Math.min(15, lvl));
        int want = 0;
        for (int v : REQ.values()) want = Math.max(want, v);
        apply(want);
    }

    private static boolean free(ClientWorld w, BlockPos p) {
        BlockState s = w.getBlockState(p);
        return s.isAir() || (p.equals(pos) && s.isOf(Blocks.LIGHT));
    }

    private static void restore() {
        if (world != null && pos != null && original != null) {
            try {
                if (world.getBlockState(pos).isOf(Blocks.LIGHT)) world.setBlockState(pos, original, Block.NOTIFY_LISTENERS);
            } catch (Throwable ignored) {}
        }
        pos = null;
        original = null;
        level = 0;
    }

    private static void apply(int want) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (w == null || p == null) { world = null; pos = null; original = null; level = 0; return; }
        if (w != world) { world = w; pos = null; original = null; level = 0; }
        try {
            if (want <= 0) { if (pos != null) restore(); return; }
            BlockPos feet = p.getBlockPos();
            BlockPos[] cand = {BlockPos.ofFloored(p.getEyePos()), feet.up(), feet, feet.up(2)};
            BlockPos target = null;
            for (BlockPos c : cand) if (free(w, c)) { target = c; break; }
            if (target == null) { if (pos != null) restore(); return; }
            if (pos != null && !pos.equals(target)) restore();
            if (pos == null) {
                original = w.getBlockState(target);
                pos = target.toImmutable();
                level = 0;
            }
            if (level != want) {
                w.setBlockState(pos, Blocks.LIGHT.getDefaultState().with(LightBlock.LEVEL_15, want), Block.NOTIFY_LISTENERS);
                level = want;
            }
        } catch (Throwable t) {
            pos = null;
            original = null;
            level = 0;
        }
    }

    /** Убрать свет (выход из мира, выключение). */
    public static void clear() {
        REQ.clear();
        if (pos != null) restore();
    }
}
