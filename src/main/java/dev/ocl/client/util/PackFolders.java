package dev.ocl.client.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Работа с подпапками внутри resourcepacks/. */
public final class PackFolders {
    private PackFolders() {}

    public static Path root() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("resourcepacks");
    }

    private static boolean isPack(Path p) {
        if (Files.isDirectory(p)) return Files.exists(p.resolve("pack.mcmeta"));
        return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    /** Подпапки resourcepacks, которые сами паками не являются. */
    public static List<Path> folders() {
        List<Path> r = new ArrayList<>();
        try {
            Files.createDirectories(root());
            try (Stream<Path> s = Files.list(root())) {
                s.filter(Files::isDirectory).filter(p -> !Files.exists(p.resolve("pack.mcmeta"))).forEach(r::add);
            }
        } catch (IOException ignored) {}
        r.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
        return r;
    }

    /** Паки (zip или папки с pack.mcmeta) внутри папки. */
    public static List<Path> packsIn(Path folder) {
        List<Path> r = new ArrayList<>();
        try (Stream<Path> s = Files.list(folder)) {
            s.filter(PackFolders::isPack).forEach(r::add);
        } catch (IOException ignored) {}
        r.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
        return r;
    }

    /**
     * Применяет паки из подпапки.
     * replaceAndMove = false: файлы копируются в resourcepacks, паки включаются поверх уже включённых.
     * replaceAndMove = true: текущие паки отключаются, файлы переносятся в resourcepacks, включаются только они.
     * @return сколько паков не удалось обработать
     */
    public static int apply(List<Path> packs, boolean replaceAndMove) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ResourcePackManager rpm = mc.getResourcePackManager();
        Path root = root();
        List<String> ids = new ArrayList<>();
        int failed = 0;
        for (Path p : packs) {
            String fn = p.getFileName().toString();
            Path target = root.resolve(fn);
            try {
                if (replaceAndMove) {
                    if (Files.exists(target)) deleteTree(target);
                    try {
                        Files.move(p, target);
                    } catch (IOException e) {
                        copyTree(p, target);
                        deleteTree(p);
                    }
                } else if (!Files.exists(target)) {
                    copyTree(p, target);
                }
                ids.add("file/" + fn);
            } catch (IOException e) {
                e.printStackTrace();
                failed++;
            }
        }
        rpm.scanPacks();
        List<String> enabled = new ArrayList<>();
        for (String id : rpm.getEnabledIds()) {
            if (replaceAndMove && id.startsWith("file/")) continue;
            enabled.add(id);
        }
        for (String id : ids) {
            if (rpm.getIds().contains(id) && !enabled.contains(id)) enabled.add(id);
        }
        rpm.setEnabledProfiles(enabled);
        mc.options.refreshResourcePacks(rpm);
        return failed;
    }

    private static void copyTree(Path src, Path dst) throws IOException {
        if (!Files.isDirectory(src)) {
            Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        try (Stream<Path> s = Files.walk(src)) {
            for (Path p : s.toList()) {
                Path t = dst.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else Files.copy(p, t, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void deleteTree(Path p) throws IOException {
        if (!Files.exists(p)) return;
        try (Stream<Path> s = Files.walk(p)) {
            for (Path x : s.sorted(Comparator.reverseOrder()).toList()) Files.delete(x);
        }
    }
}
