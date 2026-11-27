package dev.ocl.client.util.video;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Запись через ffmpeg: сырые кадры RGBA отправляются в stdin, ffmpeg кодирует их в H.264 (MP4). */
public final class FfmpegSink implements VideoSink {
    public enum Codec { X264, NVENC }

    private final Process process;
    private final OutputStream out;
    private final File file;
    private long written;

    /**
     * Ищет ffmpeg: сначала в указанных папках, потом в PATH. Возвращает null, если не найден.
     */
    public static File findFfmpeg(File... extraDirs) {
        String[] names = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                ? new String[]{"ffmpeg.exe"} : new String[]{"ffmpeg"};
        List<File> dirs = new ArrayList<>();
        for (File d : extraDirs) if (d != null) dirs.add(d);
        String path = System.getenv("PATH");
        if (path != null) for (String p : path.split(File.pathSeparator)) if (!p.isBlank()) dirs.add(new File(p.trim().replace("\"", "")));
        for (File d : dirs) {
            for (String n : names) {
                File c = new File(d, n);
                if (c.isFile() && c.canExecute()) return c;
            }
        }
        return null;
    }

    /**
     * @param preset скорость x264: ultrafast / veryfast / medium
     * @param crf    качество (меньше — лучше): 14..30
     */
    public FfmpegSink(File ffmpeg, File output, File log, int w, int h, double scale, int fps,
                      Codec codec, String preset, int crf) throws IOException {
        this.file = output;
        String vf = String.format(Locale.ROOT, "vflip,scale=trunc(iw*%.4f/2)*2:trunc(ih*%.4f/2)*2", scale, scale);
        List<String> cmd = new ArrayList<>();
        cmd.add(ffmpeg.getAbsolutePath());
        cmd.add("-y");
        cmd.add("-loglevel"); cmd.add("warning");
        cmd.add("-f"); cmd.add("rawvideo");
        cmd.add("-pix_fmt"); cmd.add("rgba");
        cmd.add("-s"); cmd.add(w + "x" + h);
        cmd.add("-framerate"); cmd.add(String.valueOf(fps));
        cmd.add("-i"); cmd.add("-");
        cmd.add("-vf"); cmd.add(vf);
        if (codec == Codec.NVENC) {
            cmd.add("-c:v"); cmd.add("h264_nvenc");
            cmd.add("-preset"); cmd.add("p4");
            cmd.add("-rc"); cmd.add("vbr");
            cmd.add("-cq"); cmd.add(String.valueOf(crf + 2));
            cmd.add("-b:v"); cmd.add("0");
        } else {
            cmd.add("-c:v"); cmd.add("libx264");
            cmd.add("-preset"); cmd.add(preset);
            cmd.add("-crf"); cmd.add(String.valueOf(crf));
        }
        cmd.add("-pix_fmt"); cmd.add("yuv420p");
        cmd.add(output.getAbsolutePath());

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        pb.redirectOutput(log);
        this.process = pb.start();
        this.out = new BufferedOutputStream(process.getOutputStream(), 1 << 22);
    }

    @Override
    public void accept(byte[] rgba, int repeat) throws IOException {
        for (int i = 0; i < repeat; i++) {
            out.write(rgba, 0, rgba.length);
            written += rgba.length;
        }
    }

    @Override
    public void close() throws IOException {
        try {
            out.close();
        } catch (IOException ignored) {
            // ffmpeg уже завершился — код выхода проверим ниже
        }
        try {
            if (!process.waitFor(120, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("ffmpeg не завершился за 120 секунд");
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("прервано");
        }
        if (process.exitValue() != 0) throw new IOException("ffmpeg завершился с кодом " + process.exitValue() + " (см. файл .log рядом с записью)");
    }

    @Override public long bytesWritten() { return file.length(); }
    @Override public String fileName() { return file.getName(); }
    public long rawBytes() { return written; }
}
