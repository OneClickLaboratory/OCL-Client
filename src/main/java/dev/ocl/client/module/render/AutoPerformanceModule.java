package dev.ocl.client.module.render;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Render2D;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.GameOptions;
import net.minecraft.particle.ParticlesMode;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;

/**
 * Auto Performance. Динамически подстраивает дальность прорисовки, частицы и дистанцию сущностей, чтобы держать
 * целевой FPS, и возвращает настройки, когда появляется запас производительности.
 * Отдельно — «Уменьшать чанки в PVP»: пока ты бьёшь игрока, дальность прорисовки плавно сужается до выбранного числа
 * и так же плавно возвращается, когда бой закончился.
 *
 * Твои собственные значения (из настроек игры) запоминаются и возвращаются при выключении модуля, выходе из мира и
 * закрытии игры. Если поменять эти настройки руками, пока модуль что-то изменил, модуль принимает новые значения как исходные.
 */
public class AutoPerformanceModule extends Module {
    public static AutoPerformanceModule INSTANCE;

    // ---- подстройка под FPS ----
    private final BoolSetting auto = add(new BoolSetting("Подстраивать под целевой FPS", true));
    private final NumberSetting target = add(new NumberSetting("Целевой FPS", 60, 20, 360, 5));
    private final NumberSetting window = add(new NumberSetting("Окно замера (сек)", 4, 2, 20, 1));
    private final NumberSetting headroom = add(new NumberSetting("Запас FPS для возврата настроек (%)", 30, 10, 100, 5));
    private final BoolSetting adjDist = add(new BoolSetting("Менять дальность прорисовки", true));
    private final NumberSetting minDist = add(new NumberSetting("Мин. дальность прорисовки (чанков)", 6, 2, 16, 1));
    private final BoolSetting adjParticles = add(new BoolSetting("Менять частицы", true));
    private final BoolSetting adjEntities = add(new BoolSetting("Менять дальность сущностей", true));
    private final NumberSetting minEntities = add(new NumberSetting("Мин. дальность сущностей (%)", 60, 50, 100, 5));

    // ---- PvP ----
    private final BoolSetting pvp = add(new BoolSetting("Уменьшать чанки в PVP", false));
    private final NumberSetting pvpDist = add(new NumberSetting("Чанков в PVP", 6, 2, 16, 1));
    private final NumberSetting pvpEnd = add(new NumberSetting("Бой закончен, если не бьёшь игроков (сек)", 8, 2, 60, 1));
    private final NumberSetting pvpDown = add(new NumberSetting("Скорость сужения (тиков на чанк)", 10, 2, 40, 1));
    private final NumberSetting pvpUp = add(new NumberSetting("Скорость возврата (тиков на чанк)", 30, 5, 100, 5));

    private final BoolSetting showStatus = add(new BoolSetting("Показывать состояние на экране", false));

    // ---- состояние ----
    private static final int MAX_LEVEL = 16;

    private boolean applied;                       // модуль сейчас что-то изменил в настройках игры
    private int baseRd;
    private double baseEnt;
    private ParticlesMode basePart = ParticlesMode.ALL;
    private int lastRd;
    private double lastEnt;
    private ParticlesMode lastPart = ParticlesMode.ALL;

    private int level;                             // уровень экономии: 0 — настройки игрока
    private final int[] samples = new int[20];
    private int sampleN, skip, relax;
    private int ticks;

    private int pvpRd = Integer.MAX_VALUE;         // MAX_VALUE — ограничения от PvP нет
    private volatile long lastPlayerHit;

