package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.SkyAnim;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Fog;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Свои небо, солнце и луна: картинка или GIF из папки config/oclclient/skybox.
 * Небо — панорама 2:1 (equirectangular), рисуется сферой вокруг камеры после террейна и только там, где ничего не нарисовано
 * (сфера дальше любой геометрии, туман на время отрисовки отключается). Солнце и луна — квадраты, ходят по ванильной дуге.
 * Ванильные солнце/луна под небом закрываются сферой; если задано только солнце/луна без неба, ванильные остаются под ними.
 */
public class CustomSkyboxModule extends Module {
    public static CustomSkyboxModule INSTANCE;
    private static final String NONE = "— нет —";

    private final ModeSetting skyFile = add(new ModeSetting("Небо (панорама 2:1)", NONE, NONE));
    private final ModeSetting sunFile = add(new ModeSetting("Солнце", NONE, NONE));
    private final ModeSetting moonFile = add(new ModeSetting("Луна", NONE, NONE));
    private final ModeSetting where = add(new ModeSetting("Где", "Только Верхний мир", "Только Верхний мир", "Везде"));
    private final NumberSetting brightness = add(new NumberSetting("Яркость неба (%)", 100, 20, 150, 5));
    private final NumberSetting bodySize = add(new NumberSetting("Размер солнца и луны (%)", 100, 30, 300, 10));
    private final NumberSetting gifSpeed = add(new NumberSetting("Скорость GIF (%)", 100, 10, 400, 10));
    private final BoolSetting rotate = add(new BoolSetting("Небо вращается со временем суток", false));
    private final BoolSetting mirror = add(new BoolSetting("Отразить небо по горизонтали", false));

    private SkyAnim sky, sun, moon;
    private String skyName = NONE, sunName = NONE, moonName = NONE;

    public CustomSkyboxModule() {
        super("Небо, солнце и луна", "Свои небо, солнце и луна из картинки или GIF (папка config/oclclient/skybox)", Category.RENDER);
        INSTANCE = this;
        refreshList();
        add(new ButtonSetting("Обновить список файлов", this::refreshList));
        add(new ButtonSetting("Открыть папку со скайбоксами", () -> {
            try { Util.getOperatingSystem().open(dir().toURI()); } catch (Throwable ignored) {}
        }));
    }

    public static File dir() {
        File d = FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("skybox").toFile();
        d.mkdirs();
        return d;
    }

