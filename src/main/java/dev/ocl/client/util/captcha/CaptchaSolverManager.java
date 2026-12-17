package dev.ocl.client.util.captcha;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Локальный Flask-YOLO решатель капчи.
 * При включении достаёт solver.py и best.pt в config/oclclient/captcha,
 * сам находит Python (или создаёт venv и ставит ultralytics/flask/pillow),
 * поднимает сервер на свободном localhost-порту и решает картинки через POST /solve.
 */
public final class CaptchaSolverManager {
    public enum State { STOPPED, PREPARING, STARTING, READY, ERROR }

    public interface Listener {
        void onState(State state, String message);
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    private final Path dir;
    private volatile State state = State.STOPPED;
    private volatile String message = "";
    private volatile String detail = "";
    private volatile int port;
    private volatile Process process;
    private volatile Process setupProcess;
    private volatile Thread worker;
    private volatile int generation;
    private volatile boolean stopRequested;
    private volatile Listener listener;

    public CaptchaSolverManager() {
        this.dir = FabricLoader.getInstance().getConfigDir().resolve("oclclient").resolve("captcha");
    }

    public Path dir() { return dir; }

    public State state() { return state; }

    public String message() { return message; }

    public String detail() { return detail; }

    public void setListener(Listener l) {
        this.listener = l;
    }

    private void notifyState(State s, String msg) {
        this.state = s;
        this.message = msg == null ? "" : msg;
        Listener l = listener;
        if (l != null) {
            try { l.onState(s, this.message); } catch (Throwable ignored) {}
        }
    }

    /** Запущен ли сервер и отвечает ли он. */
    public boolean isReady() {
        Process p = process;
        if (state == State.READY && (p == null || !p.isAlive() || port <= 0)) {
            process = null;
            port = 0;
            detail = "процесс решателя завершился";
            notifyState(State.ERROR, "Решатель неожиданно остановился");
            return false;
        }
        return state == State.READY && p != null && p.isAlive() && port > 0;
    }

    public synchronized void start(String customPython) {
        if (state == State.PREPARING || state == State.STARTING || state == State.READY) return;
        stopRequested = false;
        int gen = ++generation;
        String custom = customPython == null ? "" : customPython.trim();
        notifyState(State.PREPARING, "Подготовка решателя…");
        Thread t = new Thread(() -> run(gen, custom), "OCL-CaptchaSolver");
        t.setDaemon(true);
        worker = t;
        t.start();
    }

    public void restart(String customPython) {
        stop();
        start(customPython);
    }

    public synchronized void stop() {
        stopRequested = true;
        generation++;
        Process sp = setupProcess;
        setupProcess = null;
        destroy(sp);
        Process p = process;
        process = null;
        destroy(p);
        port = 0;
        worker = null;
        notifyState(State.STOPPED, "Решатель остановлен");
    }

    private boolean cancelled(int gen) {
        return stopRequested || generation != gen;
    }

    // ------------------------------------------------------------------ подготовка

