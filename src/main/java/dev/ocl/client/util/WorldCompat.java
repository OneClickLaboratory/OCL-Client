package dev.ocl.client.util;

import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.module.misc.ReplayModModule;
import dev.ocl.client.module.render.ColorFilterModule;
import dev.ocl.client.module.render.MotionBlurModule;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ModelTransformationMode;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;

/**
 * Всё, что связано с 3D-рендером мира и «внутренностями» рендера.
 * ЭТО ВЕРСИЯ ДЛЯ БАЗОВОЙ СБОРКИ. Для 1.21.11 подменяется оверлеем
 * (src/overlay/1.21.11/java/dev/ocl/client/util/WorldCompat.java).
 */
public final class WorldCompat {
    private WorldCompat() {}

    public static void registerWorldEvents() {
        WorldRenderEvents.START.register(c -> ModuleManager.frame());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ModuleManager::renderWorld);
        WorldRenderEvents.BEFORE_ENTITIES.register(dev.ocl.client.module.render.CustomSkyboxModule::render);
        WorldRenderEvents.BEFORE_ENTITIES.register(dev.ocl.client.module.render.SkyShaderModule::render);
        WorldRenderEvents.END.register(c -> {
            if (MotionBlurModule.INSTANCE != null) MotionBlurModule.INSTANCE.apply();
            if (ColorFilterModule.INSTANCE != null) ColorFilterModule.INSTANCE.apply();
            if (ReplayModModule.INSTANCE != null) ReplayModModule.INSTANCE.captureWorld();
        });
    }

    // ---- контекст мирового рендера ----
    public static MatrixStack matrices(WorldRenderContext c) { return c.matrixStack(); }
    public static VertexConsumerProvider consumers(WorldRenderContext c) { return c.consumers(); }
    public static Camera camera(WorldRenderContext c) { return c.camera(); }
    public static boolean visible(WorldRenderContext c, Box box) {
        return c.frustum() == null || c.frustum().isVisible(box);
    }

    // ---- слои рендера ----
    public static RenderLayer lines() { return RenderLayer.getLines(); }
    public static RenderLayer lightning() { return RenderLayer.getLightning(); }
    public static RenderLayer textBgSeeThrough() { return RenderLayer.getTextBackgroundSeeThrough(); }
    public static RenderLayer entityTranslucent(Identifier id, RenderLayer fallback) { return RenderLayer.getEntityTranslucent(id); }
    public static RenderLayer entityTranslucentEmissive(Identifier id) { return RenderLayer.getEntityTranslucentEmissive(id); }

    public static void drawBox(MatrixStack m, VertexConsumer vc, Box box, float r, float g, float b, float a) {
        VertexRendering.drawBox(m, vc, box, r, g, b, a);
    }

    // ---- предметы ----
    public static void updateItem(MinecraftClient mc, ItemRenderState state, ItemStack stack, AbstractClientPlayerEntity player, int seed) {
        mc.getItemModelManager().update(state, stack, ModelTransformationMode.NONE, false, mc.world, player, seed);
    }
    public static void renderItemGui(MinecraftClient mc, ItemStack stack, int light, MatrixStack m, VertexConsumerProvider vcp) {
        mc.getItemRenderer().renderItem(stack, ModelTransformationMode.GUI, light, OverlayTexture.DEFAULT_UV, m, vcp, mc.world, 0);
    }

    // ---- блеск зачарований / захват кадра ----
    public static void glintBegin(Identifier tex, float r, float g, float b) {
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShaderColor(r, g, b, 1f);
    }
    public static void glintEnd() { RenderSystem.setShaderColor(1f, 1f, 1f, 1f); }
    /** FBO главного буфера для захвата или -1, если недоступно. */
    public static int captureFbo(MinecraftClient mc) {
        mc.getFramebuffer().beginWrite(false);
        return mc.getFramebuffer().fbo;
    }
}
