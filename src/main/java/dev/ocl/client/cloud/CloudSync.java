package dev.ocl.client.cloud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.ocl.client.account.AccountManager;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.Toasts;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Облачное сохранение данных OCL-Client в приватный репозиторий GitHub.
 *
 * Выбранные файлы упаковываются в zip-архивы до 80 МБ; каждый архив режется
 * на части по 24 МБ (лимит GitHub API на один blob-запрос) и загружается в
 * OCL-Clients/parts/ через Git Data API, затем одним коммитом обновляется
 * ветка. Манифест OCL-Clients/manifest.json хранит список архивов и частей.
 * Внутри архивов папки resourcepacks/, config/, shaderpacks/, servers/,
 * saves/, accounts/. Токен и настройки лежат локально в
 * config/oclclient/cloud.json и в облако не попадают.
 */
public final class CloudSync {
    public static final String REPO_FOLDER = "OCL-Clients";
    public static final String ARCHIVE_NAME = "backup.zip";
    public static final String MANIFEST_NAME = "manifest.json";
    private static final String PARTS_FOLDER = "parts";
    private static final String FILE = "cloud.json";
    private static final long MAX_FILE_BYTES = 95L * 1024 * 1024;
    private static final long MAX_ARCHIVE_BYTES = 80L * 1024 * 1024;
    private static final long ARCHIVE_MARGIN = 64L * 1024;
    // GitHub Git Data API отклоняет createBlob с телом больше ~40 МБ,
    // поэтому часть 24 МБ (base64 ~32 МБ) гарантированно проходит.
    private static final long CHUNK_BYTES = 24L * 1024 * 1024;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public enum Scope {
        RESOURCEPACKS("Ресурспаки", "resourcepacks"),
        CONFIGS("Конфиги", "config"),
        SHADERPACKS("Шейдеры", "shaderpacks"),
        SERVERS("Сервера", "servers"),
        WORLDS("Одиночные миры", "saves"),
        ACCOUNTS("Аккаунты", "accounts");

        private final String title;
        private final String folder;

        Scope(String title, String folder) {
            this.title = title;
            this.folder = folder;
        }

        public String title() { return title; }
        public String folder() { return folder; }
    }

    public static final class State {
        public String repo = "";
        public String branch = "";
        public String token = "";
        public boolean scopeResourcepacks = true;
        public boolean scopeConfigs = true;
        public boolean scopeShaderpacks = true;
        public boolean scopeServers = true;
        public boolean scopeWorlds = true;
        public boolean scopeAccounts = true;
    }

    public static final class Progress {
        private volatile boolean running;
        private volatile String action = "";
        private volatile String phase = "";
        private volatile String detail = "";
        private volatile int done;
        private volatile int total;
        private volatile boolean hasResult;
        private volatile boolean resultOk;
        private volatile String result = "";

        public boolean running() { return running; }
        public String action() { return action; }
        public String phase() { return phase; }
        public String detail() { return detail; }
        public int done() { return done; }
        public int total() { return total; }
        public boolean hasResult() { return hasResult; }
        public boolean resultOk() { return resultOk; }
        public String result() { return result; }
    }

    private enum Job { CHECK, UPLOAD, DOWNLOAD }

    private record Result(String message, boolean reloadAccounts) {}
    private record LocalFile(Path abs, String zipPath) {}
    private record Target(Path path, boolean accounts) {}
    private record ExtractResult(int files, boolean accounts) {}

    private static final class Manifest {
        int version = 2;
        String created;
        int files;
        long totalBytes;
        List<ManifestArchive> archives = new ArrayList<>();
    }

    private static final class ManifestArchive {
        String name;
        long size;
        String sha256;
        List<ManifestChunk> chunks = new ArrayList<>();
    }

    private static final class ManifestChunk {
        String path;
        long size;
        String sha256;
        String blobSha;
        transient Path local;
    }

    private static volatile State state;
    private static final Progress PROGRESS = new Progress();

    private CloudSync() {}

    // ---------------------------------------------------------------- настройки

    private static synchronized State st() {
        if (state == null) {
            State s = DataStore.load(FILE, State.class, new State());
            if (s == null) s = new State();
            if (s.repo == null) s.repo = "";
            if (s.branch == null) s.branch = "";
            if (s.token == null) s.token = "";
            state = s;
        }
        return state;
    }

    private static void save() {
        DataStore.save(FILE, st());
    }

