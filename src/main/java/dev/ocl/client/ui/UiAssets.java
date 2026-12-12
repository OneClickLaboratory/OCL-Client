package dev.ocl.client.ui;

import dev.ocl.client.maker.MakerStore;
import dev.ocl.client.maker.MakerTex;
import dev.ocl.client.maker.PixelImage;
import dev.ocl.client.util.Compat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Картинки для блоков интерфейса. Источники (поле «Картинка»):
 *   maker:Имя      — текстура, нарисованная в Maker (обновляется сама, как только её пересохранили)
 *   file:имя.png   — файл из config/oclclient/ui/
 *   путь:к.png     — ресурс игры или ресурспака, например minecraft:textures/gui/container/inventory.png
 *   icon:имя       — иконка клиента (обрабатывает UiRuntime)
 */
public final class UiAssets {
    private UiAssets() {}

    public record Tex(Identifier id, int w, int h) {}

    private static final class Entry { Tex tex; long stamp = Long.MIN_VALUE, checked; }

    private static final Map<String, Entry> CACHE = new HashMap<>();

    public static Path dir() {
        Path d = FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("ui");
        try { Files.createDirectories(d); } catch (Exception ignored) {}
        return d;
    }

    public static List<String> makerTextures() {
        List<String> out = new ArrayList<>();
        for (String n : MakerStore.names(MakerStore.TEXTURES, ".json")) out.add("maker:" + n);
        return out;
    }

