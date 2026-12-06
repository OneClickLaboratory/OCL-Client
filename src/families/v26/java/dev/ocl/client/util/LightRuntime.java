package dev.ocl.client.util;

import dev.ocl.client.util.LightConfig.Global;
import dev.ocl.client.util.LightConfig.Src;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Что делает система освещения каждый тик: свет у игрока (рука, вторая рука, инвентарь), свет от выброшенных предметов
 * и предметов в рамках, частицы у руки; и каждый кадр — подсветка экрана (tint) и bloom.
 * Настройки берёт из LightConfig. Вызывается из GlowItemsModule.
 */
public final class LightRuntime {
    private record Cand(String key, BlockPos pos, int level, Src src, double dist2, int salt, Vec3 at) {}

    private static Set<String> worldOwners = new HashSet<>();
    private static ItemStack invBest = ItemStack.EMPTY;
    private static long tickNo;
    private static final Random RND = new Random();

    private LightRuntime() {}

    public static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        ClientLevel w = mc.level;
        if (p == null || w == null) return;
        tickNo++;
        Global g = LightConfig.global();
        if (!g.master) { clear(); return; }

        DynLight.setIgnoreOcclusion(g.ignoreOcclusion);

        // ---- инвентарь: лучший источник (раз в 10 тиков) ----
        if (tickNo % 10 == 1) invBest = scanInventory(p);

        // ---- свет у игрока ----
        int lvl = LightConfig.resolve(p.getMainHandItem(), p.getOffhandItem(), invBest);
        DynLight.update("held", lvl, !g.dynamicUpdates);
        ColoredLight.setHeld(lvl > 0
                ? new ColoredLight.Emitter(p.getEyePosition().add(p.getViewVector(1f).scale(0.4)).add(0, -0.15, 0), LightConfig.lastColor() & 0xFFFFFF, lvl, false)
                : null);

        // ---- выброшенные предметы и рамки ----
        int every = g.performance ? 10 : g.quality >= 3 ? 2 : g.quality == 2 ? 5 : 10;
        if (tickNo % every == 0) scanWorld(mc, p, w, g);

        ColoredLight.tick(mc, g);