    public static synchronized String repo() { return st().repo; }
    public static synchronized String branch() { return st().branch; }
    public static synchronized String token() { return st().token; }

    public static synchronized void setConnection(String repo, String branch, String token) {
        State s = st();
        String nr = GitHubClient.normalizeRepo(repo);
        String nb = branch == null ? "" : branch.trim();
        String nt = token == null ? "" : token.trim();
        if (nr.equals(s.repo) && nb.equals(s.branch) && nt.equals(s.token)) return;
        s.repo = nr;
        s.branch = nb;
        s.token = nt;
        save();
    }

    public static synchronized boolean scopeEnabled(Scope sc) {
        return flag(st(), sc);
    }

    public static synchronized void setScope(Scope sc, boolean on) {
        State s = st();
        if (flag(s, sc) == on) return;
        setFlag(s, sc, on);
        save();
    }

    private static boolean flag(State s, Scope sc) {
        return switch (sc) {
            case RESOURCEPACKS -> s.scopeResourcepacks;
            case CONFIGS -> s.scopeConfigs;
            case SHADERPACKS -> s.scopeShaderpacks;
            case SERVERS -> s.scopeServers;
            case WORLDS -> s.scopeWorlds;
            case ACCOUNTS -> s.scopeAccounts;
        };
    }

    private static void setFlag(State s, Scope sc, boolean on) {
        switch (sc) {
            case RESOURCEPACKS -> s.scopeResourcepacks = on;
            case CONFIGS -> s.scopeConfigs = on;
            case SHADERPACKS -> s.scopeShaderpacks = on;
            case SERVERS -> s.scopeServers = on;
            case WORLDS -> s.scopeWorlds = on;
            case ACCOUNTS -> s.scopeAccounts = on;
        }
    }

    private static State copy(State s) {
        State c = new State();
        c.repo = s.repo;
        c.branch = s.branch;
        c.token = s.token;
        c.scopeResourcepacks = s.scopeResourcepacks;
        c.scopeConfigs = s.scopeConfigs;
        c.scopeShaderpacks = s.scopeShaderpacks;
        c.scopeServers = s.scopeServers;
        c.scopeWorlds = s.scopeWorlds;
        c.scopeAccounts = s.scopeAccounts;
        return c;
    }

    // ---------------------------------------------------------------- запуск задач

    public static Progress progress() { return PROGRESS; }

    public static boolean isRunning() { return PROGRESS.running; }

    public static boolean startCheck() { return start(Job.CHECK, "Проверка подключения"); }

    public static boolean startUpload() { return start(Job.UPLOAD, "Сохранение в облако"); }

    public static boolean startDownload() { return start(Job.DOWNLOAD, "Загрузка из облака"); }

    private static boolean start(Job job, String action) {
        State snap;
        synchronized (CloudSync.class) {
            if (PROGRESS.running) return false;
            snap = copy(st());
            PROGRESS.running = true;
            PROGRESS.action = action;
            PROGRESS.phase = "Подготовка...";
            PROGRESS.detail = "";
            PROGRESS.done = 0;
            PROGRESS.total = 0;
            PROGRESS.hasResult = false;
            PROGRESS.result = "";
            PROGRESS.resultOk = false;
        }
        Thread t = new Thread(() -> run(job, snap), "OCL-Cloud-Sync");
        t.setDaemon(true);
        t.start();
        return true;
    }

    private static void run(Job job, State s) {
        try {
            String err = configError(s);
            if (err != null) throw new IOException(err);
            Result res = switch (job) {
                case CHECK -> check(s);
                case UPLOAD -> upload(s);
                case DOWNLOAD -> download(s);
            };
            finish(true, res.message, res.reloadAccounts);
        } catch (Throwable t) {
            finish(false, errorMessage(t), false);
        }
    }

    private static String errorMessage(Throwable t) {
        if (t instanceof HttpTimeoutException) return "GitHub не ответил вовремя — проверь интернет и повтори";
        if (t instanceof ConnectException) return "Не удалось подключиться к GitHub — проверь интернет";
        if (t instanceof UnknownHostException) return "Не найден api.github.com — проверь интернет";
        String msg = t.getMessage();
        if (msg == null || msg.isBlank()) msg = "непредвиденная ошибка (" + t.getClass().getSimpleName() + ")";
        if (t instanceof IOException || t instanceof IllegalArgumentException) return msg;
        return "Ошибка: " + msg;
    }

