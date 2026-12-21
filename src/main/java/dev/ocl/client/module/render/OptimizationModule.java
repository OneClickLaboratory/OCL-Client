package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.block.entity.BannerBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SkullBlockEntity;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.AbstractDecorationEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;

import java.util.HashMap;
import java.util.Map;

/**
 * Optimization: больше кадров там, где людно. Что за стенами или дальше заданного расстояния — не рисуется,
 * а число частиц ограничено. Работает только на отрисовку, на геймплей и сервер не влияет.
 */
public class OptimizationModule extends Module {
    public static OptimizationModule INSTANCE;

    // ---- сущности ----
    private final BoolSetting hideBehindWalls = add(new BoolSetting("Не рисовать то, что за стенами", true));
    private final NumberSetting holograms = add(new NumberSetting("Голограммы (блоков)", 64, 8, 128, 4));
    private final NumberSetting npc = add(new NumberSetting("NPC (блоков)", 64, 8, 128, 4));
    private final NumberSetting stands = add(new NumberSetting("Стойки для брони (блоков)", 64, 8, 128, 4));
    private final NumberSetting frames = add(new NumberSetting("Рамки и картины (блоков)", 64, 8, 128, 4));
    private final NumberSetting items = add(new NumberSetting("Предметы на земле (блоков)", 64, 8, 128, 4));
    // ---- блоки ----
    private final NumberSetting blockEntities = add(new NumberSetting("Сундуки, таблички, головы, флаги (блоков)", 128, 16, 256, 8));
    private final NumberSetting signText = add(new NumberSetting("Текст на табличках (блоков)", 16, 4, 48, 2));
    // ---- частицы и эффекты ----
    private final NumberSetting particles = add(new NumberSetting("Частиц не больше", 16000, 500, 16000, 500));
    private final BoolSetting adaptFps = add(new BoolSetting("Подстраивать эффекты под FPS", true));
    private final BoolSetting showCounter = add(new BoolSetting("Показывать в списке (сколько скрыто)", false));
    // ---- анимации ----
    private final BoolSetting noSprintAnimation = add(new BoolSetting("Без анимации бега и ходьбы", false));

    private int tick;
    private int culled, culledShown;
    private final Map<Integer, Long> sight = new HashMap<>();

    public OptimizationModule() {
        super("Optimization", "Больше кадров там, где людно: то, что за стенами или дальше заданного, не рисуется, а частиц не больше заданного числа", Category.RENDER);
        INSTANCE = this;
        enableHudMove();
    }

    @Override public void onDisable() { sight.clear(); }

    @Override
    public void onTick() {
        tick++;
        if (tick % 400 == 0) sight.clear();
    }

    @Override
    public void onFrame() {
        culledShown = culled;
        culled = 0;
    }

