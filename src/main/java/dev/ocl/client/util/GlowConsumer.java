package dev.ocl.client.util;

import net.minecraft.client.render.VertexConsumer;

/**
 * Буфер-обёртка: множит цвет вершин на k (пульсация яркости) и поднимает свет:
 * либо до максимума (full), либо блочный свет не ниже minBlock (0..15).
 * Через неё рисуются отделка брони и предмет-источник света в руке.
 */
public final class GlowConsumer implements VertexConsumer {
    private final VertexConsumer d;
    private final float k;
    private final boolean full;
    private final int minBlock;

    public GlowConsumer(VertexConsumer d, float k, boolean full, int minBlock) {
        this.d = d; this.k = k; this.full = full; this.minBlock = minBlock;
    }

    @Override public VertexConsumer vertex(float x, float y, float z) { d.vertex(x, y, z); return this; }

    @Override public VertexConsumer color(int r, int g, int b, int a) {
        if (k == 1f) d.color(r, g, b, a);
        else d.color((int) (r * k), (int) (g * k), (int) (b * k), a);
        return this;
    }

    @Override public VertexConsumer texture(float u, float v) { d.texture(u, v); return this; }
    @Override public VertexConsumer overlay(int u, int v) { d.overlay(u, v); return this; }

    @Override public VertexConsumer light(int u, int v) {
        if (full) d.light(240, 240);
        else if (minBlock > 0 && u < (minBlock << 4)) d.light(minBlock << 4, v);
        else d.light(u, v);
        return this;
    }

    @Override public VertexConsumer normal(float x, float y, float z) { d.normal(x, y, z); return this; }

    /** 1.21.11: VertexConsumer получил abstract lineWidth(float). В старых версиях метода нет — @Override не ставим. */
    public VertexConsumer lineWidth(float w) { return this; }

    @Override
    public VertexConsumer color(int argb) {
        return this.color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
    }
}
