package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ChatUtil;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * Motion blur: смешивает текущий кадр мира с предыдущим (накопление кадров).
 * Работает отдельным проходом на чистом OpenGL, как и цветокоррекция; HUD и меню не размываются.
 */
public class MotionBlurModule extends Module {
    public static MotionBlurModule INSTANCE;

    private static final String VSH = """
            #version 150
            out vec2 uv;
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                uv = p;
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    private static final String FSH = """
            #version 150
            uniform sampler2D Tex;
            uniform float Alpha;
            in vec2 uv;
            out vec4 fragColor;
            void main() {
                fragColor = vec4(texture(Tex, uv).rgb, Alpha);
            }
            """;

    private final NumberSetting strength = add(new NumberSetting("Сила размытия (%)", 60, 5, 95, 1));

    private int program, vao, tex, texW, texH, uTex, uAlpha;
    private boolean failed, hasHistory;
    private long last = System.nanoTime();

    public MotionBlurModule() {
        super("MotionBlur", "Размытие при движении камеры", Category.RENDER);
        INSTANCE = this;
    }

    @Override public void onEnable() { failed = false; hasHistory = false; }
    @Override public void onDisable() { hasHistory = false; }

    /** Вызывается после отрисовки мира, до HUD. */
    public void apply() {
        if (!isEnabled() || failed) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        double dt = Math.min(0.25, (now - last) / 1e9);
        last = now;
        if (mc.world == null) { hasHistory = false; return; }
        int w = mc.getWindow().getFramebufferWidth(), h = mc.getWindow().getFramebufferHeight();
        if (w <= 0 || h <= 0) return;

        // вес прошлого кадра не зависит от частоты кадров: за 1/60 с остаётся strength
        float weight = (float) Math.pow(strength.get() / 100.0, dt * 60.0);

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int[] vp = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
        try {
            if (program == 0 && !init()) { failed = true; return; }

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
            if (texW != w || texH != h) {
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                texW = w;
                texH = h;
                hasHistory = false;
            }
            GL11.glViewport(0, 0, w, h);

            if (hasHistory) {
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL11.glEnable(GL11.GL_BLEND);
                GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
                GL20.glUseProgram(program);
                GL20.glUniform1i(uTex, 0);
                GL20.glUniform1f(uAlpha, weight);
                GL30.glBindVertexArray(vao);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
            }
            // результат (текущий кадр + хвост) становится историей для следующего кадра
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
            hasHistory = true;
        } catch (Throwable t) {
            failed = true;
            t.printStackTrace();
            ChatUtil.info("§c[OCL] MotionBlur отключён: ошибка OpenGL");
        } finally {
            GL20.glUseProgram(prevProgram);
            GL30.glBindVertexArray(prevVao);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
            GL13.glActiveTexture(prevActive);
            GL11.glViewport(vp[0], vp[1], vp[2], vp[3]);
            GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
            if (blend) GL11.glEnable(GL11.GL_BLEND); else GL11.glDisable(GL11.GL_BLEND);
            if (depth) GL11.glEnable(GL11.GL_DEPTH_TEST); else GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (cull) GL11.glEnable(GL11.GL_CULL_FACE); else GL11.glDisable(GL11.GL_CULL_FACE);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
    }

    private boolean init() {
        int vs = compile(GL20.GL_VERTEX_SHADER, VSH);
        int fs = compile(GL20.GL_FRAGMENT_SHADER, FSH);
        if (vs == 0 || fs == 0) return false;
        int p = GL20.glCreateProgram();
        GL20.glAttachShader(p, vs);
        GL20.glAttachShader(p, fs);
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            System.err.println("[OCL] motion blur link error: " + GL20.glGetProgramInfoLog(p));
            GL20.glDeleteProgram(p);
            return false;
        }
        program = p;
        uTex = GL20.glGetUniformLocation(p, "Tex");
        uAlpha = GL20.glGetUniformLocation(p, "Alpha");
        vao = GL30.glGenVertexArrays();
        tex = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        return true;
    }

    private static int compile(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            System.err.println("[OCL] motion blur shader error: " + GL20.glGetShaderInfoLog(s));
            GL20.glDeleteShader(s);
            return 0;
        }
        return s;
    }
}