    private static String configError(State s) {
        if (s.repo.trim().isEmpty()) return "Укажи репозиторий GitHub в виде owner/name";
        try {
            GitHubClient.parseRepo(s.repo);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        if (s.token.trim().isEmpty()) return "Укажи токен GitHub (Contents: Read and write)";
        return null;
    }

    private static void phase(String p) {
        PROGRESS.phase = p == null ? "" : p;
    }

    private static void finish(boolean ok, String msg, boolean reloadAccounts) {
        PROGRESS.done = Math.max(PROGRESS.done, ok ? PROGRESS.total : 0);
        PROGRESS.phase = ok ? "Готово" : "Ошибка";
        PROGRESS.detail = "";
        PROGRESS.hasResult = true;
        PROGRESS.resultOk = ok;
        PROGRESS.result = msg == null ? "" : msg;
        PROGRESS.running = false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            try {
                mc.execute(() -> {
                    if (reloadAccounts) AccountManager.reload();
                    String toast = msg == null ? "" : msg;
                    if (toast.length() > 72) toast = toast.substring(0, 71) + "…";
                    Toasts.push(toast);
                });
            } catch (Throwable ignored) {}
        }
    }

    // ---------------------------------------------------------------- проверка

    private static Result check(State s) throws IOException {
        GitHubClient gh = new GitHubClient(s.repo, s.token);
        phase("Проверка репозитория...");
        GitHubClient.RepoInfo info = gh.repoInfo();
        String branch = targetBranch(s.branch, info);
        if (!info.canPush()) {
            throw new IOException("Нет прав на запись: нужен токен с Contents: Read and write");
        }
        phase("Проверка ветки...");
        String head = gh.branchHeadOrNull(branch);
        String b = head != null
                ? "ветка " + branch + " на месте"
                : "ветка " + branch + " появится при сохранении";
        return new Result("Подключено: " + info.owner() + "/" + info.name() + " · " + b, false);
    }

