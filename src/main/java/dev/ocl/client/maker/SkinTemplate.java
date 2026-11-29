package dev.ocl.client.maker;

import java.util.ArrayList;
import java.util.List;

/** Раскладка скина 64×64: где на картинке голова, тело, руки и ноги (основной слой и оверлей). */
public final class SkinTemplate {
    public record Region(String label, int x, int y, int w, int h, boolean overlay, boolean front) {}

    private SkinTemplate() {}

    private static void box(List<Region> out, String label, int ox, int oy, int w, int h, int d, boolean overlay) {
        out.add(new Region(label + " верх", ox + d, oy, w, d, overlay, false));
        out.add(new Region(label + " низ", ox + d + w, oy, w, d, overlay, false));
        out.add(new Region(label + " право", ox, oy + d, d, h, overlay, false));
        out.add(new Region(label, ox + d, oy + d, w, h, overlay, true));
        out.add(new Region(label + " лево", ox + d + w, oy + d, d, h, overlay, false));
        out.add(new Region(label + " сзади", ox + 2 * d + w, oy + d, w, h, overlay, false));
    }

    public static List<Region> regions(boolean slim) {
        int aw = slim ? 3 : 4;
        List<Region> r = new ArrayList<>();
        box(r, "Голова", 0, 0, 8, 8, 8, false);
        box(r, "Тело", 16, 16, 8, 12, 4, false);
        box(r, "Пр. рука", 40, 16, aw, 12, 4, false);
        box(r, "Пр. нога", 0, 16, 4, 12, 4, false);
        box(r, "Лев. нога", 16, 48, 4, 12, 4, false);
        box(r, "Лев. рука", 32, 48, aw, 12, 4, false);
        box(r, "Шапка", 32, 0, 8, 8, 8, true);
        box(r, "Куртка", 16, 32, 8, 12, 4, true);
        box(r, "Пр. рукав", 40, 32, aw, 12, 4, true);
        box(r, "Пр. штанина", 0, 32, 4, 12, 4, true);
        box(r, "Лев. штанина", 0, 48, 4, 12, 4, true);
        box(r, "Лев. рукав", 48, 48, aw, 12, 4, true);
        return r;
    }

    private static void flipCopy(PixelImage img, int sx, int sy, int dx, int dy, int fw, int fh) {
        for (int j = 0; j < fh; j++) {
            for (int i = 0; i < fw; i++) img.set(dx + (fw - 1 - i), dy + j, img.get(sx + i, sy + j));
        }
    }

    /** Зеркально копирует одну конечность (развёртка: верх, низ, 4 грани). */
    private static void mirrorLimb(PixelImage img, int sx, int sy, int dx, int dy, int w) {
        int d = 4, h = 12;
        flipCopy(img, sx + d, sy, dx + d, dy, w, d);
        flipCopy(img, sx + d + w, sy, dx + d + w, dy, w, d);
        flipCopy(img, sx, sy + d, dx + d + w, dy + d, d, h);
        flipCopy(img, sx + d, sy + d, dx + d, dy + d, w, h);
        flipCopy(img, sx + d + w, sy + d, dx, dy + d, d, h);
        flipCopy(img, sx + 2 * d + w, sy + d, dx + 2 * d + w, dy + d, w, h);
    }

    /** Правая рука и нога → левые (основной слой и оверлей). */
    public static void mirrorRightToLeft(PixelImage img, boolean slim) {
        int aw = slim ? 3 : 4;
        mirrorLimb(img, 0, 16, 16, 48, 4);
        mirrorLimb(img, 0, 32, 0, 48, 4);
        mirrorLimb(img, 40, 16, 32, 48, aw);
        mirrorLimb(img, 40, 32, 48, 48, aw);
    }

    /** Приводит любую картинку к скину 64×64 (старый формат 64×32 достраивается зеркалом). */
    public static PixelImage toSkin(PixelImage src, boolean slim) {
        if (src.w == 64 && src.h == 64) return src;
        PixelImage r = new PixelImage(64, 64);
        if (src.w == 64 && src.h == 32) {
            for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) r.px[y * 64 + x] = src.px[y * 64 + x];
            mirrorRightToLeft(r, slim);
            return r;
        }
        return src.resized(64, 64);
    }
}