    public static List<String> files() {
        List<String> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir())) {
            for (Path p : s.toList()) {
                String n = p.getFileName().toString();
                if (n.toLowerCase(Locale.ROOT).endsWith(".png")) out.add("file:" + n);
            }
        } catch (Exception ignored) {}
        java.util.Collections.sort(out);
        return out;
    }

    /** Текстура по источнику или null, если пусто/нет/не читается. Дёшево вызывать каждый кадр. */
    public static Tex resolve(String src) {
        if (src == null) return null;
        String s = src.trim();
        if (s.isEmpty() || s.startsWith("icon:")) return null;
        long now = System.currentTimeMillis();
        Entry e = CACHE.computeIfAbsent(s, k -> new Entry());
        if (e.tex != null && now - e.checked < 800) return e.tex.id() == null ? null : e.tex;
        if (e.tex == null && e.checked != 0 && now - e.checked < 800) return null;
        e.checked = now;
        try {
            if (s.startsWith("maker:")) loadMaker(e, s.substring(6));
            else if (s.startsWith("file:")) loadFile(e, s.substring(5));
            else loadResource(e, s);
        } catch (Throwable t) {
            e.tex = new Tex(null, 0, 0);
        }
        return e.tex == null || e.tex.id() == null ? null : e.tex;
    }

    private static Identifier idFor(String kind, String key) {
        return Identifier.of("oclclient", "ui/" + kind + "_" + Integer.toHexString(key.hashCode()));
    }

    private static void loadMaker(Entry e, String name) throws Exception {
        String file = MakerStore.safe(name) + ".json";
        Path p = MakerStore.dir(MakerStore.TEXTURES).resolve(file);
        long stamp = Files.isRegularFile(p) ? Files.getLastModifiedTime(p).toMillis() : -1;
        if (e.tex != null && e.stamp == stamp) return;
        e.stamp = stamp;
        MakerStore.TexProject tp = MakerStore.loadJson(MakerStore.TEXTURES, file, MakerStore.TexProject.class);
        if (tp == null || tp.frames == null || tp.frames.isEmpty() || tp.frames.get(0).length != tp.w * tp.h) { e.tex = new Tex(null, 0, 0); return; }
        Identifier id = idFor("maker", name);
        e.tex = MakerTex.upload(id, new PixelImage(tp.w, tp.h, tp.frames.get(0))) ? new Tex(id, tp.w, tp.h) : new Tex(null, 0, 0);
    }

    private static void loadFile(Entry e, String name) throws Exception {
        Path base = dir().toAbsolutePath().normalize();
        String n = name.trim();
        if (!n.toLowerCase(Locale.ROOT).endsWith(".png")) n += ".png";
        Path p = base.resolve(n).normalize();
        if (!p.startsWith(base) || !Files.isRegularFile(p)) { e.tex = new Tex(null, 0, 0); return; }
        long stamp = Files.getLastModifiedTime(p).toMillis();
        if (e.tex != null && e.stamp == stamp) return;
        e.stamp = stamp;
        PixelImage img = PixelImage.fromPng(Files.readAllBytes(p));
        Identifier id = idFor("file", n);
        e.tex = MakerTex.upload(id, img) ? new Tex(id, img.w, img.h) : new Tex(null, 0, 0);
    }

    private static void loadResource(Entry e, String src) throws Exception {
        if (e.tex != null) return;
        Identifier id = Identifier.tryParse(src);
        if (id == null) { e.tex = new Tex(null, 0, 0); return; }
        int w = 0, h = 0;
        try (InputStream in = MinecraftClient.getInstance().getResourceManager().open(id)) {
            byte[] head = in.readNBytes(24);      // сигнатура PNG + блок IHDR: ширина и высота
            if (head.length == 24) {
                w = ((head[16] & 255) << 24) | ((head[17] & 255) << 16) | ((head[18] & 255) << 8) | (head[19] & 255);
                h = ((head[20] & 255) << 24) | ((head[21] & 255) << 16) | ((head[22] & 255) << 8) | (head[23] & 255);
            }
        } catch (Exception missing) {
            e.tex = new Tex(null, 0, 0);
            return;
        }
        e.tex = new Tex(id, w, h);
    }

    public static void clear() { CACHE.clear(); }

    // ------------------------------------------------------------------ рисование

    /** Растянуть всю текстуру на прямоугольник. */
    public static void draw(DrawContext ctx, Tex t, int x, int y, int w, int h, int tint) {
        if (w <= 0 || h <= 0) return;
        Compat.tex(ctx, t.id(), x, y, 0f, 0f, w, h, w, h, tint);
    }

    /** 9-slice: углы 1:1, края и середина растягиваются. slice — ширина рамки в пикселях текстуры. */
    public static void drawNine(DrawContext ctx, Tex t, int x, int y, int w, int h, int slice, int tint) {
        int tw = t.w(), th = t.h();
        if (slice <= 0 || tw <= 0 || th <= 0 || slice * 2 >= tw || slice * 2 >= th) { draw(ctx, t, x, y, w, h, tint); return; }
        int s = slice;
        int bx = Math.min(s, w / 2), by = Math.min(s, h / 2);
        int mw = w - 2 * bx, mh = h - 2 * by;
        int[] us = {0, s, tw - s}, vs = {0, s, th - s};
        int[] rw = {s, tw - 2 * s, s}, rh = {s, th - 2 * s, s};
        int[] dxs = {x, x + bx, x + w - bx}, dys = {y, y + by, y + h - by};
        int[] dw = {bx, mw, bx}, dh = {by, mh, by};
        for (int j = 0; j < 3; j++) for (int i = 0; i < 3; i++) part(ctx, t, dxs[i], dys[j], dw[i], dh[j], us[i], vs[j], rw[i], rh[j], tint);
    }

    private static void part(DrawContext ctx, Tex t, int dx, int dy, int dw, int dh, int u, int v, int rw, int rh, int tint) {
        if (dw <= 0 || dh <= 0 || rw <= 0 || rh <= 0) return;
        Compat.push(ctx);
        Compat.translate(ctx, dx, dy, 0);
        Compat.scale(ctx, (double) dw / rw, (double) dh / rh, 1);
        Compat.tex(ctx, t.id(), 0, 0, u, v, rw, rh, t.w(), t.h(), tint);
        Compat.pop(ctx);
    }
}
