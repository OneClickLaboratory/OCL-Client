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
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormat.DrawMode;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ModelTransformationMode;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.HashSet;
import java.util.Set;

/**
 * Всё, что связано с 3D-рендером мира и «внутренностями» рендера.
 * ЭТО ВЕРСИЯ ДЛЯ БАЗОВОЙ СБОРКИ. Для 1.21.11 подменяется оверлеем
 * (src/overlay/1.21.11/java/dev/ocl/client/util/WorldCompat.java).
 */
public final class WorldCompat {
    private WorldCompat() {}

    public static void registerWorldEvents() {
        WorldRenderEvents.START.register(c -> ModuleManager.frame());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(c -> {
            ModuleManager.renderWorld(c);
            // В AFTER_TRANSLUCENT общий буфер мира уже сброшен ванилой, поэтому всё,
            // что модули положили в consumers (полоски, цифры урона, надписи), нужно дорисовать здесь.
            if (c.consumers() instanceof VertexConsumerProvider.Immediate imm) imm.draw();
        });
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

    // ---- 3D-построения FT Helper (порт Pulse WorldRenderUtils) ----
    private static Vec3d cameraPos() {
        return Compat.cameraPos(MinecraftClient.getInstance().gameRenderer.getCamera());
    }

    private static float alphaOf(int argb) {
        float a = ((argb >>> 24) & 255) / 255F;
        return a == 0F ? 1F : a;
    }

    private static void vertex(BufferBuilder bb, Matrix4f mat, double x, double y, double z,
                               float r, float g, float b, float a) {
        bb.vertex(mat, (float) x, (float) y, (float) z).color(r, g, b, a);
    }

    private static void beginImmediate() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);
    }

    private static void enableLineOffset() {
        GL11.glEnable(GL11.GL_POLYGON_OFFSET_LINE);
        GL11.glPolygonOffset(-1.0F, -1.0F);
        RenderSystem.lineWidth(1.5F);
    }

    private static void disableLineOffset() {
        GL11.glPolygonOffset(0.0F, 0.0F);
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_LINE);
        RenderSystem.lineWidth(1.0F);
        RenderSystem.disableBlend();
    }

    /** Заливка и обводка коробки (WorldRenderUtils.b(MatrixStack, Box, int)). */
    public static void fillBox(MatrixStack matrices, Box box, int argb) {
        matrices.push();
        Vec3d cam = cameraPos();
        Matrix4f mat = matrices.peek().getPositionMatrix();
        float r = ((argb >> 16) & 255) / 255F;
        float g = ((argb >> 8) & 255) / 255F;
        float b = (argb & 255) / 255F;
        float a = alphaOf(argb);
        float fillA = a * 0.11F;

        beginImmediate();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        float x0 = (float) (box.minX - cam.x), y0 = (float) (box.minY - cam.y), z0 = (float) (box.minZ - cam.z);
        float x1 = (float) (box.maxX - cam.x), y1 = (float) (box.maxY - cam.y), z1 = (float) (box.maxZ - cam.z);
        BufferBuilder bb = Tessellator.getInstance().begin(DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);
        vertex(bb, mat, x0, y0, z0, r, g, b, fillA);
        vertex(bb, mat, x1, y0, z0, r, g, b, fillA);
        vertex(bb, mat, x1, y0, z1, r, g, b, fillA);
        vertex(bb, mat, x0, y0, z1, r, g, b, fillA);
        vertex(bb, mat, x0, y1, z0, r, g, b, fillA);
        vertex(bb, mat, x0, y1, z1, r, g, b, fillA);
        vertex(bb, mat, x1, y1, z1, r, g, b, fillA);
        vertex(bb, mat, x1, y1, z0, r, g, b, fillA);
        vertex(bb, mat, x0, y0, z0, r, g, b, fillA);
        vertex(bb, mat, x0, y1, z0, r, g, b, fillA);
        vertex(bb, mat, x1, y1, z0, r, g, b, fillA);
        vertex(bb, mat, x1, y0, z0, r, g, b, fillA);
        vertex(bb, mat, x0, y0, z1, r, g, b, fillA);
        vertex(bb, mat, x1, y0, z1, r, g, b, fillA);
        vertex(bb, mat, x1, y1, z1, r, g, b, fillA);
        vertex(bb, mat, x0, y1, z1, r, g, b, fillA);
        vertex(bb, mat, x0, y0, z0, r, g, b, fillA);
        vertex(bb, mat, x0, y0, z1, r, g, b, fillA);
        vertex(bb, mat, x0, y1, z1, r, g, b, fillA);
        vertex(bb, mat, x0, y1, z0, r, g, b, fillA);
        vertex(bb, mat, x1, y0, z0, r, g, b, fillA);
        vertex(bb, mat, x1, y1, z0, r, g, b, fillA);
        vertex(bb, mat, x1, y1, z1, r, g, b, fillA);
        vertex(bb, mat, x1, y0, z1, r, g, b, fillA);
        BufferRenderer.drawWithGlobalProgram(bb.end());

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        enableLineOffset();

        bb = Tessellator.getInstance().begin(DrawMode.LINE_STRIP, VertexFormats.POSITION_COLOR);
        vertex(bb, mat, x0, y0, z0, r, g, b, a);
        vertex(bb, mat, x1, y0, z0, r, g, b, a);
        vertex(bb, mat, x1, y0, z1, r, g, b, a);
        vertex(bb, mat, x0, y0, z1, r, g, b, a);
        vertex(bb, mat, x0, y0, z0, r, g, b, a);
        BufferRenderer.drawWithGlobalProgram(bb.end());

        bb = Tessellator.getInstance().begin(DrawMode.LINE_STRIP, VertexFormats.POSITION_COLOR);
        vertex(bb, mat, x0, y1, z0, r, g, b, a);
        vertex(bb, mat, x1, y1, z0, r, g, b, a);
        vertex(bb, mat, x1, y1, z1, r, g, b, a);
        vertex(bb, mat, x0, y1, z1, r, g, b, a);
        vertex(bb, mat, x0, y1, z0, r, g, b, a);
        BufferRenderer.drawWithGlobalProgram(bb.end());

        bb = Tessellator.getInstance().begin(DrawMode.LINES, VertexFormats.POSITION_COLOR);
        vertex(bb, mat, x0, y0, z0, r, g, b, a);
        vertex(bb, mat, x0, y1, z0, r, g, b, a);
        vertex(bb, mat, x1, y0, z0, r, g, b, a);
        vertex(bb, mat, x1, y1, z0, r, g, b, a);
        vertex(bb, mat, x1, y0, z1, r, g, b, a);
        vertex(bb, mat, x1, y1, z1, r, g, b, a);
        vertex(bb, mat, x0, y0, z1, r, g, b, a);
        vertex(bb, mat, x0, y1, z1, r, g, b, a);
        BufferRenderer.drawWithGlobalProgram(bb.end());

        disableLineOffset();
        matrices.pop();
    }

    /** Кольцо радиуса (WorldRenderUtils.a(MatrixStack, Vec3d, float, int, int, float)). */
    public static void drawRadiusRing(MatrixStack matrices, Vec3d center, float radius,
                                      int segments, int argb, float yOffset) {
        matrices.push();
        Vec3d cam = cameraPos();
        Matrix4f mat = matrices.peek().getPositionMatrix();
        float r = ((argb >> 16) & 255) / 255F;
        float g = ((argb >> 8) & 255) / 255F;
        float b = (argb & 255) / 255F;
        float a = alphaOf(argb);

        beginImmediate();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        enableLineOffset();

        BufferBuilder bb = Tessellator.getInstance().begin(DrawMode.LINE_STRIP, VertexFormats.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            double angle = (Math.PI * 2) * i / segments;
            double x = center.x + radius * Math.cos(angle) - cam.x;
            double z = center.z + radius * Math.sin(angle) - cam.z;
            double y = center.y + yOffset + 1.0 - cam.y;
            vertex(bb, mat, x, y, z, r, g, b, a);
        }
        BufferRenderer.drawWithGlobalProgram(bb.end());

        disableLineOffset();
        matrices.pop();
    }

    /** Заливка и рёбра набора блоков (WorldRenderUtils.b(MatrixStack, Iterable<BlockPos>, int)). */
    public static void fillBlockSet(MatrixStack matrices, Iterable<BlockPos> blocks, int argb) {
        Set<BlockPos> set = new HashSet<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : blocks) {
            set.add(pos);
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        if (set.isEmpty()) return;

        matrices.push();
        Vec3d cam = cameraPos();
        Matrix4f mat = matrices.peek().getPositionMatrix();
        float r = ((argb >> 16) & 255) / 255F;
        float g = ((argb >> 8) & 255) / 255F;
        float b = (argb & 255) / 255F;
        float a = alphaOf(argb);
        float fillA = a * 0.2F;

        beginImmediate();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        BufferBuilder bb = Tessellator.getInstance().begin(DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);

        for (BlockPos pos : set) {
            float ix0 = pos.getX() == minX ? 0.01F : 0F;
            float iy0 = pos.getY() == minY ? 0.01F : 0F;
            float iz0 = pos.getZ() == minZ ? 0.01F : 0F;
            float ix1 = pos.getX() == maxX ? 0.01F : 0F;
            float iy1 = pos.getY() == maxY ? 0.01F : 0F;
            float iz1 = pos.getZ() == maxZ ? 0.01F : 0F;
            float x0 = (float) (pos.getX() - cam.x) + ix0;
            float y0 = (float) (pos.getY() - cam.y) + iy0;
            float z0 = (float) (pos.getZ() - cam.z) + iz0;
            float x1 = x0 + 1.0F - ix0 - ix1;
            float y1 = y0 + 1.0F - iy0 - iy1;
            float z1 = z0 + 1.0F - iz0 - iz1;

            if (!set.contains(pos.down())) {
                vertex(bb, mat, x0, y0, z0, r, g, b, fillA);
                vertex(bb, mat, x1, y0, z0, r, g, b, fillA);
                vertex(bb, mat, x1, y0, z1, r, g, b, fillA);
                vertex(bb, mat, x0, y0, z1, r, g, b, fillA);
            }
            if (!set.contains(pos.up())) {
                vertex(bb, mat, x0, y1, z0, r, g, b, fillA);
                vertex(bb, mat, x0, y1, z1, r, g, b, fillA);
                vertex(bb, mat, x1, y1, z1, r, g, b, fillA);
                vertex(bb, mat, x1, y1, z0, r, g, b, fillA);
            }
            if (!set.contains(pos.north())) {
                vertex(bb, mat, x0, y0, z0, r, g, b, fillA);
                vertex(bb, mat, x0, y1, z0, r, g, b, fillA);
                vertex(bb, mat, x1, y1, z0, r, g, b, fillA);
                vertex(bb, mat, x1, y0, z0, r, g, b, fillA);
            }
            if (!set.contains(pos.south())) {
                vertex(bb, mat, x0, y0, z1, r, g, b, fillA);
                vertex(bb, mat, x1, y0, z1, r, g, b, fillA);
                vertex(bb, mat, x1, y1, z1, r, g, b, fillA);
                vertex(bb, mat, x0, y1, z1, r, g, b, fillA);
            }
            if (!set.contains(pos.west())) {
                vertex(bb, mat, x0, y0, z0, r, g, b, fillA);
                vertex(bb, mat, x0, y0, z1, r, g, b, fillA);
                vertex(bb, mat, x0, y1, z1, r, g, b, fillA);
                vertex(bb, mat, x0, y1, z0, r, g, b, fillA);
            }
            if (!set.contains(pos.east())) {
                vertex(bb, mat, x1, y0, z0, r, g, b, fillA);
                vertex(bb, mat, x1, y1, z0, r, g, b, fillA);
                vertex(bb, mat, x1, y1, z1, r, g, b, fillA);
                vertex(bb, mat, x1, y0, z1, r, g, b, fillA);
            }
        }
        BufferRenderer.drawWithGlobalProgram(bb.end());

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        enableLineOffset();
        bb = Tessellator.getInstance().begin(DrawMode.LINES, VertexFormats.POSITION_COLOR);

        for (BlockPos pos : set) {
            float ix0 = pos.getX() == minX ? 0.01F : 0F;
            float iy0 = pos.getY() == minY ? 0.01F : 0F;
            float iz0 = pos.getZ() == minZ ? 0.01F : 0F;
            float ix1 = pos.getX() == maxX ? 0.01F : 0F;
            float iy1 = pos.getY() == maxY ? 0.01F : 0F;
            float iz1 = pos.getZ() == maxZ ? 0.01F : 0F;
            float x0 = (float) (pos.getX() - cam.x) + ix0;
            float y0 = (float) (pos.getY() - cam.y) + iy0;
            float z0 = (float) (pos.getZ() - cam.z) + iz0;
            float x1 = x0 + 1.0F - ix0 - ix1;
            float y1 = y0 + 1.0F - iy0 - iy1;
            float z1 = z0 + 1.0F - iz0 - iz1;

            boolean down = set.contains(pos.down());
            boolean up = set.contains(pos.up());
            boolean north = set.contains(pos.north());
            boolean south = set.contains(pos.south());
            boolean west = set.contains(pos.west());
            boolean east = set.contains(pos.east());

            if (!down) {
                if (!west) line(bb, mat, x0, y0, z0, x0, y0, z1, r, g, b, a);
                if (!east) line(bb, mat, x1, y0, z0, x1, y0, z1, r, g, b, a);
                if (!north) line(bb, mat, x0, y0, z0, x1, y0, z0, r, g, b, a);
                if (!south) line(bb, mat, x0, y0, z1, x1, y0, z1, r, g, b, a);
            }
            if (!up) {
                if (!west) line(bb, mat, x0, y1, z0, x0, y1, z1, r, g, b, a);
                if (!east) line(bb, mat, x1, y1, z0, x1, y1, z1, r, g, b, a);
                if (!north) line(bb, mat, x0, y1, z0, x1, y1, z0, r, g, b, a);
                if (!south) line(bb, mat, x0, y1, z1, x1, y1, z1, r, g, b, a);
            }

            boolean nw = (!west && !north)
                    || (!west && north && !set.contains(pos.west().north()))
                    || (!north && west && !set.contains(pos.north().west()));
            if (nw) line(bb, mat, x0, y0, z0, x0, y1, z0, r, g, b, a);

            boolean ne = (!east && !north)
                    || (!east && north && !set.contains(pos.east().north()))
                    || (!north && east && !set.contains(pos.north().east()));
            if (ne) line(bb, mat, x1, y0, z0, x1, y1, z0, r, g, b, a);

            boolean se = (!east && !south)
                    || (!east && south && !set.contains(pos.east().south()))
                    || (!south && east && !set.contains(pos.south().east()));
            if (se) line(bb, mat, x1, y0, z1, x1, y1, z1, r, g, b, a);

            boolean sw = (!west && !south)
                    || (!west && south && !set.contains(pos.west().south()))
                    || (!south && west && !set.contains(pos.south().west()));
            if (sw) line(bb, mat, x0, y0, z1, x0, y1, z1, r, g, b, a);
        }
        BufferRenderer.drawWithGlobalProgram(bb.end());
        disableLineOffset();
        matrices.pop();
    }

    private static void line(BufferBuilder bb, Matrix4f mat,
                             double x0, double y0, double z0,
                             double x1, double y1, double z1,
                             float r, float g, float b, float a) {
        vertex(bb, mat, x0, y0, z0, r, g, b, a);
        vertex(bb, mat, x1, y1, z1, r, g, b, a);
    }
}
