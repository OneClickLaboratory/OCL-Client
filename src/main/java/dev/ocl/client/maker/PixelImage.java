package dev.ocl.client.maker;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Картинка в памяти: ARGB-пиксели без привязки к Minecraft. */
public final class PixelImage {
    public final int w, h;
    public final int[] px;

    public PixelImage(int w, int h) {
        this.w = w;
        this.h = h;
        this.px = new int[w * h];
    }

    public PixelImage(int w, int h, int[] data) {
        this(w, h);
        System.arraycopy(data, 0, px, 0, Math.min(data.length, px.length));
    }

    public boolean in(int x, int y) { return x >= 0 && y >= 0 && x < w && y < h; }

    public int get(int x, int y) { return in(x, y) ? px[y * w + x] : 0; }

    public void set(int x, int y, int argb) { if (in(x, y)) px[y * w + x] = argb; }

    public PixelImage copy() { return new PixelImage(w, h, px); }

    /** Масштаб «ближайший сосед». */
    public PixelImage resized(int nw, int nh) {
        PixelImage r = new PixelImage(nw, nh);
        for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) r.px[y * nw + x] = px[(y * h / nh) * w + (x * w / nw)];
        }
        return r;
    }

    /** Вырезает прямоугольник. */
    public PixelImage sub(int sx, int sy, int sw, int sh) {
        PixelImage r = new PixelImage(sw, sh);
        for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) r.px[y * sw + x] = get(sx + x, sy + y);
        return r;
    }

    public static PixelImage fromPng(byte[] data) throws IOException {
        BufferedImage bi = ImageIO.read(new ByteArrayInputStream(data));
        if (bi == null) throw new IOException("не картинка");
        PixelImage r = new PixelImage(bi.getWidth(), bi.getHeight());
        bi.getRGB(0, 0, r.w, r.h, r.px, 0, r.w);
        return r;
    }

    public byte[] toPng() throws IOException {
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        bi.setRGB(0, 0, w, h, px, 0, w);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(bi, "png", out);
        return out.toByteArray();
    }

    /** Склеивает кадры (одинакового размера) в вертикальную ленту — формат анимации Minecraft. */
    public static PixelImage stack(List<int[]> frames, int fw, int fh) {
        PixelImage r = new PixelImage(fw, fh * frames.size());
        for (int i = 0; i < frames.size(); i++) System.arraycopy(frames.get(i), 0, r.px, i * fw * fh, fw * fh);
        return r;
    }

    /** Индексы связной области (по 4 соседям) с тем же значением, что в точке (x, y). */
    public static List<Integer> flood(int[] data, int w, int h, int x, int y) {
        List<Integer> out = new ArrayList<>();
        if (x < 0 || y < 0 || x >= w || y >= h) return out;
        int target = data[y * w + x];
        boolean[] seen = new boolean[w * h];
        ArrayDeque<Integer> stack = new ArrayDeque<>();
        stack.push(y * w + x);
        seen[y * w + x] = true;
        while (!stack.isEmpty()) {
            int i = stack.pop();
            out.add(i);
            int cx = i % w, cy = i / w;
            int[][] n = {{cx - 1, cy}, {cx + 1, cy}, {cx, cy - 1}, {cx, cy + 1}};
            for (int[] p : n) {
                if (p[0] < 0 || p[1] < 0 || p[0] >= w || p[1] >= h) continue;
                int j = p[1] * w + p[0];
                if (seen[j] || data[j] != target) continue;
                seen[j] = true;
                stack.push(j);
            }
        }
        return out;
    }

    /** Связная область видимых пикселей (альфа > 0) — для назначения частей прицела. */
    public static List<Integer> floodVisible(int[] data, int w, int h, int x, int y) {
        List<Integer> out = new ArrayList<>();
        if (x < 0 || y < 0 || x >= w || y >= h || (data[y * w + x] >>> 24) == 0) return out;
        boolean[] seen = new boolean[w * h];
        ArrayDeque<Integer> stack = new ArrayDeque<>();
        stack.push(y * w + x);
        seen[y * w + x] = true;
        while (!stack.isEmpty()) {
            int i = stack.pop();
            out.add(i);
            int cx = i % w, cy = i / w;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = cx + dx, ny = cy + dy;
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int j = ny * w + nx;
                    if (seen[j] || (data[j] >>> 24) == 0) continue;
                    seen[j] = true;
                    stack.push(j);
                }
            }
        }
        return out;
    }
}
