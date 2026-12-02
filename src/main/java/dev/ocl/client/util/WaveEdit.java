package dev.ocl.client.util;

import dev.ocl.client.gui.menu.MenuSounds;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Редактор обрезки .wav: загружает звук в 16-бит PCM, строит «звукграф» (пики), хранит начало и конец вырезки (0..1),
 * умеет проиграть вырезку и сохранить её в новый файл (или поверх исходного).
 */
public final class WaveEdit {
    public final String ref;
    public final String name;
    public final File file;          // null для встроенных звуков
    public final AudioFormat fmt;
    private final byte[] data;
    private final int frameSize;
    public final long frames;
    public final float[] peaks;
    public double start = 0, end = 1;
    /** Короткое затухание на краях вырезки, чтобы не было щелчков. */
    public boolean declick = true;

    private WaveEdit(String ref, String name, File file, AudioFormat fmt, byte[] data) {
        this.ref = ref;
        this.name = name;
        this.file = file;
        this.fmt = fmt;
        this.data = data;
        this.frameSize = fmt.getFrameSize();
        this.frames = data.length / Math.max(1, frameSize);
        this.peaks = buildPeaks(640);
    }

    /** Загружает звук по ссылке «file:имя.wav» или «res:имя». Вернёт null, если не получилось. */
    public static WaveEdit load(String ref) {
        try {
            AudioInputStream raw;
            File f = null;
            String name;
            if (ref.startsWith("file:")) {
                name = ref.substring(5);
                f = new File(MenuSounds.dir(), name);
                if (!f.isFile()) return null;
                raw = AudioSystem.getAudioInputStream(f);
            } else if (ref.startsWith("res:")) {
                name = ref.substring(4);
                InputStream in = WaveEdit.class.getResourceAsStream("/assets/oclclient/sounds/ui/" + name + ".wav");
                if (in == null) return null;
                raw = AudioSystem.getAudioInputStream(new BufferedInputStream(in));
            } else return null;

            AudioFormat s = raw.getFormat();
            AudioFormat t = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, s.getSampleRate(), 16, s.getChannels(),
                    s.getChannels() * 2, s.getSampleRate(), false);
            try (AudioInputStream pcm = AudioSystem.getAudioInputStream(t, raw)) {
                byte[] data = pcm.readNBytes(40_000_000);
                if (data.length < t.getFrameSize() * 4) return null;
                return new WaveEdit(ref, name, f, t, data);
            }
        } catch (Throwable e) {
            return null;
        }
    }

    public double seconds() { return frames / (double) fmt.getFrameRate(); }

    private float[] buildPeaks(int n) {
        float[] p = new float[n];
        int ch = fmt.getChannels();
        for (int i = 0; i < n; i++) {
            long f0 = frames * i / n, f1 = Math.max(f0 + 1, frames * (i + 1) / n);
            int m = 0;
            for (long f = f0; f < f1 && f < frames; f++) {
                for (int c = 0; c < ch; c++) {
                    int o = (int) (f * frameSize + c * 2);
                    int v = Math.abs((short) ((data[o + 1] << 8) | (data[o] & 0xFF)));
                    if (v > m) m = v;
                }
            }
            p[i] = Math.min(1f, m / 32768f);
        }
        return p;
    }

    private long startFrame() { return Math.max(0, Math.min(frames - 1, Math.round(start * frames))); }
    private long endFrame() { return Math.max(startFrame() + 1, Math.min(frames, Math.round(end * frames))); }

    /** Длительность вырезки, секунд. */
    public double cutSeconds() { return (endFrame() - startFrame()) / (double) fmt.getFrameRate(); }

    private byte[] slice() {
        long f0 = startFrame(), f1 = endFrame();
        byte[] out = Arrays.copyOfRange(data, (int) (f0 * frameSize), (int) (f1 * frameSize));
        if (declick) {
            long n = Math.min((f1 - f0) / 2, Math.round(fmt.getSampleRate() * 0.008));
            int ch = fmt.getChannels();
            long total = f1 - f0;
            for (long i = 0; i < n; i++) {
                double g = i / (double) n;
                for (int c = 0; c < ch; c++) {
                    scale(out, (int) (i * frameSize + c * 2), g);
                    scale(out, (int) ((total - 1 - i) * frameSize + c * 2), g);
                }
            }
        }
        return out;
    }

    private static void scale(byte[] b, int o, double g) {
        int v = (short) ((b[o + 1] << 8) | (b[o] & 0xFF));
        v = (int) Math.round(v * g);
        b[o] = (byte) (v & 0xFF);
        b[o + 1] = (byte) ((v >> 8) & 0xFF);
    }

    private AudioInputStream stream(byte[] bytes) {
        return new AudioInputStream(new ByteArrayInputStream(bytes), fmt, bytes.length / frameSize);
    }

    /** Проигрывает вырезку (whole=false) или звук целиком. */
    public void play(boolean whole, float volume) {
        byte[] b = whole ? data : slice();
        MenuSounds.playAudio(() -> stream(b), volume, 1f);
    }

    private File write(File out) throws Exception {
        byte[] b = slice();
        AudioSystem.write(stream(b), AudioFileFormat.Type.WAVE, out);
        return out;
    }

    /** Сохраняет вырезку в новый файл рядом с остальными звуками. Вернёт его имя или null при ошибке. */
    public String saveNew() {
        try {
            String base = name.toLowerCase().endsWith(".wav") ? name.substring(0, name.length() - 4) : name;
            File dir = MenuSounds.dir();
            File out = new File(dir, base + "_cut.wav");
            for (int i = 2; out.exists(); i++) out = new File(dir, base + "_cut" + i + ".wav");
            write(out);
            return out.getName();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Перезаписывает исходный файл вырезкой (только для своих файлов). */
    public boolean overwrite() {
        if (file == null) return false;
        try {
            write(file);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