    public AutoPerformanceModule() {
        super("Auto Performance", "Динамически подстраивает дальность прорисовки, частицы и дистанцию сущностей, чтобы держать целевой FPS, и возвращает настройки при запасе производительности. Умеет сужать чанки в PVP", Category.RENDER);
        INSTANCE = this;
        enableHudMove();

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            MinecraftClient c = MinecraftClient.getInstance();
            if (world.isClient() && player == c.player && entity instanceof PlayerEntity) lastPlayerHit = System.currentTimeMillis();
            return ActionResult.PASS;
        });
        // при закрытии игры вернуть настройки, чтобы в options.txt не осталось урезанных значений
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> restore());
    }

    @Override public void onEnable() { resetState(); }
    @Override public void onDisable() { restore(); resetState(); }

    private void resetState() {
        level = 0; sampleN = 0; skip = 0; relax = 0; pvpRd = Integer.MAX_VALUE;
    }

    // ------------------------------------------------------------------ главный цикл

    @Override
    public void onTick() {
        GameOptions o = mc.options;
        if (o == null) return;
        if (mc.player == null || mc.world == null) { // вышел из мира — вернуть настройки
            if (applied) restore();
            resetState();
            return;
        }
        ticks++;

        if (applied && userChanged(o)) { // игрок сам поменял эти настройки — принимаем их как исходные
            applied = false;
            resetState();
        }
        if (!applied) captureBase(o);

        tickPvp();
        if (auto.get()) tickFps(); else level = 0;
        apply(o);
    }

    private void captureBase(GameOptions o) {
        baseRd = o.getViewDistance().getValue();
        baseEnt = o.getEntityDistanceScaling().getValue();
        basePart = o.getParticles().getValue();
    }

    private boolean userChanged(GameOptions o) {
        return o.getViewDistance().getValue() != lastRd
                || Math.abs(o.getEntityDistanceScaling().getValue() - lastEnt) > 0.005
                || o.getParticles().getValue() != lastPart;
    }

    // ------------------------------------------------------------------ PvP

    private void tickPvp() {
        boolean active = pvp.get() && System.currentTimeMillis() - lastPlayerHit < pvpEnd.getInt() * 1000L;
        int goal = Math.min(baseRd, pvpDist.getInt());
        if (active) {
            if (pvpRd == Integer.MAX_VALUE) pvpRd = currentRdCap();
            if (pvpRd > goal && ticks % pvpDown.getInt() == 0) { pvpRd--; skip = Math.max(skip, 1); }
        } else if (pvpRd != Integer.MAX_VALUE) {
            if (ticks % pvpUp.getInt() == 0) { pvpRd++; skip = Math.max(skip, 1); }
            if (pvpRd >= baseRd) pvpRd = Integer.MAX_VALUE;
        }
    }

    /** С какой дальности начинать сужение: с текущего значения в игре (оно уже может быть урезано автоподстройкой). */
    private int currentRdCap() {
        return mc.options.getViewDistance().getValue();
    }

    // ------------------------------------------------------------------ FPS

    private double effectiveTarget() {
        double t = target.get();
        int cap = mc.options.getMaxFps().getValue();
        if (cap > 0 && cap < 260) t = Math.min(t, cap * 0.95); // игрок сам ограничил FPS — выше потолка не требуем
        return t;
    }

    private void tickFps() {
        if (ticks % 20 != 0 || !mc.isWindowFocused()) return; // свёрнутое окно игра душит сама — это не нагрузка
        samples[sampleN++] = mc.getCurrentFps();
        if (sampleN < window.getInt()) return;
        double sum = 0;
        for (int i = 0; i < sampleN; i++) sum += samples[i];
        double avg = sum / sampleN;
        sampleN = 0;

        if (skip > 0) { skip--; return; }  // сразу после смены настроек FPS «плавает» (перезагрузка чанков)
        double tgt = effectiveTarget();
        if (avg < tgt * 0.93) {
            relax = 0;
            if (level < MAX_LEVEL && changes(level + 1)) { level++; skip = 1; }
        } else if (level > 0 && avg > tgt * (1.0 + headroom.get() / 100.0)) {
            if (++relax >= 2) { level--; relax = 0; skip = 1; }
        } else {
            relax = 0;
        }
    }

    /** Меняет ли следующий уровень хоть что-то (иначе смысла повышать нет — всё уже на минимуме). */
    private boolean changes(int lvl) {
        return desiredRd(lvl) != desiredRd(level) || Math.abs(desiredEnt(lvl) - desiredEnt(level)) > 0.001
                || desiredPart(lvl) != desiredPart(level);
    }

    private int desiredRd(int lvl) {
        if (!adjDist.get()) return baseRd;
        return Math.max(Math.min(minDist.getInt(), baseRd), baseRd - lvl);
    }

    private double desiredEnt(int lvl) {
        if (!adjEntities.get()) return baseEnt;
        double floor = Math.min(minEntities.get() / 100.0, baseEnt);
        return Math.round(Math.max(floor, baseEnt * (1.0 - 0.08 * lvl)) * 100.0) / 100.0;
    }

    private ParticlesMode desiredPart(int lvl) {
        if (!adjParticles.get()) return basePart;
        ParticlesMode want = lvl >= 4 ? ParticlesMode.MINIMAL : lvl >= 2 ? ParticlesMode.DECREASED : ParticlesMode.ALL;
        return want.ordinal() > basePart.ordinal() ? want : basePart; // лучше, чем у игрока, не делаем
    }

    // ------------------------------------------------------------------ применение

    private void apply(GameOptions o) {
        int rd = desiredRd(level);
        if (pvpRd != Integer.MAX_VALUE) rd = Math.min(rd, pvpRd);
        double ent = desiredEnt(level);
        ParticlesMode part = desiredPart(level);

        boolean any = rd != baseRd || Math.abs(ent - baseEnt) > 0.001 || part != basePart;
        if (!any && !applied) return;

        if (o.getViewDistance().getValue() != rd) o.getViewDistance().setValue(rd);
        if (Math.abs(o.getEntityDistanceScaling().getValue() - ent) > 0.001) o.getEntityDistanceScaling().setValue(ent);
        if (o.getParticles().getValue() != part) o.getParticles().setValue(part);

        lastRd = o.getViewDistance().getValue();
        lastEnt = o.getEntityDistanceScaling().getValue();
        lastPart = o.getParticles().getValue();
        applied = any;
    }

    /** Возвращает настройки игрока. */
    public void restore() {
        GameOptions o = mc.options;
        if (o == null || !applied) { applied = false; return; }
        o.getViewDistance().setValue(baseRd);
        o.getEntityDistanceScaling().setValue(baseEnt);
        o.getParticles().setValue(basePart);
        applied = false;
    }

    // ------------------------------------------------------------------ HUD

    private String hudText() {
        int rd = mc.options == null ? 0 : mc.options.getViewDistance().getValue();
        String s = "Auto Perf: " + rd + " чанков · ур. " + level + " · FPS " + mc.getCurrentFps();
        if (pvpRd != Integer.MAX_VALUE) s += " · PvP";
        return s;
    }

    @Override
    public int[] hudBounds() { return new int[]{6, 66, mc.textRenderer.getWidth(hudText()) + 12, 16}; }

    @Override
    public void renderHud(DrawContext ctx) {
        if (!showStatus.get() || mc.player == null) return;
        String t = hudText();
        int w = mc.textRenderer.getWidth(t) + 12;
        Render2D.round(ctx, 6, 66, w, 16, Theme.hudBg());
        ctx.fill(6, 66, 8, 82, Theme.ACCENT);
        ctx.drawText(mc.textRenderer, t, 12, 70, Theme.TEXT, true);
    }
}
