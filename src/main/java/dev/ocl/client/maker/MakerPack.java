package dev.ocl.client.maker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ocl.client.util.AssetLib;
import dev.ocl.client.util.PackFolders;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Ресурспак «OCL Maker» (папка в resourcepacks): сюда пишется всё, что сделано в Maker.
 * Asset Editor видит его как обычный пак; текстуры вне стандартных коллекций попадают в коллекцию «Maker»
 * через манифест ocl_maker.json.
 */
public final class MakerPack {
    public static final String NAME = "OCL Maker";
    public static final String MANIFEST = "ocl_maker.json";
    private static final int PACK_FORMAT = 46;
    private static final Pattern REL = Pattern.compile("[a-z0-9_./-]+\\.png");

    private MakerPack() {}

    public static Path dir() { return PackFolders.root().resolve(NAME); }

    /** Проверяет путь текстуры относительно assets/minecraft/textures/. */
    public static String checkRel(String rel) {
        if (rel == null) return "укажи путь текстуры";
        String r = rel.trim().toLowerCase();
        if (r.isEmpty()) return "укажи путь текстуры";
        if (!REL.matcher(r).matches() || r.contains("..") || r.startsWith("/")) return "путь вида item/diamond_sword.png";
        return null;
    }

    private static void ensurePack() throws IOException {
        Path d = dir();
        Files.createDirectories(d);
        Path meta = d.resolve("pack.mcmeta");
        if (!Files.exists(meta)) {
            String json = "{\"pack\":{\"pack_format\":" + PACK_FORMAT + ",\"description\":\"OCL Maker\"}}";
            Files.write(meta, json.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Пишет текстуру (и .mcmeta анимации, если передан; иначе старый .mcmeta удаляется) и обновляет манифест. */
    public static void writeTexture(String rel, byte[] png, String mcmeta) throws IOException {
        String r = rel.trim().toLowerCase();
        ensurePack();
        Path f = dir().resolve(AssetLib.TEX + r);
        Files.createDirectories(f.getParent());
        Files.write(f, png);
        Path m = dir().resolve(AssetLib.TEX + r + ".mcmeta");
        if (mcmeta != null) Files.write(m, mcmeta.getBytes(StandardCharsets.UTF_8));
        else Files.deleteIfExists(m);
        addToManifest(r);
    }

    private static void addToManifest(String rel) throws IOException {
        Path mf = dir().resolve(MANIFEST);
        List<String> list = new ArrayList<>();
        if (Files.exists(mf)) {
            try {
                JsonElement e = JsonParser.parseString(Files.readString(mf, StandardCharsets.UTF_8));
                if (e.isJsonObject() && e.getAsJsonObject().has("textures")) {
                    for (JsonElement x : e.getAsJsonObject().getAsJsonArray("textures")) list.add(x.getAsString());
                }
            } catch (Exception ignored) {}
        }
        if (!list.contains(rel)) list.add(rel);
        JsonObject o = new JsonObject();
        JsonArray a = new JsonArray();
        for (String s : list) a.add(s);
        o.add("textures", a);
        Files.writeString(mf, o.toString(), StandardCharsets.UTF_8);
    }

    /** Текстуры, перечисленные в манифесте пака (для сканера Asset Editor). */
    public static List<String> manifest(Path packDir) {
        List<String> list = new ArrayList<>();
        try {
            Path mf = packDir.resolve(MANIFEST);
            if (!Files.exists(mf)) return list;
            JsonElement e = JsonParser.parseString(Files.readString(mf, StandardCharsets.UTF_8));
            if (e.isJsonObject() && e.getAsJsonObject().has("textures")) {
                for (JsonElement x : e.getAsJsonObject().getAsJsonArray("textures")) list.add(x.getAsString());
            }
        } catch (Exception ignored) {}
        return list;
    }

    /** Строка .mcmeta для анимации. */
    public static String animationMeta(int frametime, boolean interpolate) {
        return "{\"animation\":{\"frametime\":" + Math.max(1, frametime) + ",\"interpolate\":" + interpolate + "}}";
    }

    public static boolean isEnabled() {
        try {
            return MinecraftClient.getInstance().getResourcePackManager().getEnabledIds().contains("file/" + NAME);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Включает пак поверх остальных и перезагружает ресурсы. */
    public static void enable() {
        MinecraftClient mc = MinecraftClient.getInstance();
        ResourcePackManager rpm = mc.getResourcePackManager();
        rpm.scanPacks();
        String id = "file/" + NAME;
        List<String> before = new ArrayList<>(rpm.getEnabledIds());
        List<String> enabled = new ArrayList<>(before);
        enabled.remove(id);
        if (rpm.getIds().contains(id)) enabled.add(id);
        rpm.setEnabledProfiles(enabled);
        mc.options.refreshResourcePacks(rpm);
        if (enabled.equals(before)) mc.reloadResources();   // набор не поменялся — ресурсы сами не перезагрузятся
        AssetLib.clearCache();
    }

    /** Обновляет список текстур в Asset Editor. */
    public static void refreshAssetEditor() {
        AssetLib.clearCache();
        AssetLib.rescan();
    }
}
