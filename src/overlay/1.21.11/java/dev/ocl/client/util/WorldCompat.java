package dev.ocl.client.util;

import dev.ocl.client.module.ModuleManager;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;

/**
 * 3D-рендер мира — ВЕРСИЯ ДЛЯ 1.21.11 (подменяет src/main/.../util/WorldCompat.java).
 *
 * В 1.21.9–1.21.11 рендер мира полностью переписан (WorldRenderState, очередь команд отрисовки,
 * RenderPipeline вместо RenderLayer-фабрик, новый WorldRenderContext/WorldRenderEvents в Fabric API),
 * поэтому сейчас здесь ЗАГЛУШКИ: все 3D-оверлеи (хитбоксы, жемчуг, зелья, вейпоинты, уровень света, ...)
 * на 1.21.11 ничего не рисуют, но проект компилируется. Каждый модуль уже делает проверку
 * «matrices == null || consumers == null → return», так что падений нет.
 * Чтобы вернуть 3D-оверлеи, нужно реализовать matrices()/consumers()/lines()/drawBox() ниже
 * по реальным исходникам Fabric API и Minecraft 1.21.11.
 */
public final class WorldCompat {
    private WorldCompat() {}

    public static void registerWorldEvents() {
        // WorldRenderEvents.START / AFTER_TRANSLUCENT / END в Fabric API для 1.21.11 удалены.
        // frame() вызываем раз в кадр из HUD-колбэка (он работает до отрисовки интерфейса).
        HudRenderCallback.EVENT.register((ctx, tickCounter) -> ModuleManager.frame());
        // BEFORE_ENTITIES остался (заглушка скайбокса внутри).
        WorldRenderEvents.BEFORE_ENTITIES.register(dev.ocl.client.module.render.CustomSkyboxModule::render);
        // Не портировано: AFTER_TRANSLUCENT (ModuleManager.renderWorld), END (MotionBlur/ColorFilter/ReplayMod.captureWorld).
    }

    // ---- контекст мирового рендера: null => модули пропускают отрисовку ----
    public static MatrixStack matrices(WorldRenderContext c) { return null; }
    public static VertexConsumerProvider consumers(WorldRenderContext c) { return null; }
    /** Камера доступна и в 1.21.11 (gameRenderer.getCamera() уже используется в OptimizationModule). */
    public static Camera camera(WorldRenderContext c) { return MinecraftClient.getInstance().gameRenderer.getCamera(); }
    public static boolean visible(WorldRenderContext c, Box box) { return true; }

    // ---- слои рендера: заглушки ----
    public static RenderLayer lines() { return null; }
    public static RenderLayer lightning() { return null; }
    public static RenderLayer textBgSeeThrough() { return null; }
    public static RenderLayer entityTranslucent(Identifier id, RenderLayer fallback) { return fallback; }
    public static RenderLayer entityTranslucentEmissive(Identifier id) { return null; }

    public static void drawBox(MatrixStack m, VertexConsumer vc, Box box, float r, float g, float b, float a) { }

    // ---- предметы ----
    public static void updateItem(MinecraftClient mc, ItemRenderState state, ItemStack stack, AbstractClientPlayerEntity player, int seed) { }
    public static void renderItemGui(MinecraftClient mc, ItemStack stack, int light, MatrixStack m, VertexConsumerProvider vcp) { }

    // ---- блеск зачарований / захват кадра ----
    public static void glintBegin(Identifier tex, float r, float g, float b) { }
    public static void glintEnd() { }
    public static int captureFbo(MinecraftClient mc) { return -1; }
}