    /** No Sprint Animation: убирает анимацию ходьбы и бега у всех игроков (включая тебя). */
    public static boolean hidePlayerLimbAnimation() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.noSprintAnimation.get();
    }

    // ------------------------------------------------------------------ сущности

    /** true — сущность не рисовать в этом кадре. */
    public static boolean cullEntity(Entity e) {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.cull(e);
    }

    private boolean cull(Entity e) {
        if (mc.player == null || mc.world == null || e == mc.player || e == mc.getCameraEntity()) return false;
        Vec3d cam = Compat.cameraPos(mc.gameRenderer.getCamera());
        double d2 = Compat.pos(e).squaredDistanceTo(cam);

        double limit = limitFor(e);
        if (limit > 0 && d2 > limit * limit) { culled++; return true; }

        if (hideBehindWalls.get() && d2 > 36.0 && !e.isGlowing() && hidden(e, cam)) { culled++; return true; }
        return false;
    }

    /** Предельная дистанция для этого вида сущностей; 0 — без ограничения. */
    private double limitFor(Entity e) {
        if (e instanceof ItemEntity) return items.get();
        if (e instanceof ArmorStandEntity st) {
            boolean holo = st.hasCustomName() && (st.isInvisible() || st.isMarker());
            return holo ? holograms.get() : stands.get();
        }
        if (e instanceof DisplayEntity.TextDisplayEntity) return holograms.get();
        if (e instanceof AbstractDecorationEntity) return frames.get();
        if (e instanceof PlayerEntity p && mc.getNetworkHandler() != null
                && mc.getNetworkHandler().getPlayerListEntry(p.getUuid()) == null) return npc.get();
        return 0;
    }

    /** Закрыта ли сущность сплошными блоками от камеры. Проверка раз в 5 тиков, результат запоминается. */
    private boolean hidden(Entity e, Vec3d cam) {
        Long cached = sight.get(e.getId());
        if (cached != null && tick - (cached >> 1) < 5) return (cached & 1L) == 1L;
        Box b = e.getBoundingBox();
        double cx = (b.minX + b.maxX) / 2, cz = (b.minZ + b.maxZ) / 2;
        boolean hide = blocked(cam, new Vec3d(cx, b.minY + (b.maxY - b.minY) * 0.9, cz))
                && blocked(cam, new Vec3d(cx, (b.minY + b.maxY) / 2, cz))
                && blocked(cam, new Vec3d(cx, b.minY + 0.1, cz));
        sight.put(e.getId(), ((long) tick << 1) | (hide ? 1L : 0L));
        return hide;
    }

    private boolean blocked(Vec3d from, Vec3d to) {
        Boolean r = BlockView.<Boolean, Object>raycast(from, to, null,
                (c, pos) -> mc.world.getBlockState(pos).isOpaque() ? Boolean.TRUE : null,
                c -> Boolean.FALSE);
        return Boolean.TRUE.equals(r);
    }

    // ------------------------------------------------------------------ блоки

    public static boolean cullBlockEntity(BlockEntity be) {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.cullBe(be);
    }

    private boolean cullBe(BlockEntity be) {
        if (!(be instanceof ChestBlockEntity || be instanceof EnderChestBlockEntity || be instanceof SignBlockEntity
                || be instanceof SkullBlockEntity || be instanceof BannerBlockEntity)) return false;
        if (mc.gameRenderer == null) return false;
        double lim = blockEntities.get();
        if (distSq(be.getPos()) > lim * lim) { culled++; return true; }
        return false;
    }

    /** Текст таблички слишком далеко от камеры. */
    public static boolean cullSignText(BlockPos pos) {
        if (INSTANCE == null || !INSTANCE.isEnabled() || INSTANCE.mc.gameRenderer == null) return false;
        double lim = INSTANCE.signText.get();
        return INSTANCE.distSq(pos) > lim * lim;
    }

    private double distSq(BlockPos p) {
        Vec3d cam = Compat.cameraPos(mc.gameRenderer.getCamera());
        return p.toCenterPos().squaredDistanceTo(cam);
    }

    // ------------------------------------------------------------------ частицы

    private int effectiveParticleLimit() {
        double lim = particles.get();
        if (adaptFps.get()) {
            int fps = Math.max(1, mc.getCurrentFps());
            if (fps < 60) lim *= Math.max(0.2, fps / 60.0); // чем ниже FPS, тем меньше частиц
        }
        return (int) lim;
    }

    /** true — новую частицу не добавлять. count — сколько частиц сейчас живо. */
    public static boolean blockParticle(int count) {
        return INSTANCE != null && INSTANCE.isEnabled() && count >= INSTANCE.effectiveParticleLimit();
    }

    // ------------------------------------------------------------------ HUD

    private String hudText() {
        if (HudStyleRuntime.editorPreview()) return "Optimization: скрыто 12";
        return "Optimization: скрыто " + culledShown;
    }

    @Override
    public int[] hudBounds() { return new int[]{6, 46, mc.textRenderer.getWidth(hudText()) + 12, 16}; }

    @Override
    public void renderHud(DrawContext ctx) {
        if (!showCounter.get() && !HudStyleRuntime.editorPreview()) return;
        String t = hudText();
        int w = mc.textRenderer.getWidth(t) + 12;
        Hud.bg(ctx, 6, 46, w, 16);
        Hud.accentBar(ctx, 6, 46, 2, 16);
        ctx.drawText(mc.textRenderer, t, 12, 50, Theme.TEXT, true);
    }
}
