package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Lines;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Server Ghost: рисует «серверную» позицию игрока. Вы видите противника там, где он был примерно ping/2 назад,
 * а сервер проверяет удар по его актуальной позиции. Призрак — это положение цели, экстраполированное на задержку.
 * Рядом с прицелом показывается оценка серверной дистанции удара.
 */
public class ServerGhostModule extends HudModule {
    private final ModeSetting mode = add(new ModeSetting("Кого показывать", "Цель / ближайший", "Цель / ближайший", "Все игроки рядом"));
    private final NumberSetting range = add(new NumberSetting("Дистанция", 8, 3, 24, 1));
    private final NumberSetting extraMs = add(new NumberSetting("Доп. компенсация (мс)", 0, -100, 200, 5));
    private final NumberSetting interpMs = add(new NumberSetting("Сглаживание клиента (мс)", 50, 0, 150, 5));
    private final ColorSetting color = add(new ColorSetting("Цвет призрака", 0xFF4040));
    private final NumberSetting opacity = add(new NumberSetting("Непрозрачность", 0.9, 0.2, 1.0, 0.05));
    private final BoolSetting link = add(new BoolSetting("Линия до призрака", true));
    private final BoolSetting label = add(new BoolSetting("Подпись смещения", true));
    private final BoolSetting readout = add(new BoolSetting("Дистанция удара у прицела", true));
    private final NumberSetting reachLimit = add(new NumberSetting("Порог дистанции удара", 3.0, 2.5, 4.5, 0.1));

    private final Map<Integer, ArrayDeque<Vec3>> history = new HashMap<>();
    private final ArrayDeque<Vec3> meHistory = new ArrayDeque<>();
    private int ping;

    // результат для HUD
    private Player primary;
    private double serverReach = -1, clientReach = -1;

    public ServerGhostModule() {
        super("Server Ghost", "Серверная позиция противника с учётом пинга и оценка реальной дистанции удара", Category.PVP);
    }