    private static String targetBranch(String input, GitHubClient.RepoInfo info) throws IOException {
        String b = input == null ? "" : input.trim();
        if (b.isEmpty()) b = info.defaultBranch();
        if (b == null || b.isEmpty()) b = "main";
        if (b.length() > 200 || b.startsWith("/") || b.endsWith("/") || b.contains("//") || b.contains("..")) {
            throw new IOException("Некорректное имя ветки");
        }
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (c <= 32 || c == 127 || c == '~' || c == '^' || c == ':' || c == '?'
                    || c == '*' || c == '[' || c == '\\') {
                throw new IOException("Некорректное имя ветки");
            }
        }
        return b;
    }

    // ---------------------------------------------------------------- пути

    private static Path gameDir() { return FabricLoader.getInstance().getGameDir(); }
    private static Path configDir() { return FabricLoader.getInstance().getConfigDir(); }

    private static boolean isSingleFile(Scope sc) {
        return sc == Scope.SERVERS || sc == Scope.ACCOUNTS;
    }

    private static Path localRoot(Scope sc) {
        return switch (sc) {
            case RESOURCEPACKS -> gameDir().resolve("resourcepacks");
            case CONFIGS -> configDir();
            case SHADERPACKS -> gameDir().resolve("shaderpacks");
            case SERVERS -> gameDir().resolve("servers.dat");
            case WORLDS -> gameDir().resolve("saves");
            case ACCOUNTS -> configDir().resolve("oclclient").resolve("accounts.json");
        };
    }

    private static boolean excludedName(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        return low.equals("session.lock") || low.endsWith(".ocl-tmp") || low.equals(".ds_store") || low.equals("thumbs.db");
    }

    private static boolean excludedConfigLocal(String rel) {
        String low = rel.toLowerCase(Locale.ROOT);
        return low.equals("oclclient/cloud.json") || low.equals("oclclient/accounts.json");
    }

    private static String mb(long bytes) {
        return String.format(Locale.ROOT, "%.2f", bytes / (1024.0 * 1024.0));
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MessageDigest sha1Digest() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String fileSha256(Path file) throws IOException {
        MessageDigest md = sha256Digest();
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = Files.newInputStream(file)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(md.digest());
    }

    /** Git blob SHA-1: sha1("blob " + len + "\0" + data). */
    private static String gitBlobSha(Path file) throws IOException {
        MessageDigest md = sha1Digest();
        long len = Files.size(file);
        md.update(("blob " + len + "\0").getBytes(StandardCharsets.US_ASCII));
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = Files.newInputStream(file)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(md.digest());
    }

    private static String gitBlobSha(byte[] data) {
        MessageDigest md = sha1Digest();
        md.update(("blob " + data.length + "\0").getBytes(StandardCharsets.US_ASCII));
        md.update(data);
        return HexFormat.of().formatHex(md.digest());
    }

    // ---------------------------------------------------------------- сохранение

    private static Result upload(State s) throws IOException {
        GitHubClient gh = new GitHubClient(s.repo, s.token);
        phase("Проверка репозитория...");
        GitHubClient.RepoInfo info = gh.repoInfo();
        if (!info.canPush()) {
            throw new IOException("Нет прав на запись: нужен токен с Contents: Read and write");
        }
        String branch = targetBranch(s.branch, info);
        phase("Проверка ветки...");
        String head = gh.ensureBranchForUpload(branch, info);

        phase("Сбор файлов...");
        List<String> skippedZip = new ArrayList<>();
        List<LocalFile> files = collectLocal(s, skippedZip);
        if (files.isEmpty()) {
            throw new IOException("Нечего сохранять: выбранные папки пусты");
        }
        int preSkipped = skippedZip.size();

        PROGRESS.total = files.size();
        PROGRESS.done = 0;
        Path tmpDir = Files.createTempDirectory("ocl-cloud-");
        try {
            phase("Упаковка в архив...");
            List<Path> archiveFiles = buildArchives(files, tmpDir, skippedZip);
            if (archiveFiles.isEmpty()) {
                throw new IOException("Не удалось упаковать файлы: все файлы слишком большие для архива 80 МБ");
            }
            int packedFiles = files.size() - (skippedZip.size() - preSkipped);

            phase("Подготовка частей архива...");
            Manifest mf = new Manifest();
            mf.created = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            mf.files = packedFiles;
            for (int i = 0; i < archiveFiles.size(); i++) {
                String archiveName = String.format(Locale.ROOT, "backup-%03d.zip", i + 1);
                ManifestArchive ma = splitArchive(archiveFiles.get(i), archiveName, tmpDir);
                mf.archives.add(ma);
                mf.totalBytes += ma.size;
                try { Files.deleteIfExists(archiveFiles.get(i)); } catch (IOException ignored) {}
            }

            phase("Проверка файлов в облаке...");
            String treeSha = gh.commitTreeSha(head);
            Map<String, String> remote = gh.listFolderBlobs(head, REPO_FOLDER + "/");
            Map<String, String> entries = new LinkedHashMap<>();

            List<ManifestChunk> allChunks = new ArrayList<>();
            for (ManifestArchive ma : mf.archives) allChunks.addAll(ma.chunks);
            PROGRESS.total = allChunks.size();
            PROGRESS.done = 0;
            int reusedChunks = 0;
            for (int i = 0; i < allChunks.size(); i++) {
                ManifestChunk mc = allChunks.get(i);
                String gitSha = gitBlobSha(mc.local);
                if (gitSha.equals(remote.get(mc.path))) {
                    mc.blobSha = gitSha;
                    reusedChunks++;
                } else {
                    phase("Отправка части " + (i + 1) + "/" + allChunks.size() + " в GitHub...");
                    mc.blobSha = gh.createBlob(mc.local);
                }
                entries.put(mc.path, mc.blobSha);
                synchronized (PROGRESS) {
                    PROGRESS.done = i + 1;
                    PROGRESS.detail = mc.path;
                }
            }

            phase("Создание манифеста...");
            byte[] manifestBytes = GSON.toJson(mf).getBytes(StandardCharsets.UTF_8);
            String manifestPath = REPO_FOLDER + "/" + MANIFEST_NAME;
            String manifestGitSha = gitBlobSha(manifestBytes);
            String manifestBlobSha = manifestGitSha.equals(remote.get(manifestPath))
                    ? manifestGitSha
                    : gh.createBlob(manifestBytes);
            entries.put(manifestPath, manifestBlobSha);

            List<String> deletions = new ArrayList<>();
            for (String p : remote.keySet()) {
                if (!entries.containsKey(p)) deletions.add(p);
            }

            phase("Создание коммита...");
            String newTree = gh.createTree(treeSha, entries, deletions);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            String message = "OCL cloud: сохранение " + stamp + " · файлов " + packedFiles
                    + ", архивов " + mf.archives.size() + " (" + mb(mf.totalBytes) + " МБ)";
            String commitSha = gh.createCommit(message, newTree, head);
            gh.updateRef(branch, commitSha);

            StringBuilder msg = new StringBuilder("Сохранено в облако: файлов ").append(packedFiles)
                    .append(", архивов ").append(mf.archives.size())
                    .append(" (").append(mb(mf.totalBytes)).append(" МБ) в ")
                    .append(REPO_FOLDER).append("/ · ветка ").append(branch);
            if (reusedChunks > 0) msg.append(" · частей без изменений: ").append(reusedChunks);
            if (!skippedZip.isEmpty()) {
                msg.append(". Пропущены большие файлы (").append(skippedZip.size()).append("): ");
                int show = Math.min(3, skippedZip.size());
                for (int i = 0; i < show; i++) {
                    if (i > 0) msg.append(", ");
                    String p = skippedZip.get(i);
                    int slash = p.lastIndexOf('/');
                    msg.append(slash >= 0 ? p.substring(slash + 1) : p);
                }
                if (skippedZip.size() > show) msg.append(" и ещё ").append(skippedZip.size() - show);
            }
            return new Result(msg.toString(), false);
        } finally {
            deleteTree(tmpDir);
        }
    }

    private static List<Path> buildArchives(List<LocalFile> files, Path tmpDir, List<String> skippedZip) throws IOException {
        List<Path> archives = new ArrayList<>();
        byte[] buf = new byte[64 * 1024];
        int archiveIdx = 0;
        ZipOutputStream zos = null;
        long estimate = 0;
        boolean hasEntries = false;
        try {
            for (LocalFile f : files) {
                long size;
                try {
                    size = Files.size(f.abs);
                } catch (IOException e) {
                    throw new IOException("Не удалось прочитать файл " + f.zipPath + ": " + e.getMessage());
                }
                // Консервативная оценка: deflate может чуть увеличить несжимаемые данные + заголовки zip.
                long est = size + size / 64 + 4096;
                if (est > MAX_ARCHIVE_BYTES - ARCHIVE_MARGIN) {
                    skippedZip.add(f.zipPath);
                    synchronized (PROGRESS) {
                        PROGRESS.done++;
                        PROGRESS.detail = f.zipPath;
                    }
                    continue;
                }
                if (zos != null && hasEntries && estimate + est > MAX_ARCHIVE_BYTES - ARCHIVE_MARGIN) {
                    zos.close();
                    zos = null;
                }
                if (zos == null) {
                    archiveIdx++;
                    Path p = tmpDir.resolve(String.format(Locale.ROOT, "backup-%03d.zip", archiveIdx));
                    archives.add(p);
                    zos = new ZipOutputStream(
                            new BufferedOutputStream(Files.newOutputStream(p), 64 * 1024), StandardCharsets.UTF_8);
                    estimate = 0;
                    hasEntries = false;
                }
                ZipEntry entry = new ZipEntry(f.zipPath);
                entry.setTime(315532800000L);
                zos.putNextEntry(entry);
                try (InputStream in = Files.newInputStream(f.abs)) {
                    int n;
                    while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
                } catch (IOException e) {
                    throw new IOException("Не удалось прочитать " + f.zipPath + ": " + e.getMessage());
                }
                zos.closeEntry();
                estimate += est;
                hasEntries = true;
                synchronized (PROGRESS) {
                    PROGRESS.done++;
                    PROGRESS.detail = f.zipPath;
                }
            }
        } finally {
            if (zos != null) {
                try { zos.close(); } catch (IOException ignored) {}
            }
        }
        for (Path p : archives) {
            if (Files.size(p) > MAX_ARCHIVE_BYTES) {
                throw new IOException("Не удалось упаковать архив в лимит 80 МБ — попробуй отключить большие разделы");
            }
        }
        return archives;
    }

    private static ManifestArchive splitArchive(Path archiveFile, String archiveName, Path tmpDir) throws IOException {
        ManifestArchive ma = new ManifestArchive();
        ma.name = archiveName;
        ma.size = Files.size(archiveFile);
        MessageDigest full = sha256Digest();
        String baseRepoPath = REPO_FOLDER + "/" + PARTS_FOLDER + "/" + archiveName;
        byte[] buf = new byte[64 * 1024];
        int part = 0;
        OutputStream cur = null;
        Path curFile = null;
        MessageDigest chunkDigest = null;
        long chunkSize = 0;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(archiveFile), 64 * 1024)) {
            while (true) {
                if (cur == null) {
                    part++;
                    curFile = tmpDir.resolve(archiveName + String.format(Locale.ROOT, ".part%03d", part));
                    cur = new BufferedOutputStream(Files.newOutputStream(curFile), 64 * 1024);
                    chunkDigest = sha256Digest();
                    chunkSize = 0;
                }
                int want = (int) Math.min(buf.length, CHUNK_BYTES - chunkSize);
                int r = in.read(buf, 0, want);
                if (r < 0) {
                    cur.close();
                    if (chunkSize > 0) {
                        ManifestChunk mc = new ManifestChunk();
                        mc.path = baseRepoPath + String.format(Locale.ROOT, ".part%03d", part);
                        mc.size = chunkSize;
                        mc.sha256 = HexFormat.of().formatHex(chunkDigest.digest());
                        mc.local = curFile;
                        ma.chunks.add(mc);
                    } else {
                        Files.deleteIfExists(curFile);
                    }
                    cur = null;
                    break;
                }
                if (r == 0) continue;
                cur.write(buf, 0, r);
                chunkDigest.update(buf, 0, r);
                full.update(buf, 0, r);
                chunkSize += r;
                if (chunkSize >= CHUNK_BYTES) {
                    cur.close();
                    cur = null;
                    ManifestChunk mc = new ManifestChunk();
                    mc.path = baseRepoPath + String.format(Locale.ROOT, ".part%03d", part);
                    mc.size = chunkSize;
                    mc.sha256 = HexFormat.of().formatHex(chunkDigest.digest());
                    mc.local = curFile;
                    ma.chunks.add(mc);
                }
            }
        } catch (IOException e) {
            if (cur != null) {
                try { cur.close(); } catch (IOException ignored) {}
            }
            throw e;
        }
        ma.sha256 = HexFormat.of().formatHex(full.digest());
        if (ma.chunks.isEmpty()) throw new IOException("Пустой архив");
        return ma;
    }

    private static List<LocalFile> collectLocal(State s, List<String> skippedZip) throws IOException {
        List<LocalFile> out = new ArrayList<>();
        for (Scope sc : Scope.values()) {
            if (!flag(s, sc)) continue;
            Path root = localRoot(sc);
            String base = sc.folder() + "/";
            if (isSingleFile(sc)) {
                if (!Files.isRegularFile(root)) continue;
                String name = root.getFileName().toString();
                if (excludedName(name)) continue;
                long size = Files.size(root);
                if (size > MAX_FILE_BYTES) {
                    skippedZip.add(base + name);
                    continue;
                }
                out.add(new LocalFile(root, base + name));
                continue;
            }
            if (!Files.isDirectory(root)) continue;
            List<Path> list;
            try (Stream<Path> stream = Files.walk(root)) {
                list = stream.filter(Files::isRegularFile).sorted().toList();
            } catch (java.io.UncheckedIOException e) {
                Throwable c = e.getCause();
                throw new IOException("Ошибка обхода папки " + root.getFileName() + ": "
                        + (c != null && c.getMessage() != null ? c.getMessage() : e.getMessage()));
            }
            for (Path f : list) {
                String rel = root.relativize(f).toString().replace('\\', '/');
                String name = f.getFileName().toString();
                if (excludedName(name)) continue;
                if (sc == Scope.CONFIGS && excludedConfigLocal(rel)) continue;
                long size;
                try {
                    size = Files.size(f);
                } catch (IOException e) {
                    throw new IOException("Не удалось прочитать файл " + base + rel);
                }
                if (size > MAX_FILE_BYTES) {
                    skippedZip.add(base + rel);
                    continue;
                }
                out.add(new LocalFile(f, base + rel));
            }
        }
        out.sort(Comparator.comparing(LocalFile::zipPath));
        return out;
    }

    // ---------------------------------------------------------------- загрузка

    private static Result download(State s) throws IOException {
        GitHubClient gh = new GitHubClient(s.repo, s.token);
        phase("Проверка репозитория...");
        GitHubClient.RepoInfo info = gh.repoInfo();
        String branch = targetBranch(s.branch, info);
        Path tmpDir = Files.createTempDirectory("ocl-cloud-dl-");
        try {
            phase("Скачивание манифеста...");
            Path manifestTmp = tmpDir.resolve("manifest.json");
            boolean hasManifest = gh.downloadContentToFile(branch, REPO_FOLDER + "/" + MANIFEST_NAME, manifestTmp);
            List<Path> archives = new ArrayList<>();
            if (!hasManifest) {
                // Совместимость со старым форматом: один OCL-Clients/backup.zip.
                phase("Скачивание архива...");
                Path legacy = tmpDir.resolve("legacy-backup.zip");
                if (!gh.downloadContentToFile(branch, REPO_FOLDER + "/" + ARCHIVE_NAME, legacy)) {
                    throw new IOException("В облаке нет сохранений в " + REPO_FOLDER + "/ (ветка " + branch
                            + ") — сначала сохрани в облако");
                }
                archives.add(legacy);
            } else {
                Manifest mf;
                try {
                    mf = GSON.fromJson(new String(Files.readAllBytes(manifestTmp), StandardCharsets.UTF_8), Manifest.class);
                } catch (Exception e) {
                    throw new IOException("Манифест облака повреждён: " + e.getMessage());
                }
                if (mf == null || mf.archives == null || mf.archives.isEmpty()) {
                    throw new IOException("Манифест облака пуст или повреждён");
                }
                int totalChunks = 0;
                for (ManifestArchive ma : mf.archives) {
                    if (ma == null || ma.chunks == null || ma.chunks.isEmpty()) {
                        throw new IOException("Манифест облака повреждён: нет частей архива");
                    }
                    totalChunks += ma.chunks.size();
                }
                PROGRESS.total = totalChunks;
                PROGRESS.done = 0;
                Path chunkTmp = tmpDir.resolve("download-chunk.tmp");
                byte[] buf = new byte[64 * 1024];
                for (int ai = 0; ai < mf.archives.size(); ai++) {
                    ManifestArchive ma = mf.archives.get(ai);
                    Path archiveFile = tmpDir.resolve(String.format(Locale.ROOT, "backup-%03d.zip", ai + 1));
                    archives.add(archiveFile);
                    MessageDigest archiveDigest = sha256Digest();
                    try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(archiveFile), 64 * 1024)) {
                        int ci = 0;
                        for (ManifestChunk mc : ma.chunks) {
                            ci++;
                            if (mc == null) throw new IOException("Манифест облака повреждён");
                            phase("Скачивание архива " + (ai + 1) + "/" + mf.archives.size()
                                    + ", часть " + ci + "/" + ma.chunks.size() + "...");
                            try {
                                if (mc.blobSha != null && !mc.blobSha.isBlank()) {
                                    gh.downloadBlobToFile(mc.blobSha, chunkTmp);
                                } else if (mc.path != null && mc.path.startsWith(REPO_FOLDER + "/")) {
                                    if (!gh.downloadContentToFile(branch, mc.path, chunkTmp)) {
                                        throw new IOException("В облаке не найдена часть архива " + mc.path);
                                    }
                                } else {
                                    throw new IOException("Манифест облака повреждён: не указана часть архива");
                                }
                                long copied = 0;
                                try (InputStream in = Files.newInputStream(chunkTmp)) {
                                    int n;
                                    while ((n = in.read(buf)) > 0) {
                                        out.write(buf, 0, n);
                                        archiveDigest.update(buf, 0, n);
                                        copied += n;
                                    }
                                }
                                if (mc.size > 0 && copied != mc.size) {
                                    throw new IOException("Часть архива повреждена (размер не совпал)");
                                }
                                if (mc.sha256 != null && !mc.sha256.isEmpty()) {
                                    String actual = fileSha256(chunkTmp);
                                    if (!actual.equalsIgnoreCase(mc.sha256)) {
                                        throw new IOException("Часть архива повреждена (контрольная сумма не совпала)");
                                    }
                                }
                            } finally {
                                try { Files.deleteIfExists(chunkTmp); } catch (IOException ignored) {}
                            }
                            synchronized (PROGRESS) {
                                PROGRESS.done++;
                                PROGRESS.detail = mc.path != null ? mc.path : "";
                            }
                        }
                    }
                    long archiveSize = Files.size(archiveFile);
                    if (ma.size > 0 && archiveSize != ma.size) {
                        throw new IOException("Архив в облаке повреждён: размер не совпал");
                    }
                    if (ma.sha256 != null && !ma.sha256.isEmpty()) {
                        String actual = HexFormat.of().formatHex(archiveDigest.digest());
                        if (!actual.equalsIgnoreCase(ma.sha256)) {
                            throw new IOException("Архив в облаке повреждён: контрольная сумма не совпала");
                        }
                    }
                }
            }
            phase("Распаковка архива...");
            ExtractResult er = extractArchives(s, archives);
            return new Result("Загружено из облака: файлов " + er.files + " (архивов: " + archives.size()
                    + ") · ветка " + branch
                    + ". Ресурспаки и шейдеры подхватятся после F3+T или перезапуска", er.accounts);
        } finally {
            deleteTree(tmpDir);
        }
    }

    private static ExtractResult extractArchives(State s, List<Path> archives) throws IOException {
        int totalEntries = 0;
        for (Path p : archives) {
            try (ZipFile zf = new ZipFile(p.toFile(), StandardCharsets.UTF_8)) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (e.isDirectory()) continue;
                    if (resolveTarget(s, e.getName()) != null) totalEntries++;
                }
            } catch (IOException e) {
                throw new IOException("Архив в облаке повреждён: " + e.getMessage());
            }
        }
        if (totalEntries == 0) {
            throw new IOException("В архиве нет файлов для выбранных разделов");
        }
        PROGRESS.total = totalEntries;
        PROGRESS.done = 0;
        boolean accounts = false;
        int extracted = 0;
        for (Path p : archives) {
            ZipFile zf;
            try {
                zf = new ZipFile(p.toFile(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IOException("Архив в облаке повреждён: " + e.getMessage());
            }
            try (zf) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (e.isDirectory()) continue;
                    Target t = resolveTarget(s, e.getName());
                    if (t == null) continue;
                    try {
                        Path parent = t.path.getParent();
                        if (parent != null) Files.createDirectories(parent);
                        Path tmp = t.path.resolveSibling(t.path.getFileName().toString() + ".ocl-tmp");
                        try (InputStream in = zf.getInputStream(e)) {
                            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                        }
                        moveIntoPlace(tmp, t.path);
                    } catch (IOException ex) {
                        throw new IOException("Не удалось записать " + e.getName() + ": " + ex.getMessage());
                    }
                    if (t.accounts) accounts = true;
                    extracted++;
                    synchronized (PROGRESS) {
                        PROGRESS.done++;
                        PROGRESS.detail = e.getName();
                    }
                }
            }
        }
        return new ExtractResult(extracted, accounts);
    }

    private static Target resolveTarget(State s, String name) {
        if (name == null || name.contains("\\") || name.startsWith("/")) return null;
        for (Scope sc : Scope.values()) {
            if (!flag(s, sc)) continue;
            String prefix = sc.folder() + "/";
            if (!name.startsWith(prefix)) continue;
            String rel = name.substring(prefix.length());
            if (!validRel(rel)) return null;
            Path target = localTarget(sc, rel);
            if (target == null) return null;
            return new Target(target, sc == Scope.ACCOUNTS);
        }
        return null;
    }

    private static boolean validRel(String rel) {
        if (rel.isEmpty() || rel.startsWith("/") || rel.endsWith("/")) return false;
        if (rel.indexOf('\\') >= 0 || rel.indexOf(':') >= 0) return false;
        String[] parts = rel.split("/", -1);
        for (String p : parts) {
            if (p.isEmpty() || p.equals(".") || p.equals("..")) return false;
        }
        return true;
    }

    private static Path localTarget(Scope sc, String rel) {
        Path root;
        switch (sc) {
            case SERVERS -> {
                if (!rel.equals("servers.dat")) return null;
                root = gameDir();
            }
            case ACCOUNTS -> {
                if (!rel.equals("accounts.json")) return null;
                root = configDir().resolve("oclclient");
            }
            case CONFIGS -> {
                String low = rel.toLowerCase(Locale.ROOT);
                if (low.equals("oclclient/cloud.json") || low.equals("oclclient/accounts.json")) return null;
                root = configDir();
            }
            case RESOURCEPACKS -> root = gameDir().resolve("resourcepacks");
            case SHADERPACKS -> root = gameDir().resolve("shaderpacks");
            case WORLDS -> root = gameDir().resolve("saves");
            default -> { return null; }
        }
        Path normRoot = root.toAbsolutePath().normalize();
        Path target = normRoot.resolve(rel.replace('/', java.io.File.separatorChar)).normalize();
        if (!target.startsWith(normRoot) || target.equals(normRoot)) return null;
        return target;
    }

    private static void moveIntoPlace(Path tmp, Path target) throws IOException {
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteTree(Path dir) {
        if (dir == null) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
        } catch (IOException ignored) {}
    }
}