    private void refreshList() {
        List<String> l = new ArrayList<>();
        l.add(NONE);
        File[] fs = dir().listFiles();
        if (fs != null) {
            Arrays.sort(fs);
            for (File f : fs) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (f.isFile() && (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".gif"))) l.add(f.getName());
            }
        }
        String[] a = l.toArray(new String[0]);
        skyFile.setModes(a);
        sunFile.setModes(a);
        moonFile.setModes(a);
    }

    @Override
    public void onDisable() {
        if (sky != null) sky.destroy();
        if (sun != null) sun.destroy();
        if (moon != null) moon.destroy();
        sky = sun = moon = null;
        skyName = sunName = moonName = NONE;
    }

    private void sync() {
        if (!skyFile.get().equals(skyName)) {
            if (sky != null) sky.destroy();
            skyName = skyFile.get();
            sky = skyName.equals(NONE) ? null : SkyAnim.load(new File(dir(), skyName), "sky", 4096, 2048);
        }
        if (!sunFile.get().equals(sunName)) {
            if (sun != null) sun.destroy();
            sunName = sunFile.get();
            sun = sunName.equals(NONE) ? null : SkyAnim.load(new File(dir(), sunName), "sun", 512, 512);
        }
        if (!moonFile.get().equals(moonName)) {
            if (moon != null) moon.destroy();
            moonName = moonFile.get();
            moon = moonName.equals(NONE) ? null : SkyAnim.load(new File(dir(), moonName), "moon", 512, 512);
        }
    }

    /** Вызывается из события WorldRenderEvents.BEFORE_ENTITIES (регистрация в OCLClient). */
    public static void render(WorldRenderContext c) {
        CustomSkyboxModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return;
        try {
            m.draw(c);
        } catch (Throwable t) {
            // небо не должно ронять игру, но ошибку покажем один раз в лог
            if (!errorLogged) {
                errorLogged = true;
                t.printStackTrace();
            }
        }
    }

    private static boolean errorLogged;

    private void draw(WorldRenderContext c) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientWorld w = mc.world;
        MatrixStack ms = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (w == null) return;
        // запасные пути: если Fabric не отдал стек матриц или буфер — берём свои (камера вращается матрицей вида в RenderSystem)
        VertexConsumerProvider.Immediate imm = vcp instanceof VertexConsumerProvider.Immediate i0 ? i0
                : mc.getBufferBuilders().getEntityVertexConsumers();
        if (where.is("Только Верхний мир") && w.getRegistryKey() != World.OVERWORLD) return;
        sync();
        if (sky == null && sun == null && moon == null) return;

        long now = System.currentTimeMillis();
        float far = mc.gameRenderer.getFarPlaneDistance();
        float R = far * 0.9f;
        Matrix4f mat = ms != null ? new Matrix4f(ms.peek().getPositionMatrix()) : new Matrix4f();

        Fog prev = RenderSystem.getShaderFog();
        RenderSystem.setShaderFog(Fog.DUMMY);
        try {
            if (sky != null) drawSky(imm, mat, w, R, now);
            float td = Compat.tickDelta(mc);
            double ang = w.getSkyAngle(td) * Math.PI * 2.0;
            Vector3f dir = new Vector3f((float) -Math.sin(ang), (float) Math.cos(ang), 0f);
            float half = 0.30f * R * 0.97f * (float) (bodySize.get() / 100.0);
            if (sun != null) drawBody(imm, mat, sun.at(now, gifSpeed.get()), new Vector3f(dir).mul(R * 0.97f), half);
            if (moon != null) drawBody(imm, mat, moon.at(now, gifSpeed.get()), new Vector3f(dir).mul(-R * 0.97f), half);
        } finally {
            RenderSystem.setShaderFog(prev);
        }
    }

    private void drawSky(VertexConsumerProvider.Immediate imm, Matrix4f base, ClientWorld w, float R, long now) {
        Identifier id = sky.at(now, gifSpeed.get());
        if (id == null) return;
        Matrix4f mat = new Matrix4f(base);
        if (rotate.get()) mat.rotateY((float) (-(w.getTimeOfDay() % 24000L) / 24000.0 * Math.PI * 2.0));
        RenderLayer layer = WorldCompat.entityTranslucentEmissive(id);
        VertexConsumer vc = imm.getBuffer(layer);
        int n = Math.round((float) (brightness.get() / 100.0 * 255.0));
        int c = Math.max(0, Math.min(255, n));
        final int LAT = 24, LON = 48;
        boolean flip = mirror.get();
        for (int i = 0; i < LAT; i++) {
            float v0 = i / (float) LAT, v1 = (i + 1) / (float) LAT;
            double p0 = Math.PI / 2 - Math.PI * v0, p1 = Math.PI / 2 - Math.PI * v1;
            for (int j = 0; j < LON; j++) {
                float u0 = j / (float) LON, u1 = (j + 1) / (float) LON;
                sv(vc, mat, R, u0, p0, v0, flip, c);
                sv(vc, mat, R, u1, p0, v0, flip, c);
                sv(vc, mat, R, u1, p1, v1, flip, c);
                sv(vc, mat, R, u0, p1, v1, flip, c);
                // обратный обход: если у слоя включено отсечение граней, внутренняя сторона сферы всё равно видна
                sv(vc, mat, R, u0, p1, v1, flip, c);
                sv(vc, mat, R, u1, p1, v1, flip, c);
                sv(vc, mat, R, u1, p0, v0, flip, c);
                sv(vc, mat, R, u0, p0, v0, flip, c);
            }
        }
        imm.draw(layer);
    }

    private static void sv(VertexConsumer vc, Matrix4f mat, float R, float u, double phi, float v, boolean flip, int c) {
        double psi = u * Math.PI * 2.0;
        float x = (float) (-Math.sin(psi) * Math.cos(phi) * R);
        float y = (float) (Math.sin(phi) * R);
        float z = (float) (Math.cos(psi) * Math.cos(phi) * R);
        vc.vertex(mat, x, y, z).color(c, c, c, 255).texture(flip ? 1f - u : u, v)
                .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(0f, 1f, 0f);
    }

    private void drawBody(VertexConsumerProvider.Immediate imm, Matrix4f mat, Identifier id, Vector3f center, float half) {
        if (id == null) return;
        Vector3f dir = new Vector3f(center).normalize();
        Vector3f right = new Vector3f(0f, 0f, 1f);
        Vector3f up = new Vector3f(right).cross(dir).normalize();
        RenderLayer layer = WorldCompat.entityTranslucentEmissive(id);
        VertexConsumer vc = imm.getBuffer(layer);
        Vector3f p = new Vector3f();
        float[][] k = {{-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}, {-1, 1, 0, 0}};
        for (float[] q : k) {
            p.set(center).fma(q[0] * half, right).fma(q[1] * half, up);
            vc.vertex(mat, p.x, p.y, p.z).color(255, 255, 255, 255).texture(q[2], q[3])
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(0f, 1f, 0f);
        }
        imm.draw(layer);
    }
}
