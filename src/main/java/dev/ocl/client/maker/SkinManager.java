package dev.ocl.client.maker;

import dev.ocl.client.util.DataStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;

/**
 * Скин из Maker: подменяет текстуру твоего игрока (видно только тебе, как косметика).
 * Пока открыт редактор скина, вместо сохранённого показывается его живое превью.
 */
public final class SkinManager {
    private static final Identifier TEX = Identifier.of("oclclient", "maker/skin");

    private static final class State {
        String name = "";
        boolean on;
    }

    private static State state;
    private static PixelImage image;     // что сейчас загружено в TEX
    private static boolean imageSlim;
    private static boolean dirty = true;
    private static PixelImage preview;
    private static boolean previewSlim;
    private static boolean uploadedOnce;

    private SkinManager() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load("maker_skin.json", State.class, new State());
            if (state.name == null) state.name = "";
        }
        return state;
    }

    public static boolean isOn() { return st().on && !st().name.isEmpty(); }
    public static String activeName() { return isOn() ? st().name : ""; }

    /** Включает сохранённый скин проекта. */
    public static boolean apply(String name) {
        byte[] png = MakerStore.read(MakerStore.SKINS, MakerStore.safe(name) + ".png");
        if (png == null) return false;
        st().name = name;
        st().on = true;
        DataStore.save("maker_skin.json", st());
        loadSaved();
        return true;
    }

    public static void disable() {
        st().on = false;
        DataStore.save("maker_skin.json", st());
        image = null;
        dirty = true;
        release();
    }

    private static void loadSaved() {
        image = null;
        dirty = true;
        String n = st().name;
        if (n.isEmpty()) return;
        try {
            byte[] png = MakerStore.read(MakerStore.SKINS, MakerStore.safe(n) + ".png");
            if (png == null) return;
            image = SkinTemplate.toSkin(PixelImage.fromPng(png), false);
            MakerStore.SkinMeta meta = MakerStore.loadJson(MakerStore.SKINS, MakerStore.safe(n) + ".skin.json", MakerStore.SkinMeta.class);
            imageSlim = meta != null && meta.slim;
        } catch (Exception e) {
            e.printStackTrace();
            image = null;
        }
    }

    /** Редактор скина: показывать живое превью. Вызывать при каждом изменении пикселей (img — тот же объект). */
    public static void setPreview(PixelImage img, boolean slim) {
        preview = img;
        previewSlim = slim;
        dirty = true;
    }

    public static void clearPreview() {
        preview = null;
        dirty = true;
        if (!isOn()) release();
    }

    private static void release() {
        MakerTex.release(TEX);
        uploadedOnce = false;
    }

    private static boolean wantsSkin() { return preview != null || isOn(); }

    public static boolean slim() { return preview != null ? previewSlim : imageSlim; }

    /** Текстура для SkinTextures своего игрока или null. Вызывается из миксина. */
    public static Identifier textureFor(AbstractClientPlayerEntity p) {
        if (p == null || p != MinecraftClient.getInstance().player || !wantsSkin()) return null;
        if (preview == null && image == null && !st().name.isEmpty() && !uploadedOnce) loadSaved();
        PixelImage src = preview != null ? preview : image;
        if (src == null) return null;
        if (dirty || !uploadedOnce) {
            if (!MakerTex.upload(TEX, src)) return null;
            uploadedOnce = true;
            dirty = false;
        }
        return TEX;
    }
}
