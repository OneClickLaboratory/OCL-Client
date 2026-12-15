package dev.ocl.client.module.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.WorldCompat;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Fog;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * SkyShader: шейдерное небо. Сейчас внутри один режим — Thunderstorm
 * (тяжёлые грозовые облака, вспышки и молнии), перенесённый из EvoVis.
 *
 * Рисуется поверх уже готового сплошного террейна в BEFORE_ENTITIES:
 * полноэкранный треугольник пишет глубину дальней плоскости, поэтому небо
 * остаётся за блоками, но полностью заменяет ванильное небо, солнце и звёзды.
 */
public class SkyShaderModule extends Module {
    public static SkyShaderModule INSTANCE;

    private static final String MODE_STORM = "Шторм";
    private static final String MODE_NONE = "Выкл";

    private static final String VSH = """
            #version 150
            uniform float FarNdc;
            out vec2 uv;
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                uv = p;
                gl_Position = vec4(p * 2.0 - 1.0, FarNdc, 1.0);
            }
            """;

    private final ModeSetting mode = add(new ModeSetting("Небо", MODE_STORM, MODE_STORM, MODE_NONE));
    private final NumberSetting speed = add(new NumberSetting("Скорость", 100, 0, 300, 5));
    private final NumberSetting brightness = add(new NumberSetting("Яркость", 100, 40, 180, 5));
    private final BoolSetting lightning = add(new BoolSetting("Молнии", true));
    private final NumberSetting fogBlend = add(new NumberSetting("Смешение с туманом", 65, 0, 100, 5));
    private final BoolSetting hideClouds = add(new BoolSetting("Скрывать ванильные облака", true));
    private final BoolSetting overworldOnly = add(new BoolSetting("Только в обычном мире", true));

    private int program;
    private int vao;
    private int uTime, uCameraPos, uCamRight, uCamUp, uCamForward, uTanHalfFov;
    private int uHorizonFog, uFogMix, uExposure, uLightning, uFarNdc;
    private boolean failed;

    private long lastFrame;
    private float shaderTime;

    public SkyShaderModule() {
        super("SkyShader", "Шейдерное небо: гроза, тяжёлые облака и молнии", Category.RENDER);
        INSTANCE = this;
    }

    /** Активен ли грозовой шейдер прямо сейчас. */
    public static boolean active() {
        SkyShaderModule m = INSTANCE;
        return m != null && m.isEnabled() && m.mode.is(MODE_STORM);
    }

    /** Нужно ли спрятать ванильные облака под грозовым небом. */
    public static boolean hideVanillaClouds() {
        SkyShaderModule m = INSTANCE;
        if (m == null || m.failed || !active() || !m.hideClouds.get()) return false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return false;
        return !m.overworldOnly.get() || client.world.getRegistryKey() == World.OVERWORLD;
    }

    @Override
    public void onEnable() {
        failed = false;
        lastFrame = 0L;
        shaderTime = 0f;
    }

    @Override
    public void onDisable() {
        lastFrame = 0L;
        shaderTime = 0f;
    }

    /** Вызывается из WorldRenderEvents.BEFORE_ENTITIES (см. WorldCompat). */
    public static void render(WorldRenderContext context) {
        SkyShaderModule m = INSTANCE;
        if (m == null || !active()) return;
        try {
            m.draw(context);
        } catch (Throwable t) {
            if (!m.failed) {
                m.failed = true;
                System.err.println("[OCL] SkyShader: " + t);
                t.printStackTrace();
            }
        }
    }

    private void draw(WorldRenderContext context) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientWorld world = mc.world;
        if (world == null) return;
        if (overworldOnly.get() && world.getRegistryKey() != World.OVERWORLD) return;

        Camera camera = WorldCompat.camera(context);
        if (camera == null || !camera.isReady()) return;

        if (!ensureProgram()) return;

        int width = mc.getWindow().getFramebufferWidth();
        int height = mc.getWindow().getFramebufferHeight();
        if (width <= 0 || height <= 0) return;

        long now = System.nanoTime();
        if (lastFrame != 0L) {
            float dt = (float) Math.min(0.1, (now - lastFrame) / 1_000_000_000.0);
            if (!mc.isPaused()) {
                shaderTime += dt * (float) (speed.get() / 100.0);
            }
        }
        lastFrame = now;

        Vector3f forward = camera.getRotation().transform(new Vector3f(0f, 0f, -1f));
        Vector3f up = camera.getRotation().transform(new Vector3f(0f, 1f, 0f));
        Vector3f right = camera.getRotation().transform(new Vector3f(1f, 0f, 0f));

