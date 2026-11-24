package dev.ocl.client.waypoint;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class WaypointManager {
    public static final int[] PALETTE = {0xFF4C8DFF, 0xFF55FF55, 0xFFFF5555, 0xFFFFAA00, 0xFFFF55FF, 0xFF55FFFF, 0xFFFFFFFF};

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("oclclient-waypoints.json");
    private static List<Waypoint> all = new ArrayList<>();

    private WaypointManager() {}

    public static void load() {
        try {
            if (!Files.exists(FILE)) return;
            List<Waypoint> l = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8),
                    new TypeToken<List<Waypoint>>() {}.getType());
            if (l != null) all = l;
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(all), StandardCharsets.UTF_8);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static String worldId() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getCurrentServerEntry() != null) return "server:" + mc.getCurrentServerEntry().address;
        if (mc.getServer() != null) return "single:" + mc.getServer().getSaveProperties().getLevelName();
        return "unknown";
    }

    public static String dimId() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.world == null ? "minecraft:overworld" : mc.world.getRegistryKey().getValue().toString();
    }

    /** Метки текущего мира/сервера (все измерения). */
    public static List<Waypoint> current() {
        String w = worldId();
        List<Waypoint> r = new ArrayList<>();
        for (Waypoint wp : all) if (w.equals(wp.world)) r.add(wp);
        return r;
    }

    public static Waypoint add(String name, int x, int y, int z, int color) {
        Waypoint wp = new Waypoint(worldId(), dimId(), name, x, y, z, color);
        all.add(wp);
        save();
        return wp;
    }

    public static Waypoint addHere(String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return null;
        if (name == null || name.isBlank()) name = "Метка " + (current().size() + 1);
        BlockPos p = mc.player.getBlockPos();
        int color = PALETTE[current().size() % PALETTE.length];
        return add(name, p.getX(), p.getY(), p.getZ(), color);
    }

    public static void remove(Waypoint wp) {
        all.remove(wp);
        save();
    }

    public static void cycleColor(Waypoint wp) {
        int idx = 0;
        for (int i = 0; i < PALETTE.length; i++) if (PALETTE[i] == wp.color) idx = i;
        wp.color = PALETTE[(idx + 1) % PALETTE.length];
        save();
    }

    public static String dimTitle(String dim) {
        return switch (dim) {
            case "minecraft:overworld" -> "Верхний мир";
            case "minecraft:the_nether" -> "Незер";
            case "minecraft:the_end" -> "Энд";
            default -> dim;
        };
    }
}
