package dev.ocl.client.cloud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * GitHub API для облака OCL (REST Git Data API):
 * — части архивов OCL-Clients/parts/* загружаются через POST /git/blobs (небольшими кусками);
 * — один коммит на сохранение: createTree + createCommit + updateRef;
 * — манифест и части скачиваются по одному GET на файл.
 * Токен передаётся только в заголовке Authorization и нигде не логируется.
 */
final class GitHubClient {
    private static final String API = "https://api.github.com";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);
    private static final Duration BLOB_TIMEOUT = Duration.ofMinutes(10);

    record RepoInfo(String owner, String name, String defaultBranch, boolean canPush) {}

    private final String owner;
    private final String name;
    private final String token;
    private final HttpClient http;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().create();
    private final Gson gsonNulls = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    GitHubClient(String repoSpec, String token) {
        String[] parts = parseRepo(repoSpec);
        this.owner = parts[0];
        this.name = parts[1];
        this.token = token == null ? "" : token.trim();
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    static String[] parseRepo(String spec) {
        String s = spec == null ? "" : spec.trim();
        if (s.startsWith("http://") || s.startsWith("https://")) {
            int i = s.indexOf("://");
            s = s.substring(i + 3);
        }
        if (s.startsWith("github.com/")) s = s.substring("github.com/".length());
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".git")) s = s.substring(0, s.length() - 4);
        int slash = s.indexOf('/');
        if (slash <= 0 || slash != s.lastIndexOf('/') || slash == s.length() - 1) {
            throw new IllegalArgumentException("Репозиторий должен быть в виде owner/name");
        }
        String o = s.substring(0, slash);
        String n = s.substring(slash + 1);
        if (!validName(o) || !validName(n)) {
            throw new IllegalArgumentException("Недопустимое имя репозитория: нужно owner/name");
        }
        return new String[]{o, n};
    }

    static String normalizeRepo(String spec) {
        try {
            String[] p = parseRepo(spec);
            return p[0] + "/" + p[1];
        } catch (IllegalArgumentException e) {
            return spec == null ? "" : spec.trim();
        }
    }

    private static boolean validName(String s) {
        if (s.isEmpty() || s.length() > 100) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-';
            if (!ok) return false;
        }
        return true;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String encPath(String path) {
        String[] parts = path.split("/", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(enc(parts[i]));
        }
        return sb.toString();
    }

    private String repoPath() {
        return "/repos/" + enc(owner) + "/" + enc(name);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(API + path))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "OCL-Client");
    }

    private HttpRequest.BodyPublisher jsonBody(JsonElement json) {
        return HttpRequest.BodyPublishers.ofString(gson.toJson(json), StandardCharsets.UTF_8);
    }

    private HttpResponse<String> sendString(HttpRequest req) throws IOException {
        try {
            return http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Запрос к GitHub прерван");
        }
    }

    private static String messageFromBody(String body) {
        try {
            JsonElement el = JsonParser.parseString(body == null ? "" : body);
            if (el.isJsonObject() && el.getAsJsonObject().has("message")) {
                return el.getAsJsonObject().get("message").getAsString();
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String formatWait(long seconds) {
        if (seconds < 60) return Math.max(1, seconds) + " сек";
        long mins = (seconds + 59) / 60;
        if (mins < 60) return mins + " мин";
        long hours = (mins + 59) / 60;
        return hours + " ч";
    }

    private static String rateLimitText(HttpHeaders headers, String bodyMsg) {
        String retry = headers.firstValue("retry-after").orElse("");
        try {
            long s = Long.parseLong(retry.trim());
            if (s > 0) return "Превышен лимит запросов GitHub — повтори через " + formatWait(s);
        } catch (Exception ignored) {}
        String remaining = headers.firstValue("x-ratelimit-remaining").orElse("");
        String reset = headers.firstValue("x-ratelimit-reset").orElse("");
        if ("0".equals(remaining.trim()) && !reset.isEmpty()) {
            try {
                long epoch = Long.parseLong(reset.trim());
                long wait = epoch - System.currentTimeMillis() / 1000L;
                if (wait > 0) return "Лимит запросов GitHub исчерпан — попробуй через " + formatWait(wait);
            } catch (Exception ignored) {}
        }
        if (bodyMsg != null && bodyMsg.toLowerCase(Locale.ROOT).contains("secondary")) {
            return "Превышен лимит запросов GitHub — подожди пару минут и повтори";
        }
        return "Превышен лимит запросов GitHub — подожди пару минут и повтори";
    }

    private IOException httpError(int code, String body, HttpHeaders headers) {
        String msg = messageFromBody(body);
        String low = msg.toLowerCase(Locale.ROOT);
        boolean rateLimited = code == 429
                || ((code == 403 || code == 401) && low.contains("rate limit"))
                || (code == 403 && "0".equals(headers.firstValue("x-ratelimit-remaining").orElse("")));
        if (rateLimited) return new IOException(rateLimitText(headers, msg));
        String text;
        if (code == 401) {
            text = "Неверный токен GitHub (401)";
        } else if (code == 403) {
            text = "Нет доступа к репозиторию (403)";
        } else if (code == 404) {
            text = "Репозиторий не найден или токен без доступа (404)";
            msg = "";
        } else if (code == 409) {
            text = "Репозиторий пуст (409)";
            msg = "";
        } else if (code == 422) {
            text = "GitHub отклонил запрос (422)";
        } else if (code == 413) {
            text = "Слишком большой запрос к GitHub (413)";
        } else {
            text = "Ошибка GitHub " + code;
        }
        if (!msg.isEmpty()) {
            if (msg.length() > 160) msg = msg.substring(0, 160) + "…";
            text += ": " + msg;
        }
        return new IOException(text);
    }

    private JsonObject json(HttpResponse<String> r) throws IOException {
        if (r.statusCode() / 100 != 2) throw httpError(r.statusCode(), r.body(), r.headers());
        try {
            JsonElement el = JsonParser.parseString(r.body());
            if (!el.isJsonObject()) throw new IOException("Неожиданный ответ GitHub");
            return el.getAsJsonObject();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Не удалось разобрать ответ GitHub");
        }
    }

    private JsonObject json(HttpRequest req) throws IOException {
        return json(sendString(req));
    }

    private boolean downloadToFile(HttpRequest req, Path dest) throws IOException {
        HttpResponse<InputStream> r;
        try {
            r = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Загрузка из GitHub прервана");
        }
        try (InputStream in = r.body()) {
            if (r.statusCode() == 404) return false;
            if (r.statusCode() / 100 != 2) {
                byte[] err = in.readNBytes(64 * 1024);
                throw httpError(r.statusCode(), new String(err, StandardCharsets.UTF_8), r.headers());
            }
            Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
            return true;
        }
    }

    RepoInfo repoInfo() throws IOException {
        JsonObject o = json(sendString(request(repoPath()).GET().build()));
        String def = o.has("default_branch") && !o.get("default_branch").isJsonNull()
                ? o.get("default_branch").getAsString() : "main";
        boolean canPush = true;
        if (o.has("permissions") && o.get("permissions").isJsonObject()) {
            JsonObject p = o.getAsJsonObject("permissions");
            if (p.has("push")) {
                try { canPush = p.get("push").getAsBoolean(); } catch (Exception ignored) {}
            }
        }
        return new RepoInfo(owner, name, def, canPush);
    }

    /** SHA коммита ветки, либо null если ветки нет / репозиторий пуст. */
    String branchHeadOrNull(String branch) throws IOException {
        HttpResponse<String> r = sendString(request(repoPath() + "/git/ref/heads/" + encPath(branch)).GET().build());
        if (r.statusCode() == 404 || r.statusCode() == 409) return null;
        JsonObject ref = json(r);
        if (!ref.has("object") || !ref.get("object").isJsonObject()) return null;
        JsonElement sha = ref.getAsJsonObject("object").get("sha");
        return sha == null || sha.isJsonNull() ? null : sha.getAsString();
    }

    void createRef(String branch, String sha) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("ref", "refs/heads/" + branch);
        body.addProperty("sha", sha);
        json(sendString(request(repoPath() + "/git/refs").POST(jsonBody(body)).build()));
    }

    /** Первый коммит в пустом репозитории (создаёт .gitkeep в ветке по умолчанию). */
    private String createInitialCommit() throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("message", "OCL cloud: инициализация");
        body.addProperty("content", "");
        String path = repoPath() + "/contents/" + encPath(CloudSync.REPO_FOLDER + "/.gitkeep");
        JsonObject res = json(sendString(request(path).PUT(jsonBody(body)).build()));
        return res.getAsJsonObject("commit").get("sha").getAsString();
    }

    /** Возвращает актуальный SHA ветки; при необходимости создаёт ветку или первый коммит. */
    String ensureBranchForUpload(String branch, RepoInfo info) throws IOException {
        String head = branchHeadOrNull(branch);
        if (head != null) return head;
        String defBranch = info.defaultBranch();
        if (!branch.equals(defBranch)) {
            String def = branchHeadOrNull(defBranch);
            if (def != null) {
                createRef(branch, def);
                return def;
            }
        }
        String initial = createInitialCommit();
        if (!branch.equals(defBranch)) createRef(branch, initial);
        return initial;
    }

    /** SHA дерева коммита. */
    String commitTreeSha(String commitSha) throws IOException {
        JsonObject o = json(request(repoPath() + "/git/commits/" + enc(commitSha)).GET().build());
        if (!o.has("tree") || !o.get("tree").isJsonObject()) {
            throw new IOException("Не удалось получить дерево ветки GitHub");
        }
        JsonElement sha = o.getAsJsonObject("tree").get("sha");
        if (sha == null || sha.isJsonNull()) throw new IOException("Не удалось получить дерево ветки GitHub");
        return sha.getAsString();
    }

    /** Все blob-файлы в папке (рекурсивно): путь в репозитории → blob SHA. */
    Map<String, String> listFolderBlobs(String commitSha, String folderPrefix) throws IOException {
        JsonObject o = json(request(repoPath() + "/git/trees/" + enc(commitSha) + "?recursive=1").GET().build());
        if (o.has("truncated") && o.get("truncated").isJsonPrimitive() && o.get("truncated").getAsBoolean()) {
            throw new IOException("Репозиторий слишком большой для облачной синхронизации");
        }
        Map<String, String> out = new LinkedHashMap<>();
        if (!o.has("tree") || !o.get("tree").isJsonArray()) return out;
        for (JsonElement el : o.getAsJsonArray("tree")) {
            if (!el.isJsonObject()) continue;
            JsonObject item = el.getAsJsonObject();
            String type = item.has("type") && !item.get("type").isJsonNull() ? item.get("type").getAsString() : "";
            if (!"blob".equals(type)) continue;
            String path = item.has("path") && !item.get("path").isJsonNull() ? item.get("path").getAsString() : "";
            String sha = item.has("sha") && !item.get("sha").isJsonNull() ? item.get("sha").getAsString() : "";
            if (path.startsWith(folderPrefix) && !sha.isEmpty()) out.put(path, sha);
        }
        return out;
    }

    /** Загружает файл как git blob (тело base64 пишется во временный файл потоком). Возвращает blob SHA. */
    String createBlob(Path file) throws IOException {
        Path bodyFile = Files.createTempFile("ocl-cloud-blob-", ".json");
        try {
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(bodyFile), 64 * 1024)) {
                out.write("{\"encoding\":\"base64\",\"content\":\"".getBytes(StandardCharsets.US_ASCII));
                FilterOutputStream nonClosing = new FilterOutputStream(out) {
                    @Override
                    public void write(byte[] b, int off, int len) throws IOException {
                        out.write(b, off, len);
                    }

                    @Override
                    public void close() throws IOException {
                        flush();
                    }
                };
                OutputStream b64 = Base64.getEncoder().wrap(nonClosing);
                try (InputStream in = Files.newInputStream(file)) {
                    in.transferTo(b64);
                }
                b64.close();
                out.write("\"}".getBytes(StandardCharsets.US_ASCII));
            }
            HttpRequest req = request(repoPath() + "/git/blobs")
                    .timeout(BLOB_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofFile(bodyFile))
                    .build();
            JsonObject res = json(req);
            if (!res.has("sha") || res.get("sha").isJsonNull()) {
                throw new IOException("GitHub не вернул SHA загруженного файла");
            }
            return res.get("sha").getAsString();
        } finally {
            try { Files.deleteIfExists(bodyFile); } catch (IOException ignored) {}
        }
    }

    /** Загружает небольшие данные (манифест) как git blob. */
    String createBlob(byte[] data) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("encoding", "base64");
        body.addProperty("content", Base64.getEncoder().encodeToString(data));
        JsonObject res = json(request(repoPath() + "/git/blobs").POST(jsonBody(body)).build());
        if (!res.has("sha") || res.get("sha").isJsonNull()) {
            throw new IOException("GitHub не вернул SHA загруженного файла");
        }
        return res.get("sha").getAsString();
    }

    /** Создаёт новое дерево поверх baseTree: добавляет/заменяет entries и удаляет deletions. */
    String createTree(String baseTreeSha, Map<String, String> entries, List<String> deletions) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("base_tree", baseTreeSha);
        JsonArray tree = new JsonArray();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            JsonObject item = new JsonObject();
            item.addProperty("path", e.getKey());
            item.addProperty("mode", "100644");
            item.addProperty("type", "blob");
            item.addProperty("sha", e.getValue());
            tree.add(item);
        }
        if (deletions != null) {
            for (String del : deletions) {
                JsonObject item = new JsonObject();
                item.addProperty("path", del);
                item.addProperty("mode", "100644");
                item.addProperty("type", "blob");
                item.add("sha", JsonNull.INSTANCE);
                tree.add(item);
            }
        }
        body.add("tree", tree);
        // serializeNulls обязателен: "sha": null в элементе дерева означает удаление файла,
        // а обычный Gson выбрасывает null-поля JsonObject.
        HttpRequest req = request(repoPath() + "/git/trees")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(gsonNulls.toJson(body), StandardCharsets.UTF_8))
                .build();
        JsonObject res = json(sendString(req));
        if (!res.has("sha") || res.get("sha").isJsonNull()) {
            throw new IOException("GitHub не вернул SHA дерева");
        }
        return res.get("sha").getAsString();
    }

    String createCommit(String message, String treeSha, String parentSha) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("message", message);
        body.addProperty("tree", treeSha);
        JsonArray parents = new JsonArray();
        parents.add(parentSha);
        body.add("parents", parents);
        JsonObject res = json(sendString(request(repoPath() + "/git/commits").POST(jsonBody(body)).build()));
        if (!res.has("sha") || res.get("sha").isJsonNull()) {
            throw new IOException("GitHub не вернул SHA коммита");
        }
        return res.get("sha").getAsString();
    }

    void updateRef(String branch, String commitSha) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("sha", commitSha);
        body.addProperty("force", false);
        HttpResponse<String> r = sendString(request(repoPath() + "/git/refs/heads/" + encPath(branch))
                .method("PATCH", jsonBody(body))
                .build());
        if (r.statusCode() == 422) {
            throw new IOException("Ветка в облаке изменилась во время сохранения — повтори ещё раз");
        }
        if (r.statusCode() / 100 != 2) throw httpError(r.statusCode(), r.body(), r.headers());
    }

    /** Скачивает файл из ветки через Contents API (raw) в файл; false если файла/ветки нет. */
    boolean downloadContentToFile(String branch, String repoFilePath, Path dest) throws IOException {
        String path = repoPath() + "/contents/" + encPath(repoFilePath) + "?ref=" + enc(branch);
        HttpRequest req = request(path)
                .timeout(BLOB_TIMEOUT)
                .setHeader("Accept", "application/vnd.github.raw+json")
                .GET()
                .build();
        return downloadToFile(req, dest);
    }

    /** Скачивает git blob по SHA (raw) в файл. */
    void downloadBlobToFile(String blobSha, Path dest) throws IOException {
        HttpRequest req = request(repoPath() + "/git/blobs/" + enc(blobSha))
                .timeout(BLOB_TIMEOUT)
                .setHeader("Accept", "application/vnd.github.raw+json")
                .GET()
                .build();
        if (!downloadToFile(req, dest)) {
            throw new IOException("Файл облака не найден в GitHub (404)");
        }
    }
}
