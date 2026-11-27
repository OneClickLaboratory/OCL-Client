package dev.ocl.client.util.video;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Разовая загрузка ffmpeg (только Windows) в папку записей, чтобы запись в H.264 работала «из коробки».
 * Скачивается официальная сборка с gyan.dev, а при неудаче — с GitHub (BtbN). Достаётся только ffmpeg.exe.
 */
public final class FfmpegDownloader {
    private static final String[] URLS = {
            "https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip",
            "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip"
    };

    private static volatile boolean running;
    private static volatile int percent;

    private FfmpegDownloader() {}

    public static boolean supported() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public static boolean isRunning() { return running; }

    /** Прогресс 0..100; -1 — размер неизвестен. */
    public static int percent() { return percent; }

    /**
     * Запускает загрузку в фоне. Не блокирует. По окончании вызывает {@code done} (из фонового потока):
     * текст ошибки или null при успехе.
     */
    public static synchronized void start(File dir, Consumer<String> done) {
        if (running) return;
        running = true;
        percent = 0;
        Thread t = new Thread(() -> {
            String err = null;
            try {
                err = download(dir);
            } catch (Throwable e) {
                err = e.getMessage() == null ? e.toString() : e.getMessage();
            } finally {
                running = false;
            }
            done.accept(err);
        }, "OCL-FfmpegDownload");
        t.setDaemon(true);
        t.start();
    }

    private static String download(File dir) throws Exception {
        dir.mkdirs();
        File zip = new File(dir, "ffmpeg_download.tmp");
        String lastErr = "нет соединения";
        boolean ok = false;
        HttpClient http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        for (String url : URLS) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(10)).GET().build();
                HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() != 200) { lastErr = "сервер ответил " + resp.statusCode(); continue; }
                long total = resp.headers().firstValueAsLong("Content-Length").orElse(-1);
                try (InputStream in = resp.body(); OutputStream out = Files.newOutputStream(zip.toPath())) {
                    byte[] buf = new byte[1 << 16];
                    long got = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        percent = total > 0 ? (int) (got * 100 / total) : -1;
                    }
                }
                ok = true;
                break;
            } catch (IOException e) {
                lastErr = e.getMessage() == null ? e.toString() : e.getMessage();
            }
        }
        if (!ok) {
            Files.deleteIfExists(zip.toPath());
            return "не удалось скачать ffmpeg (" + lastErr + ")";
        }

        File exe = new File(dir, "ffmpeg.exe");
        File part = new File(dir, "ffmpeg.exe.part");
        boolean found = false;
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(zip.toPath()))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String n = e.getName().replace('\\', '/');
                if (e.isDirectory() || !(n.equals("ffmpeg.exe") || n.endsWith("/bin/ffmpeg.exe"))) continue;
                Files.copy(zin, part.toPath(), StandardCopyOption.REPLACE_EXISTING);
                found = true;
                break;
            }
        } finally {
            Files.deleteIfExists(zip.toPath());
        }
        if (!found) {
            Files.deleteIfExists(part.toPath());
            return "в архиве нет ffmpeg.exe";
        }
        Files.move(part.toPath(), exe.toPath(), StandardCopyOption.REPLACE_EXISTING);

        // проверяем, что файл запускается
        Process p = new ProcessBuilder(exe.getAbsolutePath(), "-version").redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        if (!p.waitFor(20, TimeUnit.SECONDS) || p.exitValue() != 0) {
            Files.deleteIfExists(exe.toPath());
            return "скачанный ffmpeg не запускается";
        }
        return null;
    }
}
