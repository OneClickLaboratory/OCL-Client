package dev.ocl.client.util;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Простой аудиоплеер: mp3 (JLayer) и wav (javax.sound). Работает в отдельном потоке. */
public class MusicPlayer {
    private volatile int gen;
    private volatile boolean paused;
    private volatile boolean active;
    private volatile long posMs;
    private volatile long lenMs = -1;
    public volatile float volume = 0.5f;
    private Runnable onEnd = () -> {};

    public void setOnEnd(Runnable r) { this.onEnd = r; }
    public boolean isActive() { return active; }
    public boolean isPaused() { return paused; }
    public void setPaused(boolean p) { this.paused = p; }
    public long getPosMs() { return posMs; }
    public long getLenMs() { return lenMs; }

    public synchronized void play(Path file) {
        final int my = ++gen;
        paused = false;
        posMs = 0;
        lenMs = -1;
        active = true;
        Thread t = new Thread(() -> run(file, my), "OCL-Music");
        t.setDaemon(true);
        t.start();
    }

    public synchronized void stop() {
        gen++;
        active = false;
        paused = false;
    }

    private void run(Path file, int my) {
        boolean ok = false;
        try {
            String n = file.getFileName().toString().toLowerCase();
            if (n.endsWith(".mp3")) playMp3(file, my); else playWav(file, my);
            ok = my == gen;
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (my == gen) {
                active = false;
                if (ok) onEnd.run();
            }
        }
    }

    private void waitWhilePaused(int my) throws InterruptedException {
        while (paused && my == gen) Thread.sleep(40);
    }

    private short scale(short s) {
        float v = volume * volume; // квадратичная кривая громкости
        int r = Math.round(s * v);
        return (short) Math.max(-32768, Math.min(32767, r));
    }

    private void playMp3(Path file, int my) throws Exception {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            Bitstream bs = new Bitstream(in);
            Decoder dec = new Decoder();
            SourceDataLine line = null;
            double ms = 0;
            try {
                while (my == gen) {
                    waitWhilePaused(my);
                    if (my != gen) break;
                    Header h = bs.readFrame();
                    if (h == null) break;
                    SampleBuffer sb = (SampleBuffer) dec.decodeFrame(h, bs);
                    if (line == null) {
                        AudioFormat f = new AudioFormat(dec.getOutputFrequency(), 16, dec.getOutputChannels(), true, false);
                        line = AudioSystem.getSourceDataLine(f);
                        line.open(f);
                        line.start();
                    }
                    short[] s = sb.getBuffer();
                    int n = sb.getBufferLength();
                    byte[] b = new byte[n * 2];
                    for (int i = 0; i < n; i++) {
                        short v = scale(s[i]);
                        b[i * 2] = (byte) (v & 0xFF);
                        b[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
                    }
                    line.write(b, 0, b.length);
                    ms += h.ms_per_frame();
                    posMs = (long) ms;
                    bs.closeFrame();
                }
                if (line != null && my == gen) line.drain();
            } finally {
                if (line != null) { line.stop(); line.close(); }
                bs.close();
            }
        }
    }

    private void playWav(Path file, int my) throws Exception {
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(file.toFile())) {
            AudioFormat f = raw.getFormat();
            if (raw.getFrameLength() > 0 && f.getFrameRate() > 0) {
                lenMs = (long) (raw.getFrameLength() * 1000.0 / f.getFrameRate());
            }
            AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, f.getSampleRate(), 16,
                    f.getChannels(), f.getChannels() * 2, f.getSampleRate(), false);
            try (AudioInputStream ais = AudioSystem.getAudioInputStream(target, raw)) {
                SourceDataLine line = AudioSystem.getSourceDataLine(target);
                line.open(target);
                line.start();
                try {
                    byte[] buf = new byte[8192];
                    int n;
                    long total = 0;
                    while (my == gen && (n = ais.read(buf, 0, buf.length)) > 0) {
                        waitWhilePaused(my);
                        if (my != gen) break;
                        n -= n % 2;
                        for (int i = 0; i < n; i += 2) {
                            short v = scale((short) ((buf[i] & 0xFF) | (buf[i + 1] << 8)));
                            buf[i] = (byte) (v & 0xFF);
                            buf[i + 1] = (byte) ((v >> 8) & 0xFF);
                        }
                        line.write(buf, 0, n);
                        total += n;
                        posMs = (long) (total * 1000.0 / (target.getFrameSize() * (double) target.getFrameRate()));
                    }
                    if (my == gen) line.drain();
                } finally {
                    line.stop();
                    line.close();
                }
            }
        }
    }
}
