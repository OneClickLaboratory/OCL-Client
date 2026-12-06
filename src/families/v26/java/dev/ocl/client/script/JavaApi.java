package dev.ocl.client.script;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.script.interop.*;
import dev.ocl.client.script.js.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/**
 * Глобальный объект Java в скрипте: Java.type(…), Java.mc(), Java.player(), Java.world(), Java.entity(id), Java.screen().
 * Работает только у скриптов с разрешением «java» (см. ScriptPerms и команду /ocl allow).
 */
final class JavaApi {
    private static JavaPolicy policy;

    private JavaApi() {}

    /** Одна политика и одна таблица имён на всю игру. */
    private static synchronized JavaPolicy policy() {
        if (policy == null) policy = new JavaPolicy(resolveNames());
        return policy;
    }

    /**
     * В среде разработки имена игры совпадают с Yarn — таблица не нужна. В собранной игре классы называются class_310,
     * поэтому скрипту нужна таблица: положи mappings.tiny из архива yarn-<версия>-v2.jar в assets/oclclient/mappings/yarn.tiny
     * (можно сжатый: yarn.tiny.gz). Без неё мост выключен.
     */
    private static NameMap resolveNames() {
        try {
            String ns = FabricLoader.getInstance().getMappingResolver().getCurrentRuntimeNamespace();
            if ("named".equals(ns)) return NameMap.IDENTITY;
            for (String res : new String[]{"yarn.tiny", "yarn.tiny.gz"}) {
                try (InputStream is = JavaApi.class.getResourceAsStream("/assets/oclclient/mappings/" + res)) {
                    if (is == null) continue;
                    InputStream src = res.endsWith(".gz") ? new GZIPInputStream(is) : is;
                    return TinyNames.parse(new InputStreamReader(src, StandardCharsets.UTF_8), "intermediary", "named");
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return NameMap.UNAVAILABLE;
    }

    static void install(ScriptInstance inst) {
        Interp in = inst.in;
        JavaBridge b = JavaBridge.install(in, policy(), new JavaBridge.Host() {
            @Override public void log(String msg) { inst.addLog(msg); }
            @Override public void freshBudget(Interp i) { i.budget(inst.eventSteps(), inst.eventMs()); }
            @Override public String denied() {
                if (inst.has("java")) return null;
                if (inst.requested.contains("java"))
                    return "Разрешение «java» для " + inst.file + " ещё не выдано. Проверь код скрипта и выполни /ocl allow " + inst.file;
                return "Нужен доступ «java»: добавь permissions: [\"java\"] в module({…}) и выполни /ocl allow " + inst.file;
            }
        });
        inst.bridge = b;
        Minecraft mc = Minecraft.getInstance();
        JSObject j = b.api();
        in.def(j, "mc", (i, s, a) -> { b.ensure(); return b.wrap(mc); });
        in.def(j, "player", (i, s, a) -> { b.ensure(); return b.wrap(mc.player); });
        in.def(j, "world", (i, s, a) -> { b.ensure(); return b.wrap(mc.level); });
        in.def(j, "screen", (i, s, a) -> { b.ensure(); return b.wrap(Mc26.screen()); });
        in.def(j, "entity", (i, s, a) -> {
            b.ensure();
            if (mc.level == null || a.length == 0) return null;
            return b.wrap(mc.level.getEntity((int) JS.toNum(a[0])));
        });
    }
}
