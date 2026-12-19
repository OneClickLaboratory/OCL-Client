package dev.ocl.client.cloud;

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
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Облачное сохранение данных OCL-Client в приватный репозиторий GitHub.
 *
 * Файлы хранятся по отдельности в OCL-Clients/<раздел>/... и досинхронизируются
 * инкрементально: в GitHub отправляются только новые/изменённые файлы, а
 * неизменённые определяются по локальному кэшу (размер + время изменения)
 * и SHA blob из удалённого дерева. Файлы больше 24 МБ режутся на части
 * OCL-Clients/.ocl-parts/<раздел>/<файл>.partNNN (лимит GitHub API на один
 * blob-запрос) и собираются обратно при загрузке.
 * Токен и настройки лежат локально в config/oclclient/cloud.json и в облако
 * не попадают.
 */
public final class CloudSync {
    public static final String REPO_FOLDER = "OCL-Clients";
    private static final String PARTS_FOLDER = ".ocl-parts";
    private static final String FILE = "cloud.json";
    private static final long MAX_FILE_BYTES = 95L * 1024 * 1024;
    // GitHub Git Data API отклоняет createBlob с телом больше ~40 МБ,
    // поэтому часть 24 МБ (base64 ~32 МБ) гарантированно проходит.
    private static final long CHUNK_BYTES = 24L * 1024 * 1024;
    private static final Pattern PART_PATTERN = Pattern.compile("^(.+)\\.part(\\d{3,})$");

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
        public Map<String, CachedFile> cache = new LinkedHashMap<>();
    }

    public static final class CachedFile {
        public long size;
        public long mtime;
        public String blobSha;
        public List<CachedPart> parts;
    }

    public static final class CachedPart {
        public String path;
        public long size;
        public String sha;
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
    private record FileStat(long size, long mtime) {}
    private record RemotePart(int index, String repoPath, String blobSha) {}
    private record DownloadItem(String rel, Path target, boolean accounts, boolean chunked, List<RemotePart> parts) {}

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
            if (s.cache == null) s.cache = new LinkedHashMap<>();
            state = s;
        }
        return state;
    }

    private static void save() {
        DataStore.save(FILE, st());
    }

    private static synchronized void commitCache(Map<String, CachedFile> cache) {
        State live = st();
        live.cache = new LinkedHashMap<>(cache);
        save();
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
        c.cache = s.cache == null ? new LinkedHashMap<>() : new LinkedHashMap<>(s.cache);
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
        if (low.equals("oclclient/cloud.json") || low.equals("oclclient/accounts.json")) return true;
        // Капча-решатель держит в config/oclclient/captcha виртуальное окружение
        // Python (десятки тысяч файлов и сотни МБ) — в облако это не нужно.
        return low.startsWith("oclclient/captcha/");
    }

    private static String mb(long bytes) {
        return String.format(Locale.ROOT, "%.2f", bytes / (1024.0 * 1024.0));
    }

    private static FileStat fileStat(Path f) throws IOException {
        return new FileStat(Files.size(f), Files.getLastModifiedTime(f).toMillis());
    }

    private static MessageDigest sha1Digest() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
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

    private static Scope scopeForRel(State s, String rel) {
        for (Scope sc : Scope.values()) {
            if (!flag(s, sc)) continue;
            if (rel.startsWith(sc.folder() + "/")) return sc;
        }
        return null;
    }

    private static boolean isManagedRemotePath(State s, String repoPath) {
        String prefix = REPO_FOLDER + "/";
        if (!repoPath.startsWith(prefix)) return false;
        String rel = repoPath.substring(prefix.length());
        if (rel.equals("manifest.json") || rel.equals("backup.zip") || rel.equals(".gitkeep") || rel.startsWith("parts/")) {
            return true;
        }
        if (rel.startsWith(PARTS_FOLDER + "/")) {
            return scopeForRel(s, rel.substring(PARTS_FOLDER.length() + 1)) != null;
        }
        return scopeForRel(s, rel) != null;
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

        phase("Проверка файлов в облаке...");
        String treeSha = gh.commitTreeSha(head);
        Map<String, String> remote = gh.listFolderBlobs(head, REPO_FOLDER + "/");

        Map<String, CachedFile> oldCache = s.cache != null ? s.cache : Map.of();
        Map<String, CachedFile> newCache = new LinkedHashMap<>(oldCache);
        Set<String> localRels = new HashSet<>();
        for (LocalFile f : files) localRels.add(f.zipPath);

        Map<String, String> entries = new LinkedHashMap<>();
        Map<String, String> changedEntries = new LinkedHashMap<>();

        PROGRESS.total = files.size();
        PROGRESS.done = 0;
        int unchangedFiles = 0;
        int changedFiles = 0;
        Path tmpDir = Files.createTempDirectory("ocl-cloud-");
        try {
            for (LocalFile f : files) {
                String rel = f.zipPath;
                String fullPath = REPO_FOLDER + "/" + rel;
                FileStat stat;
                try {
                    stat = fileStat(f.abs);
                } catch (IOException e) {
                    throw new IOException("Не удалось прочитать файл " + rel + ": " + e.getMessage());
                }
                CachedFile cached = oldCache.get(rel);
                boolean stampMatches = cached != null && cached.size == stat.size && cached.mtime == stat.mtime;
                int before = changedEntries.size();

                if (stat.size > CHUNK_BYTES) {
                    boolean unchanged = false;
                    if (stampMatches && cached.parts != null && !cached.parts.isEmpty()) {
                        boolean allMatch = true;
                        for (CachedPart cp : cached.parts) {
                            if (cp == null || cp.path == null || cp.sha == null || !cp.sha.equals(remote.get(cp.path))) {
                                allMatch = false;
                                break;
                            }
                        }
                        if (allMatch) {
                            for (CachedPart cp : cached.parts) entries.put(cp.path, cp.sha);
                            newCache.put(rel, cached);
                            unchanged = true;
                        }
                    }
                    if (!unchanged) {
                        phase("Отправка " + rel + "...");
                        CachedFile cf = uploadLargeFile(gh, f, rel, stat, remote, changedEntries, tmpDir);
                        for (CachedPart cp : cf.parts) entries.put(cp.path, cp.sha);
                        newCache.put(rel, cf);
                    }
                } else {
                    String remoteSha = remote.get(fullPath);
                    String blobSha;
                    if (stampMatches && cached.blobSha != null) {
                        if (cached.blobSha.equals(remoteSha)) {
                            blobSha = cached.blobSha;
                        } else {
                            phase("Отправка " + rel + "...");
                            blobSha = gh.createBlob(f.abs);
                            changedEntries.put(fullPath, blobSha);
                        }
                    } else if (remoteSha == null) {
                        phase("Отправка " + rel + "...");
                        blobSha = gh.createBlob(f.abs);
                        changedEntries.put(fullPath, blobSha);
                    } else {
                        String localSha = gitBlobSha(f.abs);
                        if (localSha.equals(remoteSha)) {
                            blobSha = localSha;
                        } else {
                            phase("Отправка " + rel + "...");
                            blobSha = gh.createBlob(f.abs);
                            changedEntries.put(fullPath, blobSha);
                        }
                    }
                    entries.put(fullPath, blobSha);
                    CachedFile cf = new CachedFile();
                    cf.size = stat.size;
                    cf.mtime = stat.mtime;
                    cf.blobSha = blobSha;
                    newCache.put(rel, cf);
                }

                if (changedEntries.size() > before) changedFiles++;
                else unchangedFiles++;
                synchronized (PROGRESS) {
                    PROGRESS.done++;
                    PROGRESS.detail = rel;
                }
            }

            for (String key : new ArrayList<>(newCache.keySet())) {
                if (!localRels.contains(key) && scopeForRel(s, key) != null) newCache.remove(key);
            }

            List<String> deletions = new ArrayList<>();
            for (String rp : remote.keySet()) {
                if (!entries.containsKey(rp) && isManagedRemotePath(s, rp)) deletions.add(rp);
            }

            if (changedEntries.isEmpty() && deletions.isEmpty()) {
                commitCache(newCache);
                return new Result("В облаке уже всё актуально: файлов " + files.size()
                        + " · ветка " + branch, false);
            }

            phase("Создание коммита...");
            String newTree = gh.createTree(treeSha, changedEntries, deletions);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            String message = "OCL cloud: сохранение " + stamp + " · изменено файлов " + changedFiles
                    + ", удалено " + deletions.size();
            String commitSha = gh.createCommit(message, newTree, head);
            gh.updateRef(branch, commitSha);
            commitCache(newCache);

            StringBuilder msg = new StringBuilder("Сохранено в облако: файлов ").append(files.size())
                    .append(" (изменено ").append(changedFiles)
                    .append(", без изменений ").append(unchangedFiles).append(")")
                    .append(" · загружено частей ").append(changedEntries.size())
                    .append(" · ветка ").append(branch);
            if (!deletions.isEmpty()) msg.append(" · удалено в облаке: ").append(deletions.size());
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

    private static CachedFile uploadLargeFile(GitHubClient gh, LocalFile f, String rel, FileStat stat,
                                              Map<String, String> remote, Map<String, String> changedEntries,
                                              Path tmpDir) throws IOException {
        long size = stat.size;
        int totalParts = (int) ((size + CHUNK_BYTES - 1) / CHUNK_BYTES);
        List<CachedPart> parts = new ArrayList<>();
        byte[] buf = new byte[64 * 1024];
        String basePartPath = REPO_FOLDER + "/" + PARTS_FOLDER + "/" + rel;
        long remaining = size;
        int idx = 0;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(f.abs), 64 * 1024)) {
            while (remaining > 0) {
                idx++;
                long len = Math.min(CHUNK_BYTES, remaining);
                Path tmpPart = Files.createTempFile(tmpDir, "ocl-part-", ".tmp");
                try {
                    MessageDigest sha1 = sha1Digest();
                    sha1.update(("blob " + len + "\0").getBytes(StandardCharsets.US_ASCII));
                    try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tmpPart), 64 * 1024)) {
                        long left = len;
                        while (left > 0) {
                            int r = in.read(buf, 0, (int) Math.min(buf.length, left));
                            if (r < 0) throw new IOException("Файл изменился во время чтения: " + rel);
                            out.write(buf, 0, r);
                            sha1.update(buf, 0, r);
                            left -= r;
                        }
                    }
                    String gitSha = HexFormat.of().formatHex(sha1.digest());
                    String partPath = basePartPath + String.format(Locale.ROOT, ".part%03d", idx);
                    String blobSha;
                    if (gitSha.equals(remote.get(partPath))) {
                        blobSha = gitSha;
                    } else {
                        phase("Отправка " + f.zipPath + " (" + idx + "/" + totalParts + ")...");
                        blobSha = gh.createBlob(tmpPart);
                        changedEntries.put(partPath, blobSha);
                    }
                    CachedPart cp = new CachedPart();
                    cp.path = partPath;
                    cp.size = len;
                    cp.sha = blobSha;
                    parts.add(cp);
                } finally {
                    try { Files.deleteIfExists(tmpPart); } catch (IOException ignored) {}
                }
                remaining -= len;
            }
        } catch (IOException e) {
            if (e instanceof IOException && e.getMessage() != null && e.getMessage().startsWith("Файл изменился")) throw e;
            throw new IOException("Не удалось прочитать " + rel + ": " + e.getMessage());
        }
        CachedFile cf = new CachedFile();
        cf.size = stat.size;
        cf.mtime = stat.mtime;
        cf.parts = parts;
        return cf;
    }

    /** Обход папки с пропуском заведомо ненужных подпапок (venv капчи и т.п.). */
    private static List<Path> walkScopeFiles(Path root, Scope sc) throws IOException {
        List<Path> list = new ArrayList<>();
        Files.walkFileTree(root, new java.nio.file.SimpleFileVisitor<>() {
            @Override
            public java.nio.file.FileVisitResult preVisitDirectory(Path dir, java.nio.file.attribute.BasicFileAttributes attrs) {
                if (!dir.equals(root) && sc == Scope.CONFIGS) {
                    String rel = root.relativize(dir).toString().replace('\\', '/').toLowerCase(Locale.ROOT);
                    if (rel.equals("oclclient/captcha") || rel.startsWith("oclclient/captcha/")) {
                        return java.nio.file.FileVisitResult.SKIP_SUBTREE;
                    }
                }
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) {
                if (attrs.isRegularFile()) list.add(file);
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
                throw exc;
            }
        });
        list.sort(Comparator.naturalOrder());
        return list;
    }

    private static List<LocalFile> collectLocal(State s, List<String> skippedZip) throws IOException {        List<LocalFile> out = new ArrayList<>();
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
            try {
                list = walkScopeFiles(root, sc);
            } catch (IOException e) {
                throw new IOException("Ошибка обхода папки " + root.getFileName() + ": " + e.getMessage());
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
        phase("Проверка ветки...");
        String head = gh.branchHeadOrNull(branch);
        if (head == null) {
            throw new IOException("В облаке нет сохранений в ветке " + branch + " — сначала сохрани в облако");
        }
        phase("Получение списка файлов...");
        Map<String, String> remote = gh.listFolderBlobs(head, REPO_FOLDER + "/");

        Map<String, DownloadItem> items = new LinkedHashMap<>();
        Map<String, List<RemotePart>> chunkGroups = new LinkedHashMap<>();
        Map<String, DownloadItem> directItems = new LinkedHashMap<>();

        for (Map.Entry<String, String> e : remote.entrySet()) {
            String rp = e.getKey();
            String prefix = REPO_FOLDER + "/";
            if (!rp.startsWith(prefix)) continue;
            String rel = rp.substring(prefix.length());
            if (rel.startsWith(PARTS_FOLDER + "/")) {
                String partRel = rel.substring(PARTS_FOLDER.length() + 1);
                Matcher m = PART_PATTERN.matcher(partRel);
                if (!m.matches()) continue;
                String baseRel = m.group(1);
                int idx;
                try {
                    idx = Integer.parseInt(m.group(2));
                } catch (NumberFormatException ex) {
                    continue;
                }
                Scope sc = scopeForRel(s, baseRel);
                if (sc == null) continue;
                String within = baseRel.substring(sc.folder().length() + 1);
                if (!validRel(within) || localTarget(sc, within) == null) continue;
                chunkGroups.computeIfAbsent(baseRel, k -> new ArrayList<>())
                        .add(new RemotePart(idx, rp, e.getValue()));
            } else {
                Scope sc = scopeForRel(s, rel);
                if (sc == null) continue;
                String within = rel.substring(sc.folder().length() + 1);
                if (!validRel(within)) continue;
                Path target = localTarget(sc, within);
                if (target == null) continue;
                directItems.putIfAbsent(rel, new DownloadItem(rel, target, sc == Scope.ACCOUNTS, false,
                        List.of(new RemotePart(1, rp, e.getValue()))));
            }
        }

        for (Map.Entry<String, List<RemotePart>> e : chunkGroups.entrySet()) {
            String baseRel = e.getKey();
            List<RemotePart> parts = e.getValue();
            parts.sort(Comparator.comparingInt(RemotePart::index));
            for (int i = 0; i < parts.size(); i++) {
                if (parts.get(i).index != i + 1) {
                    throw new IOException("В облаке повреждены части файла " + baseRel + " — сохрани его заново");
                }
            }
            Scope sc = scopeForRel(s, baseRel);
            String within = baseRel.substring(sc.folder().length() + 1);
            Path target = localTarget(sc, within);
            items.put(baseRel, new DownloadItem(baseRel, target, sc == Scope.ACCOUNTS, true, parts));
        }
        for (Map.Entry<String, DownloadItem> e : directItems.entrySet()) {
            if (!items.containsKey(e.getKey())) items.put(e.getKey(), e.getValue());
        }
        if (items.isEmpty()) {
            throw new IOException("В облаке нет файлов для выбранных разделов · ветка " + branch
                    + " — сначала сохрани в облако");
        }

        Map<String, CachedFile> cache = s.cache != null ? new LinkedHashMap<>(s.cache) : new LinkedHashMap<>();
        PROGRESS.total = items.size();
        PROGRESS.done = 0;
        int downloaded = 0;
        int skipped = 0;
        boolean accountsChanged = false;
        byte[] buf = new byte[64 * 1024];
        for (DownloadItem item : items.values()) {
            phase("Скачивание " + item.rel + "...");
            CachedFile cached = cache.get(item.rel);
            boolean stampMatches = false;
            if (cached != null && Files.isRegularFile(item.target)) {
                try {
                    FileStat st = fileStat(item.target);
                    stampMatches = cached.size == st.size && cached.mtime == st.mtime;
                } catch (IOException ignored) {}
            }
            boolean unchanged = false;
            if (stampMatches) {
                if (!item.chunked && cached.blobSha != null && cached.parts == null) {
                    unchanged = cached.blobSha.equals(item.parts.get(0).blobSha);
                } else if (item.chunked && cached.parts != null && cached.parts.size() == item.parts.size()) {
                    boolean match = true;
                    for (int i = 0; i < item.parts.size(); i++) {
                        CachedPart cp = cached.parts.get(i);
                        RemotePart rp = item.parts.get(i);
                        if (cp == null || !Objects.equals(cp.path, rp.repoPath) || !Objects.equals(cp.sha, rp.blobSha)) {
                            match = false;
                            break;
                        }
                    }
                    unchanged = match;
                }
            }
            if (!unchanged && !item.chunked && Files.isRegularFile(item.target)) {
                try {
                    if (gitBlobSha(item.target).equals(item.parts.get(0).blobSha)) {
                        FileStat st = fileStat(item.target);
                        CachedFile cf = new CachedFile();
                        cf.size = st.size;
                        cf.mtime = st.mtime;
                        cf.blobSha = item.parts.get(0).blobSha;
                        cache.put(item.rel, cf);
                        unchanged = true;
                    }
                } catch (IOException ignored) {}
            }
            if (unchanged) {
                skipped++;
                synchronized (PROGRESS) {
                    PROGRESS.done++;
                    PROGRESS.detail = item.rel;
                }
                continue;
            }

            try {
                Path parent = item.target.getParent();
                if (parent != null) Files.createDirectories(parent);
            } catch (IOException e) {
                throw new IOException("Не удалось создать папку для " + item.rel + ": " + e.getMessage());
            }
            Path tmp = item.target.resolveSibling(item.target.getFileName().toString() + ".ocl-tmp");
            long written = 0;
            try {
                if (!item.chunked) {
                    gh.downloadBlobToFile(item.parts.get(0).blobSha, tmp);
                    written = Files.size(tmp);
                } else {
                    Path partTmp = item.target.resolveSibling(item.target.getFileName().toString() + ".ocl-dl");
                    try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tmp), 64 * 1024)) {
                        int pi = 0;
                        for (RemotePart p : item.parts) {
                            pi++;
                            phase("Скачивание " + item.rel + " (" + pi + "/" + item.parts.size() + ")...");
                            try {
                                gh.downloadBlobToFile(p.blobSha, partTmp);
                                try (InputStream in = Files.newInputStream(partTmp)) {
                                    int n;
                                    while ((n = in.read(buf)) > 0) {
                                        out.write(buf, 0, n);
                                        written += n;
                                    }
                                }
                            } finally {
                                try { Files.deleteIfExists(partTmp); } catch (IOException ignored) {}
                            }
                        }
                    }
                }
                moveIntoPlace(tmp, item.target);
            } catch (IOException e) {
                try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
                throw new IOException("Не удалось скачать " + item.rel + ": " + e.getMessage());
            }

            CachedFile cf = new CachedFile();
            try {
                FileStat st = fileStat(item.target);
                cf.size = st.size;
                cf.mtime = st.mtime;
            } catch (IOException ignored) {
                cf.size = written;
                cf.mtime = 0;
            }
            if (item.chunked) {
                cf.parts = new ArrayList<>();
                for (RemotePart p : item.parts) {
                    CachedPart cp = new CachedPart();
                    cp.path = p.repoPath;
                    cp.sha = p.blobSha;
                    cf.parts.add(cp);
                }
            } else {
                cf.blobSha = item.parts.get(0).blobSha;
            }
            cache.put(item.rel, cf);
            if (item.accounts) accountsChanged = true;
            downloaded++;
            synchronized (PROGRESS) {
                PROGRESS.done++;
                PROGRESS.detail = item.rel;
            }
        }
        commitCache(cache);
        return new Result("Загружено из облака: файлов " + items.size()
                + " (скачано " + downloaded + ", без изменений " + skipped + ")"
                + " · ветка " + branch
                + ". Ресурспаки и шейдеры подхватятся после F3+T или перезапуска", accountsChanged);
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
                if (low.startsWith("oclclient/captcha/")) return null;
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
