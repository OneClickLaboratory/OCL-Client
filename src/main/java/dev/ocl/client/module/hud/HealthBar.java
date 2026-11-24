package dev.ocl.client.module.hud;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Render2D;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Здоровье цели под прицелом: полоска и/или текст в HUD и над головой, живое обновление. */
public class HealthBar extends HudModule {
    private static final String[] HEART = {"0110110", "1111111", "1111111", "0111110", "0011100", "0001000"};

    private final ModeSetting view, units;
    private final BoolSetting aboveHead;
    private final NumberSetting barWidth, range;

    public HealthBar() {
        super("HealthBar", "Количество сердец у цели под прицелом", Category.PVP);
        view = add(new ModeSetting("Вид", "Полоска+Текст", "Полоска", "Текст", "Полоска+Текст"));
        units = add(new ModeSetting("Единицы", "Сердца", "HP", "Сердца"));
        aboveHead = add(new BoolSetting("Над головой", true));
        barWidth = add(new NumberSetting("Ширина полоски", 120, 60, 300, 10));
        range = add(new NumberSetting("Дистанция", 24, 5, 64, 1));
        setEnabled(true);
    }

    /** Текущая цель или null: под прицелом, живая, видимая, в пределах дистанции. */
    private LivingEntity target() {
        if (mc.player == null || !(mc.targetedEntity instanceof LivingEntity e)) return null;
        if (e == mc.player || e.isInvisible() || e.isDead() || e.getHealth() <= 0) return null;
        if (mc.player.distanceTo(e) > range.get()) return null;
        return e;
    }

    /** Сокращение больших чисел: 153000 -> 153k, 2_400_000 -> 2.4m, 1_500_000_000 -> 1.5b. */
    public static String shortNum(double v) {
        if (v >= 1_000_000_000) return trim(v / 1_000_000_000) + "b";
        if (v >= 1_000_000) return trim(v / 1_000_000) + "m";
        if (v >= 100_000) return trim(v / 1_000) + "k";
        if (v >= 100) return String.valueOf(Math.round(v));
        return trim(v);
    }

    private static String trim(double v) {
        String s = String.format(java.util.Locale.ROOT, "%.1f", v);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    private String healthText(float hp, float max) {
        boolean hearts = units.is("Сердца");
        double h = hearts ? hp / 2f : hp, m = hearts ? max / 2f : max;
        return shortNum(h) + "/" + shortNum(m);
    }

    // ---------- HUD ----------
    private int textW(float hp, float max) {
        boolean bar = !view.is("Текст");
        int w = mc.textRenderer.getWidth(healthText(hp, max)) + 14 + (units.is("Сердца") ? 9 : 0);
        return bar ? Math.max(barWidth.getInt(), w) + 12 : w;
    }

    @Override
    public int[] hudBounds() {
        LivingEntity e = target();
        int h = 20;
        if (e != null) return new int[]{6, 64, textW(e.getHealth(), e.getMaxHealth()), h};
        return new int[]{6, 64, 100, h};
    }

    @Override
    public void render(DrawContext ctx) {
        LivingEntity e = target();
        if (e == null) return;
        float hp = e.getHealth(), max = Math.max(1f, e.getMaxHealth());
        String t = healthText(hp, max);
        int w = textW(hp, max), x = 6, y = 64;
        Render2D.round(ctx, x, y, w, 20, Theme.HUD_BG);

        if (!view.is("Текст")) {
            int bx = x + 6, by = view.is("Полоска") ? y + 8 : y + 4, bw = w - 12, bh = 5;
            ctx.fill(bx, by, bx + bw, by + bh, 0xFF3A1414);
            ctx.fill(bx, by, bx + Math.max(1, (int) (bw * Math.min(1f, hp / max))), by + bh, 0xFFFF4C4C);
        }
        if (!view.is("Полоска")) {
            int ty = view.is("Текст") ? y + 6 : y + 11;
            int tx = x + 6;
            if (units.is("Сердца")) {
                drawHeart(ctx, tx, ty + 1, 0xFFFF5555);
                tx += 9;
            }
            ctx.drawText(mc.textRenderer, t, tx, ty, Theme.TEXT, true);
        }
    }

    private static void drawHeart(DrawContext ctx, int x, int y, int color) {
        for (int r = 0; r < HEART.length; r++) {
            String row = HEART[r];
            int start = -1;
            for (int c = 0; c <= row.length(); c++) {
                boolean on = c < row.length() && row.charAt(c) == '1';
                if (on && start < 0) start = c;
                if (!on && start >= 0) {
                    ctx.fill(x + start, y + r, x + c, y + r + 1, color);
                    start = -1;
                }
            }
        }
    }

    // ---------- над головой ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (!aboveHead.get()) return;
        LivingEntity e = target();
        MatrixStack m = c.matrixStack();
        VertexConsumerProvider vcp = c.consumers();
        if (e == null || m == null || vcp == null) return;
        Camera cam = c.camera();
        Vec3d cp = cam.getPos();
        double dist = e.distanceTo(mc.player);
        float k = (float) Math.max(1.0, dist / 10.0) * 0.025f; // постоянный угловой размер на расстоянии
        float hp = e.getHealth(), max = Math.max(1f, e.getMaxHealth());

        m.push();
        m.translate(e.getX() - cp.x, e.getY() + e.getBoundingBox().getLengthY() + 0.45 - cp.y, e.getZ() - cp.z);
        m.multiply(cam.getRotation());

        m.push();
        m.scale(k, k, k);
        VertexConsumer quads = vcp.getBuffer(RenderLayer.getDebugQuads());
        VertexRendering.drawFilledBox(m, quads, -51, -5, 0, 51, 5, 0, 0.05f, 0.05f, 0.05f, 0.85f);
        VertexRendering.drawFilledBox(m, quads, -50, -4, 0.01, -50 + 100 * Math.min(1f, hp / max), 4, 0.01, 1f, 0.25f, 0.25f, 1f);
        m.pop();

        String t = healthText(hp, max);
        m.push();
        m.translate(0, -7, 0);
        m.scale(k, -k, k);
        Matrix4f mat = m.peek().getPositionMatrix();
        mc.textRenderer.draw(t, -mc.textRenderer.getWidth(t) / 2f, 0, 0xFFFFFFFF, false, mat, vcp,
                TextRenderer.TextLayerType.SEE_THROUGH, 0x80000000, 0xF000F0);
        m.pop();
        m.pop();
    }
}