    private void run(int gen, String customPython) {
        try {
            notifyState(State.PREPARING, "Подготовка файлов решателя…");
            extractResources();

            String python = findPythonWithDeps(gen, customPython);
            if (cancelled(gen)) return;
            if (python == null) {
                String base = findBasePython(gen, customPython);
                if (cancelled(gen)) return;
                if (base == null) {
                    fail(gen, "Python 3.8+ не найден (установи Python и включи модуль заново)");
                    return;
                }
                Path venvDir = dir.resolve("venv");
                Path venvPy = venvPython();
                if (!Files.isRegularFile(venvPy)) {
                    notifyState(State.PREPARING, "Создание окружения Python…");
                    appendLogHeader(installLog(), "venv", base);
                    int code = runLogged(splitCmd(base, "-m", "venv", venvDir.toString()), installLog(), 300, gen);
                    if (cancelled(gen)) return;
                    if (code != 0 || !Files.isRegularFile(venvPy)) {
                        fail(gen, "Не удалось создать venv (код " + code + ", см. install.log)");
                        return;
                    }
                }
                notifyState(State.PREPARING, "Установка зависимостей (первый запуск, ~200 МБ)…");
                appendLogHeader(installLog(), "pip install", venvPy.toString());
                int code = runLogged(List.of(
                        venvPy.toString(), "-m", "pip", "install",
                        "--disable-pip-version-check", "--retries", "5", "--timeout", "60",
                        "ultralytics", "flask", "pillow"), installLog(), 1200, gen);
                if (cancelled(gen)) return;
                if (code != 0) {
                    fail(gen, "Не удалось установить зависимости (код " + code + ", см. install.log)");
                    return;
                }
                if (!checkImports(List.of(venvPy.toString()), gen)) {
                    if (cancelled(gen)) return;
                    fail(gen, "Зависимости установлены, но не импортируются (см. install.log)");
                    return;
                }
                python = venvPy.toString();
            }
            if (cancelled(gen)) return;

            notifyState(State.STARTING, "Запуск решателя (загрузка модели)…");
            int p = pickPort();
            appendLogHeader(serverLog(), "server", python);
            ProcessBuilder pb = new ProcessBuilder(
                    splitCmd(python, "-u", "solver.py", "--port", String.valueOf(p)));
            pb.directory(dir.toFile());
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(serverLog().toFile()));
            Process proc = pb.start();
            process = proc;
            port = p;
            if (!waitReady(proc, p, gen, 180_000L)) {
                if (cancelled(gen)) return;
                if (proc.isAlive()) {
                    fail(gen, "Решатель не ответил за 180 с (см. server.log)");
                } else {
                    fail(gen, "Решатель завершился при запуске (код " + proc.exitValue() + ", см. server.log)");
                }
                return;
            }
            if (cancelled(gen)) {
                destroy(proc);
                return;
            }
            detail = "";
            notifyState(State.READY, "Решатель готов (порт " + p + ")");
        } catch (Throwable t) {
            if (!cancelled(gen)) {
                String msg = t.getMessage() == null ? t.toString() : t.getMessage();
                fail(gen, "Ошибка запуска решателя: " + msg);
            }
        }
    }

    private void fail(int gen, String msg) {
        if (cancelled(gen)) return;
        Process p = process;
        process = null;
        port = 0;
        destroy(p);
        detail = msg + logTail();
        notifyState(State.ERROR, msg);
    }

