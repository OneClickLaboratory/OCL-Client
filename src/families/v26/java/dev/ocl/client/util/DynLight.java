package dev.ocl.client.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Динамический свет: в точке стоит невидимый клиентский блок «свет» нужной силы (сервер об этом не знает),
 * а при смещении возвращается прежнее состояние блока. Освещение и перестройку чанков делает обычный клиентский движок.
 * <p>
 * Есть два режима:
 * <ul>
 *   <li>update(owner, lvl) — свет у головы игрока; несколько модулей просят одновременно, берётся максимум;</li>
 *   <li>updateAt(owner, pos, lvl) — свет в произвольной точке (выброшенный предмет, рамка...), у каждого владельца своя точка.</li>
 * </ul>
 */
public final class DynLight {
    private static final class Spot {
        BlockPos pos;
        BlockState original;
        int level;
    }

    private static final String HEAD = "head";

    private static final Map<String, Integer> REQ = new HashMap<>();
    private static final Map<String, Spot> SPOTS = new HashMap<>();
    private static ClientLevel world;
    private static boolean ignoreOcclusion;
    private static boolean sticky;

    private DynLight() {}

    /** Игнорировать часть препятствий: свет можно ставить и в заменяемые блоки (трава, снег, вода). */
    public static void setIgnoreOcclusion(boolean v) { ignoreOcclusion = v; }

    /** Модуль owner просит свет силой lvl у головы игрока (0 — не нужен). Вызывать каждый тик, пока свет нужен. */
    public static void update(String owner, int lvl) { update(owner, lvl, false); }

    /** sticky = true: пока игрок рядом (до 4 блоков), свет не переставляется — меньше перестроек чанков. */
    public static void update(String owner, int lvl, boolean stickyHead) {
        if (lvl <= 0) REQ.remove(owner); else REQ.put(owner, Math.min(15, lvl));
        int want = 0;
        for (int v : REQ.values()) want = Math.max(want, v);
        sticky = stickyHead;
        applyHead(want);
    }

    /** Свет в точке pos для владельца owner. lvl ≤ 0 или pos == null — убрать. Если блок занят, свет не ставится. */
    public static void updateAt(String owner, BlockPos pos, int lvl) {
        if (pos == null || lvl <= 0) { release(owner); return; }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel w = mc.level;
        if (w == null) return;
        if (w != world) { world = w; SPOTS.clear(); }
        try {
            Spot cur = SPOTS.get(owner);
            if (cur != null && cur.pos.equals(pos)) { place(w, owner, pos, Math.min(15, lvl)); return; }
            if (!free(w, pos, null) || usedByOther(pos, owner)) { release(owner); return; }
            place(w, owner, pos, Math.min(15, lvl));
        } catch (Throwable t) {
            SPOTS.remove(owner);
        }
    }

    /** Убрать свет владельца и вернуть блок. */
    public static void release(String owner) {
        Spot s = SPOTS.remove(owner);
        if (s != null) restore(s);
    }

    private static boolean usedByOther(BlockPos p, String owner) {
        for (Map.Entry<String, Spot> e : SPOTS.entrySet()) {
            if (!e.getKey().equals(owner) && e.getValue().pos.equals(p)) return true;
        }
        return false;
    }

    private static boolean free(ClientLevel w, BlockPos p, Spot own) {
        BlockState s = w.getBlockState(p);
        if (own != null && p.equals(own.pos) && s.is(Blocks.LIGHT)) return true;
        if (s.isAir()) return true;
        return ignoreOcclusion && s.canBeReplaced() && !s.is(Blocks.LIGHT);
    }

    private static void restore(Spot s) {
        if (world == null || s == null || s.pos == null || s.original == null) return;
        try {
            if (world.getBlockState(s.pos).is(Blocks.LIGHT)) world.setBlock(s.pos, s.original, Block.UPDATE_CLIENTS);
        } catch (Throwable ignored) {}
    }

    private static void place(ClientLevel w, String owner, BlockPos pos, int lvl) {
        Spot s = SPOTS.get(owner);
        if (s != null && !s.pos.equals(pos)) { restore(s); SPOTS.remove(owner); s = null; }
        if (s == null) {
            s = new Spot();
            s.pos = pos.immutable();
            s.original = w.getBlockState(pos);
            s.level = 0;
            SPOTS.put(owner, s);
        }
        BlockState now = w.getBlockState(s.pos);
        if (!now.is(Blocks.LIGHT)) { // блок перезаписал сервер или чанк — ставим заново, а «прежним» считаем то, что там сейчас
            if (!now.is(Blocks.LIGHT)) s.original = now;
            s.level = 0;
        }
        if (s.level != lvl) {
            w.setBlock(s.pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lvl), Block.UPDATE_CLIENTS);
            s.level = lvl;
        }
    }

    private static void applyHead(int want) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel w = mc.level;
        if (w == null || p == null) { world = null; SPOTS.clear(); return; }
        if (w != world) { world = w; SPOTS.clear(); }
        try {
            if (want <= 0) { release(HEAD); return; }
            Spot cur = SPOTS.get(HEAD);
            BlockPos target = null;
            if (cur != null && sticky && cur.pos.distToCenterSqr(Compat.pos(p)) <= 16 && free(w, cur.pos, cur)) target = cur.pos;
            if (target == null) {
                BlockPos feet = p.blockPosition();
                List<BlockPos> cand = new ArrayList<>();
                cand.add(BlockPos.containing(p.getEyePosition()));
                cand.add(feet.above());
                cand.add(feet);
                cand.add(feet.above(2));
                for (BlockPos c : cand) {
                    if (free(w, c, cur) && !usedByOther(c, HEAD)) { target = c; break; }
                }
            }
            if (target == null) { release(HEAD); return; }
            place(w, HEAD, target, want);
        } catch (Throwable t) {
            SPOTS.remove(HEAD);
        }
    }

    /** Убрать весь свет (выход из мира, выключение). */
    public static void clear() {
        REQ.clear();
        for (Spot s : new ArrayList<>(SPOTS.values())) restore(s);
        SPOTS.clear();
    }
}