    @Override public void onDisable() { history.clear(); meHistory.clear(); primary = null; }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) return;
        PlayerInfo me = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        ping = me == null ? 0 : me.getLatency();
        push(meHistory, Compat.pos(mc.player));
        double r2 = (range.get() + 8) * (range.get() + 8);
        for (Iterator<Map.Entry<Integer, ArrayDeque<Vec3>>> it = history.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            var ent = mc.level.getEntity(en.getKey());
            if (ent == null || ent.distanceToSqr(mc.player) > r2) it.remove();
        }
        for (Player p : mc.level.players()) {
            if (p == mc.player || p.distanceToSqr(mc.player) > r2) continue;
            push(history.computeIfAbsent(p.getId(), k -> new ArrayDeque<>()), Compat.pos(p));
        }
    }

    private static void push(ArrayDeque<Vec3> q, Vec3 v) {
        q.addLast(v);
        while (q.size() > 6) q.pollFirst();
    }

    /** Скорость в блоках за тик по истории позиций. */
    private static Vec3 velocity(ArrayDeque<Vec3> q) {
        if (q == null || q.size() < 2) return Vec3.ZERO;
        Vec3 a = q.peekFirst(), b = q.peekLast();
        return b.subtract(a).scale(1.0 / (q.size() - 1));
    }

    private double leadTicks() {
        return Math.max(0.0, (ping / 2.0 + extraMs.get() + interpMs.get()) / 50.0);
    }

    private Player pickPrimary() {
        if (mc.player == null || mc.level == null) return null;
        Player best = null;
        if (CombatTracker.target instanceof Player t && !t.isRemoved()
                && System.currentTimeMillis() - CombatTracker.targetTime < 10000
                && t.distanceToSqr(mc.player) <= range.get() * range.get()) {
            best = t;
        }
        if (best == null) {
            double bd = range.get() * range.get();
            for (Player p : mc.level.players()) {
                if (p == mc.player || p.isSpectator()) continue;
                double d = p.distanceToSqr(mc.player);
                if (d < bd) { bd = d; best = p; }
            }
        }
        return best;
    }

    private static double distToBox(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.level == null || mc.player == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3 cp = Compat.cameraPos(cam);
        float td = Compat.tickDelta(mc);
        double lead = leadTicks();
        Vec3 meVel = velocity(meHistory);
        Vec3 meServerEye = mc.player.getEyePosition().subtract(meVel.scale(ping / 2.0 / 50.0));

        primary = pickPrimary();
        serverReach = clientReach = -1;
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
        int rgb = color.get();
        float a = (float) opacity.get();
        int ai = Math.round(a * 255f);
        Font tr = mc.font;
        boolean all = mode.is("Все игроки рядом");

        for (Player p : mc.level.players()) {
            if (p == mc.player || p.isSpectator()) continue;
            if (p.distanceToSqr(mc.player) > range.get() * range.get()) continue;
            if (!all && p != primary) continue;

            Vec3 vel = velocity(history.get(p.getId()));
            Vec3 lerp = p.getPosition(td);
            Vec3 ahead = vel.scale(lead);
            Vec3 shownOff = lerp.subtract(Compat.pos(p));
            AABB shown = p.getBoundingBox().move(shownOff);
            AABB ghost = shown.move(ahead);

            if (p == primary) {
                serverReach = distToBox(meServerEye, p.getBoundingBox().move(ahead));
                clientReach = distToBox(mc.player.getEyePosition(), p.getBoundingBox());
            }
            double off = ahead.length();
            if (off < 0.04) continue;

            AABB g = ghost.move(-cp.x, -cp.y, -cp.z);
            WorldCompat.drawBox(m, lines, g, ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, a);
            Vec3 from = shown.getCenter().subtract(cp), to = ghost.getCenter().subtract(cp);
            if (link.get()) Lines.line(m, lines, from.x, from.y, from.z, to.x, to.y, to.z, rgb, ai);

            if (label.get()) {
                String txt = String.format(Locale.ROOT, "+%.2fм", off);
                double dist = Math.sqrt(to.x * to.x + to.y * to.y + to.z * to.z);
                m.pushPose();
                m.translate(to.x, ghost.maxY - cp.y + 0.35, to.z);
                m.mulPose(new org.joml.Matrix4f().rotation(cam.rotation()));
                float k = (float) (Math.max(1.0, dist / 8.0) * 0.022);
                m.scale(k, -k, k);
                Matrix4f mat = m.last().pose();
                Mc26.drawInBatch(tr, txt, -tr.width(txt) / 2f, 0, 0xFF000000 | rgb, true, mat, vcp,
                        Font.DisplayMode.SEE_THROUGH, 0x50000000, 0xF000F0);
                m.popPose();
            }
        }
    }

    @Override
    public int[] hudBounds() { return new int[]{Hud.sw() / 2 + 18, Hud.sh() / 2 + 12, 128, 36}; }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        if (!readout.get() || primary == null || serverReach < 0 || mc.player == null) return;
        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        double lim = reachLimit.get();
        int col = serverReach <= lim ? 0xFF6BE675 : (serverReach <= lim + 0.5 ? 0xFFFFC04C : 0xFFFF6B6B);
        ctx.text(mc.font, String.format(Locale.ROOT, "Сервер: %.2f м", serverReach), b[0] + 7, b[1] + 4, col, true);
        double delta = serverReach - clientReach;
        ctx.text(mc.font, String.format(Locale.ROOT, "Клиент: %.2f м  (%+.2f)", clientReach, delta), b[0] + 7, b[1] + 15, Theme.TEXT, false);
        ctx.text(mc.font, String.format(Locale.ROOT, "Пинг %d мс", ping), b[0] + 7, b[1] + 25, Theme.TEXT_DIM, false);
    }
}
