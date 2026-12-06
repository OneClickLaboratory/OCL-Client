package dev.ocl.client.util;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** Отрисовка линий в мире (WorldCompat.lines()). Координаты — относительно камеры. */
public final class Lines {
    private Lines() {}

    public static void line(PoseStack m, VertexConsumer vc, double x1, double y1, double z1,
                            double x2, double y2, double z2, int r, int g, int b, int a) {
        PoseStack.Pose e = m.last();
        float dx = (float) (x2 - x1), dy = (float) (y2 - y1), dz = (float) (z2 - z1);
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-6f) return;
        dx /= len; dy /= len; dz /= len;
        vc.addVertex(e, (float) x1, (float) y1, (float) z1).setColor(r, g, b, a).setNormal(e, dx, dy, dz);
        vc.addVertex(e, (float) x2, (float) y2, (float) z2).setColor(r, g, b, a).setNormal(e, dx, dy, dz);
    }

    public static void line(PoseStack m, VertexConsumer vc, double x1, double y1, double z1,
                            double x2, double y2, double z2, int rgb, int a) {
        line(m, vc, x1, y1, z1, x2, y2, z2, (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, a);
    }
}
