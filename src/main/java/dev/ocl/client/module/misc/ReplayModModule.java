package dev.ocl.client.module.misc;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.video.FfmpegDownloader;
import dev.ocl.client.util.video.FfmpegSink;
import dev.ocl.client.util.video.MjpegSink;
import dev.ocl.client.util.video.Recorder;
import dev.ocl.client.util.video.VideoSink;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * ReplayMod — запись видео игры одной клавишей: нажал — пошла запись, нажал ещё раз — остановилась и сохранилась.
 * <p>
 * Кодирование: через ffmpeg (H.264, MP4; CPU или NVIDIA NVENC) — ffmpeg берётся из PATH или из папки
 * {@code replay_recordings}; на Windows при первой записи он скачивается сам (один раз, ~80 МБ).
 * Если ffmpeg недоступен, запись идёт встроенным кодеком Motion-JPEG (AVI) в 720p/30 — работает сразу, но файлы больше.
 * Кадр уменьшается на видеокарте, поэтому запись не роняет FPS даже в 1440p / 4K.
 * Это запись видео с экрана, а не воспроизведение сетевых пакетов, как у оригинального Replay Mod.
 */
public class ReplayModModule extends Module {
    public static ReplayModModule INSTANCE;

    private static final String AUTO = "Авто (до 1080p)";
    private static final String SRC_HUD = "Игра + интерфейс";
    private static final String SRC_WINDOW = "Всё окно (с меню)";
    private static final String SRC_WORLD = "Только мир (без HUD)";

    private final KeybindSetting key = add(new KeybindSetting("Клавиша записи (старт / стоп)", GLFW.GLFW_KEY_F9));
    private final ModeSetting source = add(new ModeSetting("Что записывать", SRC_HUD, SRC_HUD, SRC_WINDOW, SRC_WORLD));
    private final ModeSetting fps = add(new ModeSetting("Частота кадров", "60", "24", "30", "60"));
    private final ModeSetting quality = add(new ModeSetting("Качество", "Высокое", "Низкое", "Среднее", "Высокое", "Максимум"));
    private final ModeSetting scale = add(new ModeSetting("Разрешение видео", AUTO, AUTO, "100% (как окно)", "75%", "50%"));
    private final ModeSetting encoder = add(new ModeSetting("Кодер", "x264 (ffmpeg, процессор)",
            "x264 (ffmpeg, процессор)", "NVENC (ffmpeg, NVIDIA)", "Встроенный MJPEG (AVI, без ffmpeg)"));
    private final ModeSetting speed = add(new ModeSetting("Скорость x264", "Обычная", "Быстрая", "Обычная", "Лучшее сжатие"));
    private final BoolSetting autoFfmpeg = add(new BoolSetting("Скачать ffmpeg автоматически (Windows)", true));
    private final BoolSetting indicator = add(new BoolSetting("Индикатор REC на экране", true));
    private final BoolSetting stopOnLeave = add(new BoolSetting("Останавливать при выходе из мира", true));
    private final ButtonSetting toggleBtn = add(new ButtonSetting("Старт / стоп записи", this::toggle));
    private final ButtonSetting openBtn = add(new ButtonSetting("Открыть папку записей", this::openFolder));

    private Recorder recorder;
    private File output;
    private long startMs;
    private String codecName = "";
    private long lastSizeCheck;
    private long cachedBytes;
    private static Boolean ffmpegMissingWarned;
    private File logFile;
    private boolean startAfterDownload;

