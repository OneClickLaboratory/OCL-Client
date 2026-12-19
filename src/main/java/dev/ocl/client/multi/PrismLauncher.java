package dev.ocl.client.multi;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Работа с PrismLauncher: поиск инстансов с OCL Client, список MSA-аккаунтов, запуск через CLI. */
public final class PrismLauncher {
    private static final Pattern OCL_JAR = Pattern.compile("(?i)^ocl[-_]?client.*\\.jar$");
    private static final Pattern NICK = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

    private PrismLauncher() {}

    public record PrismInstance(String id, String label, File dir) {
        /** Рабочая папка игры (minecraft / .minecraft / корень инстанса). */
        public File gameDir() {
            File a = new File(dir, "minecraft");
            if (a.isDirectory()) return a;
            File b = new File(dir, ".minecraft");
            if (b.isDirectory()) return b;
            return dir;
        }
    }
    public record LaunchResult(boolean ok, String message) {}

    public static File dataDir() {
        String custom = System.getProperty("oclclient.prism.dir");
        if (custom != null && !custom.isBlank()) return new File(custom);
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) return new File(appData, "PrismLauncher");
        return new File(System.getProperty("user.home"), "AppData" + File.separator + "Roaming" + File.separator + "PrismLauncher");
    }

    public static File executable() {
        String custom = System.getProperty("oclclient.prism.exe");
        if (custom != null && !custom.isBlank()) {
            File f = new File(custom);
            if (f.isFile()) return f;
        }
        List<File> candidates = new ArrayList<>();
        String local = System.getenv("LOCALAPPDATA");
        if (local != null) candidates.add(new File(local, "Programs" + File.separator + "PrismLauncher" + File.separator + "PrismLauncher.exe"));
        String pf = System.getenv("ProgramFiles");
        if (pf != null) candidates.add(new File(pf, "PrismLauncher" + File.separator + "PrismLauncher.exe"));
        String pfx86 = System.getenv("ProgramFiles(x86)");
        if (pfx86 != null) candidates.add(new File(pfx86, "PrismLauncher" + File.separator + "PrismLauncher.exe"));
        for (File f : candidates) if (f.isFile()) return f;
        return null;
    }

    public static boolean hasOclJar(File instanceDir) {
        if (instanceDir == null || !instanceDir.isDirectory()) return false;
        String[] modsDirs = {"minecraft" + File.separator + "mods", "." + File.separator + "minecraft" + File.separator + "mods", "mods"};
        for (String sub : modsDirs) {
            File mods = new File(instanceDir, sub);
            if (!mods.isDirectory()) continue;
            File[] files = mods.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile()) continue;
                String name = f.getName();
                if (!name.toLowerCase(Locale.ROOT).endsWith(".jar")) continue;
                if (OCL_JAR.matcher(name).matches()) return true;
            }
        }
        return false;
    }

    /** Инстансы Prism, в которых установлен OCL Client. */
    public static List<PrismInstance> instances() {
        List<PrismInstance> out = new ArrayList<>();
        File dir = new File(dataDir(), "instances");
        File[] children = dir.listFiles(File::isDirectory);
        if (children == null) return out;
        for (File inst : children) {
            if (!hasOclJar(inst)) continue;
            String id = inst.getName();
            String name = cfgName(inst);
            String label = (name != null && !name.isBlank() && !name.equals(id)) ? name + " (" + id + ")" : id;
            out.add(new PrismInstance(id, label, inst));
        }
        out.sort(Comparator.comparing(i -> i.label().toLowerCase(Locale.ROOT)));
        return out;
    }

    private static String cfgName(File instDir) {
        File cfg = new File(instDir, "instance.cfg");
        if (!cfg.isFile()) return null;
        try {
            for (String line : Files.readAllLines(cfg.toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith("name=")) return line.substring(5).trim();
            }
        } catch (IOException ignored) {}
        return null;
    }

    /** Имена MSA-профилей из accounts.json (токены не читаем и не показываем). */
    public static List<String> msaAccounts() {
        Set<String> out = new LinkedHashSet<>();
        File f = new File(dataDir(), "accounts.json");
        if (!f.isFile()) return new ArrayList<>();
        try {
            String json = Files.readString(f.toPath(), StandardCharsets.UTF_8);
            JsonElement root = JsonParser.parseString(json);
            if (root == null || !root.isJsonObject()) return new ArrayList<>();
            JsonObject obj = root.getAsJsonObject();
            JsonElement arrEl = obj.get("accounts");
            if (arrEl == null || !arrEl.isJsonArray()) return new ArrayList<>();
            JsonArray arr = arrEl.getAsJsonArray();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject acc = el.getAsJsonObject();
                JsonElement typeEl = acc.get("type");
                if (typeEl == null || !typeEl.isJsonPrimitive()) continue;
                if (!"MSA".equalsIgnoreCase(typeEl.getAsString())) continue;
                JsonElement profEl = acc.get("profile");
                if (profEl == null || !profEl.isJsonObject()) continue;
                JsonElement nameEl = profEl.getAsJsonObject().get("name");
                if (nameEl != null && nameEl.isJsonPrimitive()) {
                    String name = nameEl.getAsString();
                    if (!name.isBlank()) out.add(name);
                }
            }
        } catch (Throwable ignored) {}
        return new ArrayList<>(out);
    }

    /** Запуск инстанса через PrismLauncher CLI. offlineNick не пустой — офлайн-режим, иначе MSA-профиль. */
    public static LaunchResult launch(PrismInstance inst, String msaAccount, String offlineNick) {
        if (inst == null) return new LaunchResult(false, "Выбери инстанс");
        if (!inst.dir().isDirectory() || !hasOclJar(inst.dir())) {
            return new LaunchResult(false, "В инстансе нет OCL Client");
        }
        boolean offline = offlineNick != null && !offlineNick.isBlank();
        String nick = offline ? offlineNick.trim() : "";
        if (offline) {
            if (!NICK.matcher(nick).matches()) return new LaunchResult(false, "Ник: 3–16 символов (буквы, цифры, _)");
        } else if (msaAccount == null || msaAccount.isBlank()) {
            return new LaunchResult(false, "Выбери аккаунт или введи офлайн-ник");
        }
        File exe = executable();
        if (exe == null) return new LaunchResult(false, "PrismLauncher.exe не найден");
        List<String> cmd = new ArrayList<>();
        cmd.add(exe.getAbsolutePath());
        cmd.add("-d");
        cmd.add(dataDir().getAbsolutePath());
        cmd.add("-l");
        cmd.add(inst.id());
        if (offline) {
            cmd.add("-o");
            cmd.add(nick);
        } else {
            cmd.add("-a");
            cmd.add(msaAccount);
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(dataDir());
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            pb.start();
            String acc = offline ? nick : msaAccount;
            return new LaunchResult(true, "Запуск: " + inst.label() + " · " + acc + " (появится в списке после загрузки)");
        } catch (Throwable t) {
            return new LaunchResult(false, "Ошибка запуска: " + t.getMessage());
        }
    }

    /** Файл latest.log инстанса (пишется Minecraft при запуске и закрытии). */
    public static File latestLog(File gameDir) {
        if (gameDir == null) return null;
        return new File(new File(gameDir, "logs"), "latest.log");
    }

    /** Начало latest.log (до maxBytes) — для определения стадии загрузки. */
    public static String readLogHead(File log, int maxBytes) {
        if (log == null || !log.isFile()) return "";
        return readLogRange(log, 0, maxBytes);
    }

    /** Хвост latest.log (до maxBytes) — для определения закрытия игры. */
    public static String readLogTail(File log, int maxBytes) {
        if (log == null || !log.isFile()) return "";
        return readLogRange(log, Math.max(0L, log.length() - maxBytes), maxBytes);
    }

    private static String readLogRange(File log, long offset, int maxBytes) {
        if (log == null || !log.isFile() || maxBytes <= 0) return "";
        try (RandomAccessFile raf = new RandomAccessFile(log, "r")) {
            long len = raf.length();
            if (offset >= len) return "";
            int n = (int) Math.min(maxBytes, len - offset);
            byte[] buf = new byte[n];
            raf.seek(offset);
            raf.readFully(buf);
            return new String(buf, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }
}
