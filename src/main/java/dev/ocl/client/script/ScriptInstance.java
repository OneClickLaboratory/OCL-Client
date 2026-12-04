package dev.ocl.client.script;

import dev.ocl.client.script.js.*;

import java.nio.file.Path;
import java.util.*;

/** Один загруженный скрипт: интерпретатор, обработчики событий, таймеры, хранилище, журнал. */
public final class ScriptInstance {
    public static final long LOAD_STEPS = 2_000_000, LOAD_MS = 1500;
    public static final long EVENT_STEPS = 60_000, EVENT_MS = 15;
    public static final long HUD_STEPS = 40_000, HUD_MS = 8;
    /** Скрипты с разрешением «java» делают больше работы за событие (поиск по миру, обход списков), поэтому бюджет у них выше. */
    public static final long JAVA_EVENT_STEPS = 2_000_000, JAVA_EVENT_MS = 40, JAVA_HUD_STEPS = 400_000, JAVA_HUD_MS = 16;

    public final String file;           // имя файла без пути
    public final Path path;
    public Interp in;
    public ScriptModule module;
    public JSObject declared;           // аргумент module({...})
    public final Map<String, List<JSFunction>> handlers = new HashMap<>();
    public final Map<String, JSFunction> commands = new LinkedHashMap<>();
    public final Map<String, String> commandHelp = new HashMap<>();
    public final List<Timer> timers = new ArrayList<>();
    public final Deque<String> log = new ArrayDeque<>();
    public JSObject storage;
    public JSObject settings;
    public boolean storageDirty;
    public boolean loading;
    public String hash = "";            // SHA-256 текста файла: к нему привязаны разрешения
    public final Set<String> requested = new LinkedHashSet<>(); // что скрипт просит в module({permissions})
    public final Set<String> granted = new HashSet<>();         // что из этого пользователь разрешил
    public dev.ocl.client.script.interop.JavaBridge bridge;
    public String error;                // последняя фатальная ошибка (модуль выключен)
    public int errorCount;
    public long lastModified;
    public int nextTimerId = 1;
    private final Map<String, Long> errorShown = new HashMap<>();

    public static final class Timer {
        public int id;
        public JSFunction fn;
        public long dueTick;
        public int periodTicks; // 0 — одноразовый
    }

    public ScriptInstance(Path path) {
        this.path = path;
        this.file = path.getFileName().toString();
    }

    public boolean has(String perm) { return granted.contains(perm); }
    public long eventSteps() { return has("java") ? JAVA_EVENT_STEPS : EVENT_STEPS; }
    public long eventMs() { return has("java") ? JAVA_EVENT_MS : EVENT_MS; }
    public long hudSteps() { return has("java") ? JAVA_HUD_STEPS : HUD_STEPS; }
    public long hudMs() { return has("java") ? JAVA_HUD_MS : HUD_MS; }

    public void addLog(String s) {
        synchronized (log) {
            log.addLast(s);
            while (log.size() > 300) log.removeFirst();
        }
    }

    public List<String> logLines() { synchronized (log) { return new ArrayList<>(log); } }

    /** Безопасный вызов обработчика: ошибки скрипта не ломают игру. Возвращает результат или UNDEF. */
    public Object call(JSFunction f, long steps, long ms, Object... args) {
        if (in == null) return JS.UNDEF;
        try {
            in.budget(steps, ms);
            return f.call(in, JS.UNDEF, args);
        } catch (ScriptError e) {
            fatal(Interp.describe(e));
        } catch (JSThrow e) {
            soft(Interp.describe(e));
        } catch (StackOverflowError e) {
            soft("Слишком глубокая рекурсия");
        } catch (RuntimeException e) {
            soft("Внутренняя ошибка: " + e);
        }
        return JS.UNDEF;
    }

    public void emit(String event, Object... args) {
        List<JSFunction> l = handlers.get(event);
        if (l == null) return;
        boolean hud = event.equals("hud");
        for (JSFunction f : new ArrayList<>(l)) call(f, hud ? hudSteps() : eventSteps(), hud ? hudMs() : eventMs(), args);
    }

    /** Ошибка выполнения: показываем в чате не чаще раза в 5 секунд, после 25 ошибок выключаем модуль. */
    private void soft(String msg) {
        addLog("[ошибка] " + msg);
        errorCount++;
        long now = System.currentTimeMillis();
        Long last = errorShown.get(msg);
        if (last == null || now - last > 5000) {
            errorShown.put(msg, now);
            ScriptManager.print("§c[" + file + "] §7" + msg);
        }
        if (errorCount >= 25) fatal("Слишком много ошибок подряд (последняя: " + msg + ")");
    }

    /** Фатальная ошибка (лимит, разбор): модуль выключается до перезагрузки файла. */
    public void fatal(String msg) {
        addLog("[СТОП] " + msg);
        error = msg;
        ScriptManager.print("§c[" + file + "] §7остановлен: " + msg);
        if (module != null && module.isEnabled()) module.setEnabled(false);
    }

    public void saveStorageIfDirty() {
        if (!storageDirty || storage == null) return;
        storageDirty = false;
        ScriptManager.writeStorage(file, in.toJson(storage));
    }

    /** Вызывает обработчики с заранее подготовленными аргументами (для hud — свой бюджет). */
    public void emitWith(String event, Object... args) { emit(event, args); }

    public static String noticeName(String f) { return f.endsWith(".js") ? f.substring(0, f.length() - 3) : f; }
}