        // ---- частицы у руки ----
        if (!g.performance && LightConfig.lastParticles() && lvl > 0) {
            int interval = Math.max(2, 20 / Math.max(1, g.particleRate));
            if (tickNo % interval == 0) spawnParticles(w, p);
        }
    }

    private static ItemStack scanInventory(LocalPlayer p) {
        ItemStack best = ItemStack.EMPTY;
        int bestLvl = 0;
        int n = p.getInventory().getContainerSize();
        for (int i = 0; i < n; i++) {
            ItemStack s = p.getInventory().getItem(i);
            int l = LightConfig.target(s, LightConfig.INV);
            if (l > bestLvl) { bestLvl = l; best = s; }
        }
        return best;
    }

    private static void scanWorld(Minecraft mc, LocalPlayer p, ClientLevel w, Global g) {
        double r = g.quality >= 3 ? 40 : g.quality == 2 ? 24 : 12;
        AABB box = p.getBoundingBox().inflate(r);
        Vec3 pp = Compat.pos(p);
        List<Cand> list = new ArrayList<>();
        for (ItemEntity ie : w.getEntitiesOfClass(ItemEntity.class, box, e -> true)) {
            int l = LightConfig.target(ie.getItem(), LightConfig.GROUND);
            if (l <= 0) continue;
            list.add(new Cand("i" + ie.getId(), ie.blockPosition(), l, LightConfig.peek(ie.getItem().getItem()), Compat.pos(ie).distanceToSqr(pp), ie.getId(), Compat.pos(ie).add(0, 0.2, 0)));
        }
        for (ItemFrame fr : w.getEntitiesOfClass(ItemFrame.class, box, e -> true)) {
            ItemStack s = fr.getItem();
            int l = LightConfig.target(s, LightConfig.FRAME);
            if (l <= 0) continue;
            list.add(new Cand("f" + fr.getId(), fr.blockPosition(), l, LightConfig.peek(s.getItem()), Compat.pos(fr).distanceToSqr(pp), fr.getId(), Compat.pos(fr)));
        }
        list.sort((a, b) -> Double.compare(a.dist2(), b.dist2()));

        Set<String> now = new HashSet<>();
        List<ColoredLight.Emitter> emit = new ArrayList<>();
        int limit = Math.max(1, g.maxSources);
        for (int i = 0; i < list.size() && i < limit; i++) {
            Cand c = list.get(i);
            int lv = LightConfig.shapeSimple(c.level(), c.src(), c.salt());
            DynLight.updateAt(c.key(), c.pos(), lv);
            emit.add(new ColoredLight.Emitter(c.at(), c.src().color & 0xFFFFFF, lv, true));
            now.add(c.key());
        }
        ColoredLight.setWorld(emit);
        for (String old : worldOwners) if (!now.contains(old)) DynLight.release(old);
        worldOwners = now;
    }

    private static void spawnParticles(ClientLevel w, LocalPlayer p) {
        try {
            Vec3 look = p.getViewVector(1f);
            Vec3 right = new Vec3(-look.z, 0, look.x).normalize();
            Vec3 base = p.getEyePosition().add(look.scale(0.7)).add(right.scale(0.35)).add(0, -0.35, 0);
            int col = LightConfig.lastColor() & 0xFFFFFF;
            for (int i = 0; i < 2; i++) {
                Compat.addParticle(w, new DustParticleOptions(col, 0.7f),
                        base.x + (RND.nextDouble() - 0.5) * 0.3, base.y + (RND.nextDouble() - 0.2) * 0.3, base.z + (RND.nextDouble() - 0.5) * 0.3,
                        0, 0.01, 0);
            }
        } catch (Throwable ignored) {}
    }

    /** Убрать весь свет, который поставила система (выключение модуля, выход из мира, выкл. Dynamic Lighting). */
    public static void clear() {
        DynLight.update("held", 0);
        for (String k : worldOwners) DynLight.release(k);
        worldOwners = new HashSet<>();
        ColoredLight.clear();
        LightConfig.stop();
    }

    // ------------------------------------------------------------------ экран

    /** Подсветка экрана цветом источника (tint) и bloom у руки. Рисуется на HUD, пока что-то светит. */
    public static void renderHud(GuiGraphicsExtractor ctx) {
        Minecraft mc = Minecraft.getInstance();
        Global g = LightConfig.global();
        if (!g.master || g.performance || mc.player == null || Mc26.screen() != null || Mc26.hideGui()) return;
        int lvl = LightConfig.shown();
        if (lvl <= 0) return;
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        int rgb = LightConfig.lastColor() & 0xFFFFFF;
        double f = lvl / 15.0;

        if (g.tint) {
            int a = (int) Math.round(34 * (g.tintStrength / 100.0) * f);
            if (a > 0) ctx.fill(0, 0, w, h, (a << 24) | rgb);
        }
        if (g.bloom) {
            int cx = (int) (w * 0.78), cy = (int) (h * 0.86);
            int R = (int) Math.min(170, h * 0.45 * (g.bloomStrength / 100.0) * (0.4 + f));
            int steps = Math.max(3, g.bloomSoft * 2);
            int perRing = Math.max(2, (int) (60.0 / steps));
            for (int i = 0; i < steps; i++) {
                int k = R - (int) ((double) R * i / steps);
                if (k < 2) break;
                int col = (perRing << 24) | rgb;
                for (int dy = -k; dy <= k; dy += 2) {
                    int half = (int) Math.sqrt((double) k * k - (double) dy * dy);
                    ctx.fill(cx - half, cy + dy, cx + half, cy + dy + 2, col);
                }
            }
        }
    }
}