    public ReplayModModule() {
        super("ReplayMod", "Запись видео игры одной клавишей: нажал — запись, нажал ещё раз — стоп и сохранение", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
    }

    public boolean isRecording() { return recorder != null; }

    private File dir() {
        File d = new File(mc.runDirectory, "replay_recordings");
        d.mkdirs();
        return d;
    }

    private void openFolder() {
        try {
            Util.getOperatingSystem().open(dir().toURI());
        } catch (Throwable t) {
            Toasts.push("Папка: " + dir().getAbsolutePath());
        }
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        if (key.consumePress(mc.getWindow().getHandle(), canTrigger(mc.currentScreen))) toggle();
        if (recorder != null && stopOnLeave.get() && mc.world == null) stop("Запись остановлена: выход из мира");
    }

    @Override
    public void onDisable() { if (recorder != null) stop("Запись остановлена"); }

    private static boolean canTrigger(Screen s) {
        if (s == null) return true;
        if (s instanceof ChatScreen || s instanceof ClickGuiScreen) return false;
        return !(s.getFocused() instanceof TextFieldWidget);
    }

    // ------------------------------------------------------------------ старт / стоп

    public void toggle() {
        if (recorder != null) stop(null);
        else start();
    }

    private void start() {
        if (recorder != null || mc.getWindow() == null) return;
        int w = mc.getWindow().getFramebufferWidth(), h = mc.getWindow().getFramebufferHeight();
        if (w < 16 || h < 16) { Toasts.push("Окно слишком маленькое для записи"); return; }
        if (FfmpegDownloader.isRunning()) { Toasts.push("Идёт загрузка ffmpeg — запись начнётся сама"); startAfterDownload = true; return; }
        int fpsV = Integer.parseInt(fps.get());
        int q = qualityIndex();
        String stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss").format(LocalDateTime.now());

        try {
            File dir = dir();
            boolean wantFfmpeg = !encoder.get().startsWith("Встроенный");
            File ff = wantFfmpeg ? FfmpegSink.findFfmpeg(dir, mc.runDirectory) : null;

            // ffmpeg нужен, но его нет: качаем (Windows) и стартуем сами, когда скачается
            if (wantFfmpeg && ff == null && autoFfmpeg.get() && FfmpegDownloader.supported()) {
                startAfterDownload = true;
                Toasts.push("Скачиваю ffmpeg для записи (≈80 МБ, один раз)…");
                FfmpegDownloader.start(dir, err -> mc.execute(() -> {
                    if (err != null) {
                        startAfterDownload = false;
                        Toasts.push("ffmpeg не скачался: " + err + ". Запись пойдёт встроенным кодеком");
                        ffmpegMissingWarned = true;
                        return;
                    }
                    Toasts.push("ffmpeg готов");
                    if (startAfterDownload && recorder == null && mc.world != null) start();
                    startAfterDownload = false;
                }));
                return;
            }

            VideoSink sink;
            int outW, outH;
            if (ff != null) {
                int[] o = outSize(w, h, 1080);
                outW = o[0]; outH = o[1];
                boolean nv = encoder.get().startsWith("NVENC");
                int[] crf = {30, 25, 21, 16};
                String preset = switch (speed.get()) { case "Быстрая" -> "ultrafast"; case "Лучшее сжатие" -> "medium"; default -> "veryfast"; };
                output = new File(dir, stamp + ".mp4");
                logFile = new File(dir, stamp + ".ffmpeg.log");
                sink = new FfmpegSink(ff, output, logFile, outW, outH, 1.0, fpsV,
                        nv ? FfmpegSink.Codec.NVENC : FfmpegSink.Codec.X264, preset, crf[q]);
                codecName = nv ? "H.264 NVENC" : "H.264";
            } else {
                // встроенный кодек: 720p и не больше 30 к/с, иначе JPEG на CPU не успевает и файлы огромные
                int[] o = outSize(w, h, 720);
                outW = o[0]; outH = o[1];
                fpsV = Math.min(fpsV, 30);
                float[] jq = {0.6f, 0.72f, 0.82f, 0.92f};
                output = new File(dir, stamp + ".avi");
                logFile = null;
                sink = new MjpegSink(output, outW, outH, fpsV, jq[q]);
                codecName = "MJPEG " + outW + "x" + outH;
                if (wantFfmpeg && ffmpegMissingWarned == null) {
                    ffmpegMissingWarned = true;
                    Toasts.push("ffmpeg не найден — пишу встроенным кодеком (AVI). Для лучшего качества положи ffmpeg в папку записей");
                }
            }
            recorder = new Recorder(w, h, outW, outH, fpsV, sink);
        } catch (Throwable t) {
            t.printStackTrace();
            recorder = null;
            Toasts.push("Не удалось начать запись: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
            return;
        }
        startMs = System.currentTimeMillis();
        cachedBytes = 0;
        Toasts.push("● Запись началась (" + codecName + ", " + recorder.fps() + " к/с)");
    }

    /** Размер видео: по выбору пользователя, а «Авто» — не выше autoCapH по высоте. Чётные значения. */
    private int[] outSize(int w, int h, int autoCapH) {
        double sc = switch (scale.get()) {
            case "75%" -> 0.75;
            case "50%" -> 0.5;
            case "100% (как окно)" -> 1.0;
            default -> Math.min(1.0, autoCapH / (double) h);
        };
        int ow = Math.max(2, ((int) Math.round(w * sc)) & ~1);
        int oh = Math.max(2, ((int) Math.round(h * sc)) & ~1);
        return new int[]{ow, oh};
    }

    private int qualityIndex() {
        return switch (quality.get()) { case "Низкое" -> 0; case "Среднее" -> 1; case "Максимум" -> 3; default -> 2; };
    }

    /** Останавливает запись. note — что показать вместо стандартного «сохранено». */
    public void stop(String note) {
        Recorder r = recorder;
        if (r == null) return;
        recorder = null;
        File log = logFile;
        String name = r.sink().fileName();
        if (note != null) Toasts.push(note);
        r.finish(err -> mc.execute(() -> {
            if (err != null) Toasts.push("Запись сохранена с ошибкой: " + err);
            else {
                if (log != null) log.delete(); // лог ffmpeg нужен только при ошибке
                Toasts.push("Запись сохранена: " + name);
            }
        }));
    }

    /** Корректное завершение при закрытии игры: ждём, пока файл будет дописан. */
    public void shutdown() {
        Recorder r = recorder;
        if (r == null) return;
        recorder = null;
        r.release();
        r.finish(err -> {});
        // finish() запускает неблокируемый поток; даём ему шанс дописать файл
        long until = System.currentTimeMillis() + 15_000;
        while (!r.isFinished() && System.currentTimeMillis() < until) {
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
    }

    // ------------------------------------------------------------------ захват кадров

    /** После отрисовки HUD (режим «Игра + интерфейс»). Уведомления и индикатор рисуются уже после захвата. */
    public void captureHud(DrawContext ctx) {
        if (recorder == null || !isEnabled() || !source.is(SRC_HUD)) return;
        Compat.flush(ctx); // сбрасываем накопленные GUI-примитивы в фреймбуфер
        capture();
    }

    /** Конец отрисовки мира (режим «Только мир»). */
    public void captureWorld() {
        if (recorder == null || !isEnabled() || !source.is(SRC_WORLD)) return;
        capture();
    }

    /** Конец кадра целиком (режим «Всё окно»): видно инвентарь и меню. */
    public void captureWindow() {
        if (recorder == null || !isEnabled() || !source.is(SRC_WINDOW)) return;
        capture();
    }

    private void capture() {
        Recorder r = recorder;
        if (r == null) return;
        try {
            int fbo = WorldCompat.captureFbo(mc);
            if (fbo < 0) throw new IllegalStateException("захват кадра недоступен в этой версии Minecraft");
            r.capture(mc.getWindow().getFramebufferWidth(), mc.getWindow().getFramebufferHeight(), fbo);
        } catch (Throwable t) {
            t.printStackTrace();
            stop("Запись остановлена: ошибка захвата");
            return;
        }
        if (r.resized()) stop("Размер окна изменился — запись остановлена и сохранена");
        else if (r.failed()) stop("Запись остановлена: " + r.error());
    }

    // ------------------------------------------------------------------ индикатор

    /** Рисуется после захвата — в видео не попадает (кроме режима «Всё окно», там индикатора нет). */
    public void renderIndicator(DrawContext ctx) {
        if (recorder == null && FfmpegDownloader.isRunning()) {
            int pc = FfmpegDownloader.percent();
            String t = "Загрузка ffmpeg" + (pc >= 0 ? " " + pc + "%" : "…");
            int tw = mc.textRenderer.getWidth(t) + 12;
            int tx = Hud.sw() / 2 - tw / 2;
            ctx.fill(tx, 4, tx + tw, 18, 0xB0101014);
            ctx.drawText(mc.textRenderer, t, tx + 6, 7, 0xFFFFFFFF, true);
            return;
        }
        Recorder r = recorder;
        if (r == null || !indicator.get() || source.is(SRC_WINDOW)) return;
        long now = System.currentTimeMillis();
        if (now - lastSizeCheck > 1000) {
            lastSizeCheck = now;
            cachedBytes = r.sink().bytesWritten();
        }
        long sec = (now - startMs) / 1000;
        String time = String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60);
        String size = cachedBytes > 0 ? String.format(Locale.ROOT, "  %.1f МБ", cachedBytes / 1048576.0) : "";
        String drop = r.dropped() > 0 ? "  пропущено: " + r.dropped() : "";
        String text = "REC " + time + size + drop;
        int w = mc.textRenderer.getWidth(text) + 22;
        int x = Hud.sw() / 2 - w / 2, y = 4;
        ctx.fill(x, y, x + w, y + 14, 0xB0101014);
        boolean on = (now / 500) % 2 == 0;
        ctx.fill(x + 6, y + 4, x + 12, y + 10, on ? 0xFFE02020 : 0xFF701010);
        ctx.drawText(mc.textRenderer, text, x + 17, y + 3, 0xFFFFFFFF, true);
    }
}
