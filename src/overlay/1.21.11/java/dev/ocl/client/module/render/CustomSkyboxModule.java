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

    /** [1.21.11: ЗАГЛУШКА] Вызывается из события WorldRenderEvents.BEFORE_ENTITIES (регистрация в OCLClient). */
    public static void render(WorldRenderContext c) {
        CustomSkyboxModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return;
        try {
            // 1.21.11: мир рисуется через новую систему рендера (WorldRenderState/очередь команд),
            // старый способ отрисовки неба здесь не работает. TODO: портировать.
        } catch (Throwable t) {
            // небо не должно ронять игру, но ошибку покажем один раз в лог
            if (!errorLogged) {
                errorLogged = true;
                t.printStackTrace();
            }
        }
    }

    private static boolean errorLogged;
}
