package dev.ocl.client.script;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.script.js.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** Папка скриптов, загрузка, горячая перезагрузка, команда /ocl, события чата, лимит отправки сообщений. */
public final class ScriptManager {
    private static final Map<String, ScriptInstance> SCRIPTS = new LinkedHashMap<>();
    private static final Deque<Long> SENT = new ArrayDeque<>();
    private static boolean inPrint;
    private static int pollTimer;
    private static boolean autoReload = true;

    private ScriptManager() {}

    public static Path dir() { return FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("scripts"); }
    private static Path dataDir() { return FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("script_data"); }

    public static Collection<ScriptInstance> all() { return SCRIPTS.values(); }
    public static ScriptInstance get(String file) { return SCRIPTS.get(file); }
    public static boolean autoReload() { return autoReload; }
    public static void setAutoReload(boolean v) { autoReload = v; }

    // ---------------- запуск ----------------
    /** Вызывать после ModuleManager.init() и до ConfigManager.load(), чтобы включённость и настройки восстановились. */
    public static void init() {
        try {
            Files.createDirectories(dir());
            ScriptExamples.installIfEmpty(dir());
        } catch (IOException e) {
            e.printStackTrace();
        }
        SandboxModule sb = new SandboxModule();
        ModuleManager.register(sb);
        scan(false);

        ClientTickEvents.END_CLIENT_TICK.register(c -> tick());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommandManager.literal("ocl")
                        .executes(ctx -> { help(); return 1; })
                        .then(ClientCommandManager.argument("args", StringArgumentType.greedyString()).executes(ctx -> {
                            runCommand(StringArgumentType.getString(ctx, "args"));
                            return 1;
                        }))));
    }

    public static void shutdown() {
        for (ScriptInstance s : SCRIPTS.values()) s.saveStorageIfDirty();
    }

    private static void tick() {
        if (MinecraftClient.getInstance().player == null) return;
        if (autoReload && ++pollTimer >= 20) {
            pollTimer = 0;
            scan(true);
        }
    }

    /** Сверяет папку со списком загруженных скриптов: новые — загрузить, изменённые — перезагрузить, пропавшие — убрать. */
    public static void scan(boolean announce) {
        Map<String, Path> found = new LinkedHashMap<>();
        try (Stream<Path> st = Files.list(dir())) {
            st.filter(p -> p.getFileName().toString().endsWith(".js")).sorted().forEach(p -> found.put(p.getFileName().toString(), p));
        } catch (IOException e) {
            return;
        }
        boolean changed = false;
        for (var e : found.entrySet()) {
            ScriptInstance old = SCRIPTS.get(e.getKey());
            long mod;
            try { mod = Files.getLastModifiedTime(e.getValue()).toMillis(); } catch (IOException ex) { continue; }
            if (old == null || old.lastModified != mod) {
                load(e.getValue(), mod, announce && old != null);
                changed = true;
            }
        }
        for (String f : new ArrayList<>(SCRIPTS.keySet())) {
            if (!found.containsKey(f)) { unload(SCRIPTS.remove(f)); changed = true; }
        }
        if (changed) syncMenu();
    }

    public static void reloadAll() {
        for (ScriptInstance s : new ArrayList<>(SCRIPTS.values())) s.lastModified = -1;
        scan(true);
    }

    private static void unload(ScriptInstance s) {
        if (s == null) return;
        if (s.module != null) {
            s.module.setEnabled(false);
            ModuleManager.unregister(s.module);
        }
        s.saveStorageIfDirty();
    }

    private static void load(Path path, long mod, boolean announce) {
        ScriptInstance old = SCRIPTS.get(path.getFileName().toString());
        ScriptInstance inst = new ScriptInstance(path);
        inst.lastModified = mod;
        boolean wasEnabled = old != null && old.module != null && old.module.isEnabled();
        if (old != null) unload(old);

        String src;
        try {
            src = Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            inst.error = "Не удалось прочитать файл";
            SCRIPTS.put(inst.file, inst);
            return;
        }

        inst.in = new Interp(ScriptInstance.LOAD_STEPS, ScriptInstance.LOAD_MS);
        ScriptApi.install(inst);
        inst.loading = true;
        try {
            inst.in.run(src);
        } catch (ScriptError | JSThrow e) {
            inst.error = Interp.describe(e);
            inst.addLog("[ошибка загрузки] " + inst.error);
        } catch (StackOverflowError e) {
            inst.error = "Слишком глубокая рекурсия";
        } catch (RuntimeException e) {
            inst.error = "Внутренняя ошибка: " + e;
        } finally {
            inst.loading = false;
        }

        // модуль создаём всегда, даже при ошибке — чтобы скрипт был виден в меню и показывал причину
        String name = ScriptInstance.noticeName(inst.file);
        String desc = "Скрипт " + inst.file;
        JSObject decl = inst.declared;
        if (decl != null) {
            if (decl.get("name") instanceof String s && !s.isBlank()) name = s.strip();
            if (decl.get("description") instanceof String s) desc = s;
        }
        for (Module m : ModuleManager.all()) {
            if (m.name.equals(name) && !(m instanceof ScriptModule sm && sm.inst.file.equals(inst.file))) { name = name + " (" + inst.file + ")"; break; }
        }
        ScriptModule module = new ScriptModule(inst, name, desc);
        inst.module = module;
        if (decl != null && decl.get("settings") instanceof JSObject defs) {
            try { module.declare(defs); } catch (RuntimeException e) { inst.error = "Ошибка в settings: " + e.getMessage(); }
        }
        if (old != null && old.module != null) module.adopt(old.module);
        SCRIPTS.put(inst.file, inst);
        ModuleManager.register(module);
        if (wasEnabled && inst.error == null) module.setEnabled(true);
        if (announce) {
            if (inst.error == null) print("§a[" + inst.file + "] §7перезагружен");
            else print("§c[" + inst.file + "] §7ошибка: " + inst.error);
        }
    }

    /** Список функций в меню: категория «Модули» (меню Graphs) показывает актуальные модули. */
    public static void syncMenu() {
        SandboxModule.refreshMenu();
    }

    // ---------------- чат ----------------
    public static void print(String msg) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud == null) return;
        inPrint = true;
        try {
            mc.inGameHud.getChatHud().addMessage(Text.literal(msg));
        } finally {
            inPrint = false;
        }
    }

    public static void onChat(String text) {
        if (inPrint || SCRIPTS.isEmpty()) return;
        for (ScriptInstance s : SCRIPTS.values()) {
            if (s.module != null && s.module.isEnabled() && s.handlers.containsKey("chat")) s.emit("chat", text);
        }
    }

    /** Событие attack: вызывается прямо перед ударом по существу; скрипт ещё может сменить слот. */
    public static void onAttack(net.minecraft.entity.Entity target) {
        if (SCRIPTS.isEmpty() || target == null) return;
        for (ScriptInstance s : SCRIPTS.values()) {
            if (s.module == null || !s.module.isEnabled() || !s.handlers.containsKey("attack") || s.in == null) continue;
            s.emit("attack", ScriptApi.entityObj(s.in, target));
        }
    }

    /** Отправка в чат или команды сервера: не чаще 2 в секунду на все скрипты вместе, не длиннее 256 символов. */
    static boolean sendChat(ScriptInstance inst, String msg) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.getNetworkHandler() == null) return false;
        msg = msg.strip();
        if (msg.isEmpty()) return false;
        if (msg.length() > 256) msg = msg.substring(0, 256);
        long now = System.currentTimeMillis();
        while (!SENT.isEmpty() && now - SENT.peekFirst() > 1000) SENT.pollFirst();
        if (SENT.size() >= 2) {
            inst.addLog("[лимит] chat.send пропущен: не больше 2 сообщений в секунду");
            return false;
        }
        SENT.addLast(now);
        if (msg.startsWith("/")) mc.getNetworkHandler().sendChatCommand(msg.substring(1));
        else mc.getNetworkHandler().sendChatMessage(msg);
        return true;
    }

    // ---------------- /ocl ----------------
    private static void help() {
        print("§b/ocl <команда> [аргументы]§7 — команды, добавленные скриптами:");
        boolean any = false;
        for (ScriptInstance s : SCRIPTS.values()) {
            for (String c : s.commands.keySet()) {
                any = true;
                String h = s.commandHelp.get(c);
                print("§7  " + c + (h == null ? "" : " — " + h) + " §8[" + s.file + "]");
            }
        }
        if (!any) print("§7  (пока нет ни одной)");
        print("§7Служебные: §f/ocl reload§7 — перезагрузить скрипты, §f/ocl scripts§7 — список");
    }

    private static void runCommand(String line) {
        String[] parts = line.trim().split("\\s+", 2);
        String cmd = parts[0].toLowerCase();
        String rest = parts.length > 1 ? parts[1] : "";
        if (cmd.equals("reload")) { reloadAll(); print("§a[Скрипты] перезагружены: " + SCRIPTS.size()); return; }
        if (cmd.equals("scripts")) {
            for (ScriptInstance s : SCRIPTS.values())
                print((s.error != null ? "§c" : s.module != null && s.module.isEnabled() ? "§a" : "§7") + s.file + (s.error != null ? " §7— " + s.error : ""));
            return;
        }
        for (ScriptInstance s : SCRIPTS.values()) {
            JSFunction f = s.commands.get(cmd);
            if (f == null || s.module == null || !s.module.isEnabled()) continue;
            JSArray args = s.in.arr();
            if (!rest.isBlank()) for (String a : rest.split("\\s+")) args.list.add(a);
            s.call(f, ScriptInstance.EVENT_STEPS, ScriptInstance.EVENT_MS, args, rest);
            return;
        }
        print("§cНет такой команды (или скрипт выключен): " + cmd + "§7. /ocl — список.");
    }

    // ---------------- хранилище ----------------
    static JSObject readStorage(ScriptInstance inst) {
        try {
            Path p = dataDir().resolve(inst.file + ".json");
            if (Files.exists(p)) {
                Object v = inst.in.fromJson(Files.readString(p, StandardCharsets.UTF_8));
                if (v instanceof JSObject o) return o;
            }
        } catch (Exception ignored) {}
        return inst.in.obj();
    }

    static void writeStorage(String file, String json) {
        try {
            Files.createDirectories(dataDir());
            Files.writeString(dataDir().resolve(file + ".json"), json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
