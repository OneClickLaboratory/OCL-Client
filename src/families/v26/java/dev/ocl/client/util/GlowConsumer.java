package dev.ocl.client.util;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Буфер-обёртка: множит цвет вершин на k (пульсация яркости) и поднимает свет:
 * либо до максимума (full), либо блочный свет не ниже minBlock (0..15).
 * Через неё рисуются отделка брони и предмет-источник света в руке.
 */
public final class GlowConsumer implements VertexConsumer {
    public VertexConsumer setUv3(float u, float v) { return this; }
    private final VertexConsumer d;
    private final float k;
    private final boolean full;
    private final int minBlock;

    public GlowConsumer(VertexConsumer d, float k, boolean full, int minBlock) {
        this.d = d; this.k = k; this.full = full; this.minBlock = minBlock;
    }

    @Override public VertexConsumer addVertex(float x, float y, float z) { d.addVertex(x, y, z); return this; }

    @Override public VertexConsumer setColor(int r, int g, int b, int a) {
        if (k == 1f) d.setColor(r, g, b, a);
        else d.setColor((int) (r * k), (int) (g * k), (int) (b * k), a);
        return this;
    }

    @Override public VertexConsumer setUv(float u, float v) { d.setUv(u, v); return this; }
    @Override public VertexConsumer setUv1(int u, int v) { d.setUv1(u, v); return this; }

    @Override public VertexConsumer setUv2(int u, int v) {
        if (full) d.setUv2(240, 240);
        else if (minBlock > 0 && u < (minBlock << 4)) d.setUv2(minBlock << 4, v);
        else d.setUv2(u, v);
        return this;
    }

    @Override public VertexConsumer setNormal(float x, float y, float z) { d.setNormal(x, y, z); return this; }

    /** 1.21.11: VertexConsumer получил abstract lineWidth(float). В старых версиях метода нет — @Override не ставим. */
    public VertexConsumer setLineWidth(float w) { return this; }

    @Override
    public VertexConsumer setColor(int argb) {
        return this.setColor((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
    }
}
