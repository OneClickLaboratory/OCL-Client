package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ChatUtil;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * Цветокоррекция экрана: насыщенность, контрастность, яркость, гамма, температура.
 * Работает отдельным полноэкранным проходом на чистом OpenGL (не зависит от внутренностей шейдеров Minecraft):
 * копирует кадр мира в текстуру и рисует его обратно через фрагментный шейдер. Интерфейс (HUD/меню) не затрагивается.
 */
public class ColorFilterModule extends Module {
    public static ColorFilterModule INSTANCE;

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
            uniform vec4 Params;   // saturation, contrast, brightness, gamma
            uniform float Temp;    // -1..1
            in vec2 uv;
            out vec4 fragColor;
            void main() {
                vec3 c = texture(Tex, uv).rgb;
                c += vec3(Temp * 0.12, Temp * 0.02, -Temp * 0.12);
                c = (c - 0.5) * Params.y + 0.5 + Params.z;
                float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
                c = mix(vec3(l), c, Params.x);
                c = pow(clamp(c, 0.0, 1.0), vec3(1.0 / max(Params.w, 0.05)));
                fragColor = vec4(c, 1.0);
            }
            """;

    private final ModeSetting preset = add(new ModeSetting("Пресет", "Свой", "Свой", "Яркий", "Выцветший", "Чёрно-белый", "Тёплый", "Холодный", "Контрастный"));
    private final NumberSetting saturation = add(new NumberSetting("Насыщенность", 1.0, 0.0, 3.0, 0.05));
    private final NumberSetting contrast = add(new NumberSetting("Контрастность", 1.0, 0.3, 2.5, 0.05));
    private final NumberSetting brightness = add(new NumberSetting("Яркость", 0.0, -0.5, 0.5, 0.02));
    private final NumberSetting gamma = add(new NumberSetting("Гамма", 1.0, 0.4, 2.5, 0.05));
    private final NumberSetting temp = add(new NumberSetting("Температура (хол. ↔ тёпл.)", 0.0, -1.0, 1.0, 0.05));

    private int program, vao, tex, texW, texH, uTex, uParams, uTemp;
    private boolean failed;

    public ColorFilterModule() {
        super("Цветокоррекция", "Насыщенность, контрастность, яркость и гамма экрана", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onEnable() { failed = false; }

    private float[] values() {
        // sat, contrast, bright, gamma, temp
        return switch (preset.get()) {
            case "Яркий" -> new float[]{1.45f, 1.1f, 0.0f, 1.0f, 0f};
            case "Выцветший" -> new float[]{0.55f, 0.9f, 0.04f, 1.0f, 0f};
            case "Чёрно-белый" -> new float[]{0.0f, 1.1f, 0.0f, 1.0f, 0f};
            case "Тёплый" -> new float[]{1.1f, 1.0f, 0.0f, 1.0f, 0.55f};
            case "Холодный" -> new float[]{1.05f, 1.0f, 0.0f, 1.0f, -0.55f};
            case "Контрастный" -> new float[]{1.2f, 1.45f, -0.02f, 1.05f, 0f};
            default -> new float[]{(float) saturation.get(), (float) contrast.get(), (float) brightness.get(), (float) gamma.get(), (float) temp.get()};
        };
    }

    /** Вызывается после отрисовки мира, до HUD. */
    public void apply() {
        if (!isEnabled() || failed) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        float[] v = values();
        if (Math.abs(v[0] - 1) < 0.001f && Math.abs(v[1] - 1) < 0.001f && Math.abs(v[2]) < 0.001f
                && Math.abs(v[3] - 1) < 0.001f && Math.abs(v[4]) < 0.001f) return;
        int w = mc.getWindow().getFramebufferWidth(), h = mc.getWindow().getFramebufferHeight();
        if (w <= 0 || h <= 0) return;

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int[] vp = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
        try {
            if (program == 0 && !init()) { failed = true; return; }

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
            if (texW != w || texH != h) {
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                texW = w;
                texH = h;
            }
            GL11.glViewport(0, 0, w, h);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);

            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);

            GL20.glUseProgram(program);
            GL20.glUniform1i(uTex, 0);
            GL20.glUniform4f(uParams, v[0], v[1], v[2], v[3]);
            GL20.glUniform1f(uTemp, v[4]);
            GL30.glBindVertexArray(vao);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        } catch (Throwable t) {
            failed = true;
            t.printStackTrace();
            ChatUtil.info("§c[OCL] Цветокоррекция отключена: ошибка OpenGL");
        } finally {
            GL20.glUseProgram(prevProgram);
            GL30.glBindVertexArray(prevVao);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
            GL13.glActiveTexture(prevActive);
            GL11.glViewport(vp[0], vp[1], vp[2], vp[3]);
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
            System.err.println("[OCL] color filter link error: " + GL20.glGetProgramInfoLog(p));
            GL20.glDeleteProgram(p);
            return false;
        }
        program = p;
        uTex = GL20.glGetUniformLocation(p, "Tex");
        uParams = GL20.glGetUniformLocation(p, "Params");
        uTemp = GL20.glGetUniformLocation(p, "Temp");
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
            System.err.println("[OCL] color filter shader error: " + GL20.glGetShaderInfoLog(s));
            GL20.glDeleteShader(s);
            return 0;
        }
        return s;
    }
}
