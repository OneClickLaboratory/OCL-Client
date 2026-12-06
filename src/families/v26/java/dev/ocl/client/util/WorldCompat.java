package dev.ocl.client.util;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.module.ModuleManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * 3D-рендер мира — ВЕРСИЯ ДЛЯ 1.21.11 (подменяет src/main/.../util/WorldCompat.java).
 *
 * В 1.21.9–1.21.11 рендер мира полностью переписан (WorldRenderState, очередь команд отрисовки,
 * RenderPipeline вместо RenderLayer-фабрик, новый Object/LevelRenderEvents в Fabric API),
 * поэтому сейчас здесь ЗАГЛУШКИ: все 3D-оверлеи (хитбоксы, жемчуг, зелья, вейпоинты, уровень света, ...)
 * на 1.21.11 ничего не рисуют, но проект компилируется. Каждый модуль уже делает проверку
 * «matrices == null || consumers == null → return», так что падений нет.
 * Чтобы вернуть 3D-оверлеи, нужно реализовать matrices()/consumers()/lines()/drawBox() ниже
 * по реальным исходникам Fabric API и Minecraft 1.21.11.
 */
public final class WorldCompat {
    private WorldCompat() {}

    public static void registerWorldEvents() {
        // LevelRenderEvents.START / AFTER_TRANSLUCENT / END в Fabric API для 1.21.11 удалены.
        // frame() вызываем раз в кадр из HUD-колбэка (он работает до отрисовки интерфейса).
        Mc26.hud((ctx, tickCounter) -> ModuleManager.frame());
        // BEFORE_ENTITIES остался (заглушка скайбокса внутри).
        // LevelRenderEvents.BEFORE_ENTITIES в 1.21.11 удалён.
        // Не портировано: AFTER_TRANSLUCENT (ModuleManager.renderWorld), END (MotionBlur/ColorFilter/ReplayMod.captureWorld).
    }

    // ---- контекст мирового рендера: null => модули пропускают отрисовку ----
    public static PoseStack matrices(Object c) { return null; }
    public static MultiBufferSource consumers(Object c) { return null; }
    /** Камера доступна и в 1.21.11 (gameRenderer.getCamera() уже используется в OptimizationModule). */
    public static Camera camera(Object c) { return null; }
    public static boolean visible(Object c, AABB box) { return true; }

    // ---- слои рендера: заглушки ----
    public static RenderType lines() { return null; }
    public static RenderType lightning() { return null; }
    public static RenderType textBgSeeThrough() { return null; }
    public static RenderType entityTranslucent(Identifier id, RenderType fallback) { return fallback; }
    public static RenderType entityTranslucentEmissive(Identifier id) { return null; }

    public static void drawBox(PoseStack m, VertexConsumer vc, AABB box, float r, float g, float b, float a) { }

    // ---- предметы ----
    public static void updateItem(Minecraft mc, ItemStackRenderState state, ItemStack stack, AbstractClientPlayer player, int seed) { }
    public static void renderItemGui(Minecraft mc, ItemStack stack, int light, PoseStack m, MultiBufferSource vcp) { }

    // ---- блеск зачарований / захват кадра ----
    public static void glintBegin(Identifier tex, float r, float g, float b) { }
    public static void glintEnd() { }
    public static int captureFbo(Minecraft mc) { return -1; }
}
