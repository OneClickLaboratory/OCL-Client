package dev.ocl.client.module.misc;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Toasts;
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
 * {@code replay_recordings}. Если ffmpeg не найден, запись идёт встроенным кодеком Motion-JPEG (AVI) —
 * работает сразу, но файлы больше.
 * Это запись видео с экрана, а не воспроизведение сетевых пакетов, как у оригинального Replay Mod.
 */
public class ReplayModModule extends Module {
    public static ReplayModModule INSTANCE;

    private static final String SRC_HUD = "Игра + интерфейс";
    private static final String SRC_WINDOW = "Всё окно (с меню)";
    private static final String SRC_WORLD = "Только мир (без HUD)";

    private final KeybindSetting key = add(new KeybindSetting("Клавиша записи (старт / стоп)", GLFW.GLFW_KEY_F9));
    private final ModeSetting source = add(new ModeSetting("Что записывать", SRC_HUD, SRC_HUD, SRC_WINDOW, SRC_WORLD));
    private final ModeSetting fps = add(new ModeSetting("Частота кадров", "60", "24", "30", "60"));
    private final ModeSetting quality = add(new ModeSetting("Качество", "Высокое", "Низкое", "Среднее", "Высокое", "Максимум"));
    private final ModeSetting scale = add(new ModeSetting("Масштаб видео", "100%", "100%", "75%", "50%"));
    private final ModeSetting encoder = add(new ModeSetting("Кодер", "x264 (ffmpeg, процессор)",
            "x264 (ffmpeg, процессор)", "NVENC (ffmpeg, NVIDIA)", "Встроенный MJPEG (AVI, без ffmpeg)"));
    private final ModeSetting speed = add(new ModeSetting("Скорость x264", "Обычная", "Быстрая", "Обычная", "Лучшее сжатие"));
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
        int fpsV = Integer.parseInt(fps.get());
        double sc = switch (scale.get()) { case "75%" -> 0.75; case "50%" -> 0.5; default -> 1.0; };
        int q = qualityIndex();
        String stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss").format(LocalDateTime.now());

        try {
            VideoSink sink = null;
            boolean wantFfmpeg = !encoder.get().startsWith("Встроенный");
            if (wantFfmpeg) {
                File dir = dir();
                File ff = FfmpegSink.findFfmpeg(dir, mc.runDirectory);
                if (ff != null) {
                    boolean nv = encoder.get().startsWith("NVENC");
                    int[] crf = {28, 23, 18, 14};
                    String preset = switch (speed.get()) { case "Быстрая" -> "ultrafast"; case "Лучшее сжатие" -> "medium"; default -> "veryfast"; };
                    output = new File(dir, stamp + ".mp4");
                    sink = new FfmpegSink(ff, output, new File(dir, stamp + ".ffmpeg.log"), w, h, sc, fpsV,
                            nv ? FfmpegSink.Codec.NVENC : FfmpegSink.Codec.X264, preset, crf[q]);
                    codecName = nv ? "H.264 NVENC" : "H.264";
                } else if (ffmpegMissingWarned == null) {
                    ffmpegMissingWarned = true;
                    Toasts.push("ffmpeg не найден — пишу встроенным MJPEG (AVI)");
                }
            }
            if (sink == null) {
                float[] jq = {0.6f, 0.75f, 0.85f, 0.95f};
                output = new File(dir(), stamp + ".avi");
                sink = new MjpegSink(output, w, h, sc, fpsV, jq[q]);
                codecName = "MJPEG";
            }
            recorder = new Recorder(w, h, fpsV, sink);
        } catch (Throwable t) {
            t.printStackTrace();
            recorder = null;
            Toasts.push("Не удалось начать запись: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
            return;
        }
        startMs = System.currentTimeMillis();
        cachedBytes = 0;
        Toasts.push("● Запись началась (" + codecName + ", " + fpsV + " к/с)");
    }

    private int qualityIndex() {
        return switch (quality.get()) { case "Низкое" -> 0; case "Среднее" -> 1; case "Максимум" -> 3; default -> 2; };
    }

    /** Останавливает запись. note — что показать вместо стандартного «сохранено». */
    public void stop(String note) {
        Recorder r = recorder;
        if (r == null) return;
        recorder = null;
        File out = output;
        String name = r.sink().fileName();
        if (note != null) Toasts.push(note);
        r.finish(err -> mc.execute(() -> {
            if (err != null) Toasts.push("Запись сохранена с ошибкой: " + err);
            else Toasts.push("Запись сохранена: " + name);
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
        ctx.draw(); // сбрасываем накопленные GUI-примитивы в фреймбуфер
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
            mc.getFramebuffer().beginWrite(false);
            r.capture(mc.getWindow().getFramebufferWidth(), mc.getWindow().getFramebufferHeight());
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
