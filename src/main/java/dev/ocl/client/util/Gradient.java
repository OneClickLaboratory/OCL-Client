package dev.ocl.client.util;

/** Плавный градиент зелёный → жёлтый → оранжевый → красный с множеством промежуточных цветов. */
public final class Gradient {
    private static final float[] POS = {1.00f, 0.85f, 0.70f, 0.55f, 0.42f, 0.30f, 0.18f, 0.08f, 0.00f};
    private static final int[] COL = {
            0x3DDC3D, // зелёный
            0x7BE02E,
            0xB9E32A, // салатово-жёлтый
            0xF2E22B, // жёлтый
            0xFFC726,
            0xFF9F24, // оранжевый
            0xFF6A22,
            0xF03A20,
            0xE01818  // красный
    };

    private Gradient() {}

    /** fraction: 1 = полная прочность (зелёный), 0 = сломано (красный). Возвращает RGB без альфы. */
    public static int durability(float fraction) {
        float f = Math.max(0f, Math.min(1f, fraction));
        for (int i = 0; i < POS.length - 1; i++) {
            if (f <= POS[i] && f >= POS[i + 1]) {
                float t = (POS[i] - f) / (POS[i] - POS[i + 1]);
                return lerp(COL[i], COL[i + 1], t);
            }
        }
        return COL[COL.length - 1];
    }

    public static int lerp(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