        Matrix4f projection = RenderSystem.getProjectionMatrix();
        float tanY = projection.m11() != 0f ? 1f / Math.abs(projection.m11()) : 0.7f;
        float tanX = projection.m00() != 0f ? 1f / Math.abs(projection.m00()) : tanY * ((float) width / height);

        Vec3d pos = camera.getPos();
        Fog fog = RenderSystem.getShaderFog();
        float fr = 0.24f, fg = 0.26f, fb = 0.28f;
        if (fog != null && fog.alpha() > 0.01f) {
            fr = fog.red();
            fg = fog.green();
            fb = fog.blue();
        }

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);

        try {
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDepthMask(false);

            // Дальняя плоскость: в 1.21.4 глубина обратная (GEQUAL, far = 0),
            // в старых сборках — обычная (LEQUAL, far = 1). Определяем по
            // текущей функции глубины, чтобы не угадывать конвенцию.
            int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            boolean reversed = depthFunc == GL11.GL_GEQUAL || depthFunc == GL11.GL_GREATER;
            float farNdc = reversed ? -0.999998f : 0.999998f;

            GL20.glUseProgram(program);
            GL30.glBindVertexArray(vao);

            GL20.glUniform1f(uTime, shaderTime);
            GL20.glUniform3f(uCameraPos, (float) pos.x, (float) pos.y, (float) pos.z);
            GL20.glUniform3f(uCamRight, right.x, right.y, right.z);
            GL20.glUniform3f(uCamUp, up.x, up.y, up.z);
            GL20.glUniform3f(uCamForward, forward.x, forward.y, forward.z);
            GL20.glUniform2f(uTanHalfFov, tanX, tanY);
            GL20.glUniform3f(uHorizonFog, fr, fg, fb);
            GL20.glUniform1f(uFogMix, (float) (fogBlend.get() / 100.0));
            GL20.glUniform1f(uExposure, 2.0f * (float) (brightness.get() / 100.0));
            GL20.glUniform1f(uLightning, lightning.get() ? 1f : 0f);
            GL20.glUniform1f(uFarNdc, farNdc);

            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        } finally {
            GL20.glUseProgram(prevProgram);
            GL30.glBindVertexArray(prevVao);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
            GL13.glActiveTexture(prevActive);
            GL11.glDepthMask(depthMask);
            GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            if (blend) GL11.glEnable(GL11.GL_BLEND); else GL11.glDisable(GL11.GL_BLEND);
            if (depth) GL11.glEnable(GL11.GL_DEPTH_TEST); else GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (cull) GL11.glEnable(GL11.GL_CULL_FACE); else GL11.glDisable(GL11.GL_CULL_FACE);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
    }

    private boolean ensureProgram() {
        if (program != 0) return true;
        if (failed) return false;

        try {
            String fragmentSource;
            try (InputStream in = SkyShaderModule.class.getResourceAsStream(
                    "/assets/oclclient/shaders/sky_storm.fsh")) {
                if (in == null) throw new IllegalStateException("sky_storm.fsh not found");
                fragmentSource = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }

            int vs = compile(GL20.GL_VERTEX_SHADER, VSH);
            int fs = compile(GL20.GL_FRAGMENT_SHADER, fragmentSource);
            if (vs == 0 || fs == 0) {
                failed = true;
                return false;
            }

            int p = GL20.glCreateProgram();
            GL20.glAttachShader(p, vs);
            GL20.glAttachShader(p, fs);
            GL20.glLinkProgram(p);
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                System.err.println("[OCL] SkyShader link error: " + GL20.glGetProgramInfoLog(p));
                GL20.glDeleteProgram(p);
                failed = true;
                return false;
            }

            program = p;
            uTime = GL20.glGetUniformLocation(p, "Time");
            uCameraPos = GL20.glGetUniformLocation(p, "CameraPos");
            uCamRight = GL20.glGetUniformLocation(p, "CamRight");
            uCamUp = GL20.glGetUniformLocation(p, "CamUp");
            uCamForward = GL20.glGetUniformLocation(p, "CamForward");
            uTanHalfFov = GL20.glGetUniformLocation(p, "TanHalfFov");
            uHorizonFog = GL20.glGetUniformLocation(p, "HorizonFog");
            uFogMix = GL20.glGetUniformLocation(p, "FogMix");
            uExposure = GL20.glGetUniformLocation(p, "Exposure");
            uLightning = GL20.glGetUniformLocation(p, "Lightning");
            uFarNdc = GL20.glGetUniformLocation(p, "FarNdc");
            vao = GL30.glGenVertexArrays();
            return true;
        } catch (Throwable t) {
            failed = true;
            System.err.println("[OCL] SkyShader init error: " + t);
            t.printStackTrace();
            return false;
        }
    }

    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            System.err.println("[OCL] SkyShader compile error: " + GL20.glGetShaderInfoLog(shader));
            GL20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }
}
