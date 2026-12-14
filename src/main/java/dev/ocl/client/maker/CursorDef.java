package dev.ocl.client.maker;

import java.util.Arrays;

/**
 * Курсор из Maker: пиксели и точка клика (hotspot). Хранится как JSON в
 * config/oclclient/maker/cursors. Точка клика не входит в картинку и PNG.
 */
public final class CursorDef {
    public int size = 16;
    public int[] px = new int[16 * 16];
    /** Пиксель, в котором находится кончик/точка нажатия. */
    public int hotX, hotY;

    public CursorDef() {}

    /** Чинит данные после загрузки из JSON. */
    public CursorDef normalize() {
        if (size < 8 || size > 64) size = 16;
        if (px == null || px.length != size * size) px = Arrays.copyOf(px == null ? new int[0] : px, size * size);
        hotX = Math.max(0, Math.min(size - 1, hotX));
        hotY = Math.max(0, Math.min(size - 1, hotY));
        return this;
    }

    public PixelImage image() { return new PixelImage(size, size, px); }

    // ---------------------------------------------------------------- заготовки

    public static final String[][] PRESETS = {
            {"arrow", "Стрелка"}, {"cross", "Крест"}, {"dot", "Точка"},
            {"ring", "Кольцо"}, {"target", "Прицел"}};

    public static CursorDef preset(String id) {
        CursorDef d = switch (id == null ? "" : id) {
            case "cross" -> cross();
            case "dot" -> dot();
            case "ring" -> ring(false);
            case "target" -> ring(true);
            default -> arrow();
        };
        d.normalize();
        return d;
    }

    /** Классическая стрелка: рисуется строковой картой, чтобы форма читалась в коде. */
    private static CursorDef arrow() {
        String[] art = {
                "..#.............",
                "..##............",
                "..#w#...........",
                "..#ww#..........",
                "..#www#.........",
                "..#wwww#........",
                "..#wwwww#.......",
                "..#wwwwww#......",
                "..#wwwwwww#.....",
                "..#wwwwwwww#....",
                "..#wwwwwwwww#...",
                "..#wwww#........",
                "..#www#.........",
                "..#ww#..........",
                "..#w#...........",
                "..##............"
        };
        CursorDef d = new CursorDef();
        d.size = 16;
        d.px = new int[16 * 16];
        for (int y = 0; y < art.length; y++) {
            for (int x = 0; x < art[y].length(); x++) {
                d.px[y * 16 + x] = switch (art[y].charAt(x)) {
                    case '#' -> 0xFF000000;
                    case 'w' -> 0xFFFFFFFF;
                    default -> 0;
                };
            }
        }
        d.hotX = 2;
        d.hotY = 0;
        return d;
    }

    private static CursorDef cross() {
        CursorDef d = blank();
        int c = 8;
        // чёрная обводка
        for (int i = 2; i <= 13; i++) {
            for (int t = -2; t <= 1; t++) {
                d.px[i * d.size + c + t] = 0xFF000000;
                d.px[(c + t) * d.size + i] = 0xFF000000;
            }
        }
        // белый крест
        for (int i = 3; i <= 12; i++) {
            d.px[i * d.size + c - 1] = 0xFFFFFFFF;
            d.px[i * d.size + c] = 0xFFFFFFFF;
            d.px[(c - 1) * d.size + i] = 0xFFFFFFFF;
            d.px[c * d.size + i] = 0xFFFFFFFF;
        }
        d.hotX = c;
        d.hotY = c;
        return d;
    }

    private static CursorDef dot() {
        CursorDef d = blank();
        int c = 8;
        for (int y = c - 2; y <= c + 1; y++) {
            for (int x = c - 2; x <= c + 1; x++) d.px[y * d.size + x] = 0xFF000000;
        }
        for (int y = c - 1; y <= c; y++) {
            for (int x = c - 1; x <= c; x++) d.px[y * d.size + x] = 0xFFFFFFFF;
        }
        d.hotX = c;
        d.hotY = c;
        return d;
    }

    private static CursorDef ring(boolean target) {
        CursorDef d = blank();
        double c = 7.5;
        for (int y = 0; y < d.size; y++) {
            for (int x = 0; x < d.size; x++) {
                double r = Math.sqrt((x - c) * (x - c) + (y - c) * (y - c));
                if (r >= 4.4 && r <= 6.0) d.px[y * d.size + x] = 0xFF000000;
                if (r >= 5.0 && r <= 5.55) d.px[y * d.size + x] = 0xFFFFFFFF;
            }
        }
        if (target) {
            for (int y = 7; y <= 8; y++) for (int x = 7; x <= 8; x++) d.px[y * d.size + x] = 0xFFFFFFFF;
        }
        d.hotX = 8;
        d.hotY = 8;
        return d;
    }

    private static CursorDef blank() {
        CursorDef d = new CursorDef();
        d.size = 16;
        d.px = new int[16 * 16];
        return d;
    }

    /** Курсор из готовой картинки: вписывает в квадрат до 64×64, точка клика — центр. */
    public static CursorDef fromImage(PixelImage img) {
        PixelImage src = img;
        int max = Math.max(img.w, img.h);
        if (max > 64) {
            int nw = Math.max(1, img.w * 64 / max);
            int nh = Math.max(1, img.h * 64 / max);
            src = img.resized(nw, nh);
        }
        int s = Math.max(8, Math.min(64, Math.max(src.w, src.h)));
        CursorDef d = new CursorDef();
        d.size = s;
        d.px = new int[s * s];
        int ox = (s - src.w) / 2, oy = (s - src.h) / 2;
        for (int y = 0; y < src.h; y++) {
            for (int x = 0; x < src.w; x++) d.px[(oy + y) * s + ox + x] = src.px[y * src.w + x];
        }
        d.hotX = s / 2;
        d.hotY = s / 2;
        return d;
    }
}