    private String logTail() {
        try {
            String tail = tail(serverLog(), 700);
            if (tail.isBlank()) tail = tail(installLog(), 700);
            return tail.isBlank() ? "" : "\n" + tail;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void extractResources() throws IOException {
        Files.createDirectories(dir);
        copyResource("/assets/oclclient/captcha/solver.py", dir.resolve("solver.py"), true);
        copyResource("/assets/oclclient/captcha/best.pt", dir.resolve("best.pt"), false);
    }

    private void copyResource(String resource, Path dest, boolean always) throws IOException {
        URL url = CaptchaSolverManager.class.getResource(resource);
        if (url == null) throw new IOException("в jar нет ресурса " + resource);
        long expected = -1;
        try { expected = url.openConnection().getContentLengthLong(); } catch (Throwable ignored) {}
        if (!always && Files.isRegularFile(dest) && expected > 0 && Files.size(dest) == expected) return;
        if (!always && Files.isRegularFile(dest) && expected <= 0 && Files.size(dest) > 1024) return;
        Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
        try (InputStream in = url.openStream(); OutputStream out = Files.newOutputStream(tmp)) {
            in.transferTo(out);
        }
        try {
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private Path installLog() { return dir.resolve("install.log"); }
    private Path serverLog() { return dir.resolve("server.log"); }

    private Path venvPython() {
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return win ? dir.resolve("venv").resolve("Scripts").resolve("python.exe")
                : dir.resolve("venv").resolve("bin").resolve("python");
    }

    private List<List<String>> candidates(String custom) {
        List<List<String>> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        java.util.function.Consumer<List<String>> add = cmd -> {
            if (cmd == null || cmd.isEmpty()) return;
            String key = String.join("\u0000", cmd);
            if (seen.add(key)) out.add(cmd);
        };
        if (custom != null && !custom.isBlank()) {
            String c = custom.trim();
            if ((c.startsWith("\"") && c.endsWith("\"")) || (c.startsWith("'") && c.endsWith("'"))) {
                c = c.substring(1, c.length() - 1);
            }
            add.accept(List.of(c));
        }
        String env = System.getenv("OCL_CAPTCHA_PYTHON");
        if (env != null && !env.isBlank()) add.accept(List.of(env.trim()));
        Path vp = venvPython();
        if (Files.isRegularFile(vp)) add.accept(List.of(vp.toString()));
        add.accept(List.of("python"));
        add.accept(List.of("python3"));
        add.accept(List.of("py", "-3"));
        for (String path : knownPythons()) add.accept(List.of(path));
        return out;
    }

    private static List<String> knownPythons() {
        List<String> out = new ArrayList<>();
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        if (!win) {
            out.add("/usr/bin/python3");
            out.add("/usr/local/bin/python3");
            return out;
        }
        String local = System.getenv("LOCALAPPDATA");
        String home = System.getProperty("user.home");
        List<Path> parents = new ArrayList<>();
        if (local != null) {
            parents.add(Path.of(local, "Programs", "Python"));
            parents.add(Path.of(local, "Python"));
        }
        if (home != null) {
            parents.add(Path.of(home, "miniconda3"));
            parents.add(Path.of(home, "anaconda3"));
        }
        for (Path parent : parents) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(parent)) {
                for (Path child : ds) {
                    Path exe = Files.isDirectory(child) ? child.resolve("python.exe") : child;
                    if (Files.isRegularFile(exe) && !out.contains(exe.toString())) out.add(exe.toString());
                }
            } catch (Throwable ignored) {}
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(Path.of("C:\\"), "Python*")) {
            for (Path child : ds) {
                Path exe = child.resolve("python.exe");
                if (Files.isRegularFile(exe) && !out.contains(exe.toString())) out.add(exe.toString());
            }
        } catch (Throwable ignored) {}
        // свежие версии — первыми
        out.sort(java.util.Comparator.reverseOrder());
        return out;
    }

    private String findPythonWithDeps(int gen, String custom) {
        for (List<String> cmd : candidates(custom)) {
            if (cancelled(gen)) return null;
            if (!isPython3(cmd)) continue;
            if (checkImports(cmd, gen)) return cmd.size() == 1 ? cmd.get(0) : String.join(" ", cmd);
        }
        return null;
    }

    private String findBasePython(int gen, String custom) {
        for (List<String> cmd : candidates(custom)) {
            if (cancelled(gen)) return null;
            if (isPython3(cmd)) {
                if (cmd.size() == 1) return cmd.get(0);
                // py -3: для venv нужен именно исполняемый файл после -c
                String exe = resolvePythonExe(cmd);
                return exe != null ? exe : String.join(" ", cmd);
            }
        }
        return null;
    }

    private String resolvePythonExe(List<String> cmd) {
        try {
            List<String> q = new ArrayList<>(cmd);
            q.add("-c");
            q.add("import sys; print(sys.executable)");
            String out = runCapture(q, 10_000L).trim();
            int nl = out.lastIndexOf('\n');
            if (nl >= 0) out = out.substring(nl + 1).trim();
            return Files.isRegularFile(Path.of(out)) ? out : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean isPython3(List<String> cmd) {
        try {
            List<String> q = new ArrayList<>(cmd);
            q.add("-c");
            q.add("import sys; sys.exit(0 if sys.version_info >= (3, 8) else 2)");
            Integer code = runExitCode(q, 10_000L);
            return code != null && code == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean checkImports(List<String> cmd, int gen) {
        if (cancelled(gen)) return false;
        try {
            List<String> q = new ArrayList<>(cmd);
            q.add("-c");
            q.add("import flask, ultralytics, PIL");
            Integer code = runExitCode(q, 40_000L);
            return code != null && code == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private static List<String> splitCmd(String python, String... args) {
        List<String> cmd = new ArrayList<>();
        // python может быть "py -3" (два токена), путь с пробелами приходит одной строкой
        if (python != null && python.startsWith("py ")) {
            for (String s : python.split("\\s+")) if (!s.isBlank()) cmd.add(s);
        } else {
            cmd.add(python);
        }
        for (String a : args) cmd.add(a);
        return cmd;
    }

    private Integer runExitCode(List<String> cmd, long timeoutMs) {
        Process p = null;
        try {
            p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                destroy(p);
                return null;
            }
            return p.exitValue();
        } catch (Throwable t) {
            if (p != null) destroy(p);
            return null;
        }
    }

    private String runCapture(List<String> cmd, long timeoutMs) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out;
        try (InputStream in = p.getInputStream()) {
            out = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            destroy(p);
            throw new IOException("timeout");
        }
        return p.exitValue() == 0 ? out : "";
    }

    private int runLogged(List<String> cmd, Path log, long timeoutSec, int gen) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(dir.toFile());
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
        Process p = pb.start();
        setupProcess = p;
        try {
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                destroy(p);
                throw new IOException("команда не завершилась за " + timeoutSec + " с");
            }
            return p.exitValue();
        } finally {
            if (setupProcess == p) setupProcess = null;
            if (cancelled(gen)) destroy(p);
        }
    }

    private void appendLogHeader(Path log, String title, String cmd) {
        try {
            Files.createDirectories(dir);
            Files.writeString(log, "\n=== " + LocalDateTime.now() + " [" + title + "] " + cmd + "\n",
                    StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {}
    }

    private static String tail(Path log, int maxChars) {
        try {
            if (!Files.isRegularFile(log)) return "";
            byte[] all = Files.readAllBytes(log);
            int len = Math.min(all.length, Math.max(0, maxChars));
            String s = new String(all, all.length - len, len, StandardCharsets.UTF_8).trim();
            return s;
        } catch (Throwable t) {
            return "";
        }
    }

    private static int pickPort() throws IOException {
        try (ServerSocket s = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return s.getLocalPort();
        }
    }

    private boolean waitReady(Process proc, int p, int gen, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (cancelled(gen)) return false;
            if (!proc.isAlive()) return false;
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + p + "/health"))
                        .timeout(Duration.ofSeconds(2)).GET().build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) return true;
            } catch (Exception ignored) {}
            Thread.sleep(250L);
        }
        return false;
    }

    private static void destroy(Process p) {
        if (p == null) return;
        try { p.toHandle().descendants().forEach(ProcessHandle::destroy); } catch (Throwable ignored) {}
        p.destroy();
        try {
            if (!p.waitFor(1500, TimeUnit.MILLISECONDS)) {
                try { p.toHandle().descendants().forEach(ProcessHandle::destroyForcibly); } catch (Throwable ignored) {}
                p.destroyForcibly();
                p.waitFor(1000, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            p.destroyForcibly();
        }
    }

    // ------------------------------------------------------------------ запрос

    /** Отправляет PNG в /solve (блокирующий вызов — вызывать из фонового потока). */
    public String solve(byte[] png) throws Exception {
        if (!isReady()) throw new IOException("решатель не запущен");
        int p = port;
        String boundary = "----OCL" + System.nanoTime();
        ByteArrayOutputStream body = new ByteArrayOutputStream(png.length + 256);
        body.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII));
        body.write("Content-Disposition: form-data; name=\"file\"; filename=\"captcha.png\"\r\n".getBytes(StandardCharsets.US_ASCII));
        body.write("Content-Type: image/png\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        body.write(png);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));

        HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + p + "/solve"))
                .timeout(Duration.ofSeconds(40))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new IOException("HTTP " + resp.statusCode() + ": " + clip(resp.body()));
        }
        JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
        if (obj.has("error") && !obj.get("error").isJsonNull()) {
            throw new IOException(obj.get("error").getAsString());
        }
        if (!obj.has("result") || obj.get("result").isJsonNull()) return "";
        return obj.get("result").getAsString().trim();
    }

    private static String clip(String s) {
        if (s == null) return "";
        s = s.strip();
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }
}
