package dev.ocl.client.resourcepack;

import net.minecraft.resource.DirectoryResourcePack;
import net.minecraft.resource.ResourcePackInfo;
import net.minecraft.resource.ResourcePackPosition;
import net.minecraft.resource.ResourcePackProfile;
import net.minecraft.resource.ResourcePackSource;
import net.minecraft.resource.ResourceType;
import net.minecraft.resource.ZipResourcePack;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Подпапки в resourcepacks: каждая папка с паками показывается в меню как один пак с id «folder/имя». */
public final class ResourcePackFolderHelper {
    public static final String PREFIX = "folder/";

    private ResourcePackFolderHelper() {}

    public static boolean isFolder(String packName) { return packName != null && packName.startsWith(PREFIX); }

    public static String sanitize(String name) {
        if (name == null) return "";
        return name.trim().replaceAll("[^\\p{L}\\p{N} _\\-]", "").trim();
    }

    /** Вызывается после ванильного скана папки resourcepacks. */
    public static void register(Path packsDir, Consumer<ResourcePackProfile> add) {
        List<Path> dirs = new ArrayList<>();
        try (Stream<Path> s = Files.list(packsDir)) {
            s.filter(Files::isDirectory).sorted().forEach(dirs::add);
        } catch (IOException e) {
            e.printStackTrace();
            return;
        }
        for (Path dir : dirs) {
            String name = dir.getFileName().toString();
            if (name.startsWith(".")) continue;

            List<ResourcePackProfile.PackFactory> factories = new ArrayList<>();
            try (Stream<Path> f = Files.list(dir)) {
                for (Path p : f.sorted().toList()) {
                    String n = p.getFileName().toString();
                    if (n.startsWith(".")) continue;
                    try {
                        if (Files.isDirectory(p)) {
                            if (Files.isRegularFile(p.resolve("pack.mcmeta"))) {
                                factories.add(new DirectoryResourcePack.DirectoryBackedFactory(p));
                            }
                        } else if ((n.endsWith(".zip") || n.endsWith(".jar")) && Files.isRegularFile(p)) {
                            factories.add(new ZipResourcePack.ZipBackedFactory(p));
                        }
                    } catch (Exception ignored) {}
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
            if (factories.isEmpty()) continue;

            ResourcePackInfo info = new ResourcePackInfo(PREFIX + name, Text.literal("\uD83D\uDCC1 " + name),
                    ResourcePackSource.NONE, Optional.empty());
            ResourcePackProfile profile = ResourcePackProfile.create(info, new FolderResourcePack.Factory(factories),
                    ResourceType.CLIENT_RESOURCES, new ResourcePackPosition(false, ResourcePackProfile.InsertionPosition.TOP, false));
            if (profile != null) add.accept(profile);
        }
    }

    /** Имя папки по id пака: «folder/PvP» -> «PvP». */
    public static String title(String packName) {
        return isFolder(packName) ? packName.substring(PREFIX.length()) : packName;
    }
}
