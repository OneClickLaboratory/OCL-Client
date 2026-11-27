package dev.ocl.client.util.video;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Захват кадров главного фреймбуфера и отправка в {@link VideoSink}.
 * <ul>
 *   <li>Если видео меньше окна, кадр уменьшается прямо на видеокарте (blit с фильтрацией) — по шине, в память
 *       и в кодировщик идёт в разы меньше данных.</li>
 *   <li>Чтение пикселей идёт через два PBO: GPU копирует кадр асинхронно, игра не ждёт его.</li>
 *   <li>Частота выходного видео постоянная: если игра рисует медленнее — кадр повторяется,
 *       если быстрее — лишние кадры пропускаются.</li>
 *   <li>Кодирование и запись на диск — в отдельном потоке; если он не успевает, кадры отбрасываются
 *       (счётчик {@link #dropped()}), игра не тормозит.</li>
 * </ul>
 * Методы {@link #capture} и {@link #release} вызываются только из потока рендера (с активным контекстом OpenGL).
 */
public final class Recorder {
    private static final Job STOP = new Job(null, 0);
    private record Job(byte[] data, int repeat) {}

    private final int srcW, srcH, width, height, fps, frameBytes, maxBuffers;
    private int scaleFbo, scaleRbo;
    private final VideoSink sink;
    private final int[] pbo = new int[2];
    private final long[] pboTime = new long[2];
    private final boolean[] pboFull = new boolean[2];
    private final BlockingQueue<byte[]> free;
    private final BlockingQueue<Job> jobs = new ArrayBlockingQueue<>(64);
    private final Thread worker;

    private int cur;
    private int allocated;
    private long startNs = -1, lastCaptureNs = Long.MIN_VALUE, emitted;
    private volatile long dropped;
    private volatile String error;
    private volatile boolean finished;
    private volatile boolean resized;
    private boolean released;

    /**
     * @param srcW,srcH размер окна (главного фреймбуфера)
     * @param width,height размер видео (≤ окна), кадр уменьшается на GPU
     */
    public Recorder(int srcW, int srcH, int width, int height, int fps, VideoSink sink) {
        this.srcW = srcW;
        this.srcH = srcH;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.sink = sink;
        this.frameBytes = width * height * 4;
        this.maxBuffers = (int) Math.max(3, Math.min(12, (320L << 20) / frameBytes));
        this.free = new ArrayBlockingQueue<>(maxBuffers);

        for (int i = 0; i < 2; i++) {
            pbo[i] = GL15.glGenBuffers();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) frameBytes, GL15.GL_STREAM_READ);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);

        if (width != srcW || height != srcH) {
            scaleFbo = GL30.glGenFramebuffers();
            scaleRbo = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, scaleRbo);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL11.GL_RGBA8, width, height);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaleFbo);
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RENDERBUFFER, scaleRbo);
        }

        worker = new Thread(this::run, "OCL-Replay-Encoder");
        worker.setDaemon(true);
        worker.start();
    }

    public int srcWidth() { return srcW; }
    public int width() { return width; }
    public int height() { return height; }
    public int fps() { return fps; }
    public long dropped() { return dropped; }
    public String error() { return error; }
    public boolean failed() { return error != null; }
    /** Размер окна изменился после старта — запись нужно остановить. */
    public boolean resized() { return resized; }
    public VideoSink sink() { return sink; }

    /** Сколько кадров выходного видео уже поставлено в очередь на запись. */
    public long framesEmitted() { return emitted; }

    /** Сколько кадров видео должно быть к моменту now (целое, округление вверх). */
    public static long framesDue(long startNs, long nowNs, int fps) {
        if (nowNs <= startNs) return 0;
        return (long) Math.ceil((nowNs - startNs) * (double) fps / 1_000_000_000.0);
    }

    // ------------------------------------------------------------------ поток рендера

    /** Снимает текущий кадр. Вызывать после того, как кадр полностью нарисован в главном фреймбуфере. */
    public void capture(int fbWidth, int fbHeight, int mainFbo) {
        if (released || error != null) return;
        if (fbWidth != srcW || fbHeight != srcH) { resized = true; return; }
        long now = System.nanoTime();
        if (startNs < 0) startNs = now;
        long interval = 1_000_000_000L / fps;
        if (lastCaptureNs != Long.MIN_VALUE && now - lastCaptureNs < interval / 2) return; // игра рисует намного чаще
        lastCaptureNs = now;

        int prev = 1 - cur;
        // 0) при необходимости уменьшаем кадр на видеокарте
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainFbo);
        if (scaleFbo != 0) {
            boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            if (scissor) GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scaleFbo);
            GL30.glBlitFramebuffer(0, 0, srcW, srcH, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scaleFbo);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }

        // 1) просим GPU скопировать кадр в PBO (асинхронно)
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[cur]);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        pboTime[cur] = now;
        pboFull[cur] = true;

        // 2) забираем прошлый кадр, он уже скопирован
        if (pboFull[prev]) {
            long due = framesDue(startNs, now, fps);
            int repeat = (int) Math.min(Integer.MAX_VALUE, due - emitted);
            if (repeat > 0) {
                byte[] buf = free.poll();
                if (buf == null && allocated < maxBuffers) { buf = new byte[frameBytes]; allocated++; }
                if (buf == null) {
                    dropped++; // кодировщик не успевает: пропустили, следующий кадр повторится дольше
                } else {
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[prev]);
                    ByteBuffer mapped = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY);
                    if (mapped == null) {
                        free.offer(buf);
                        dropped++;
                    } else {
                        mapped.get(buf, 0, frameBytes);
                        GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
                        if (jobs.offer(new Job(buf, repeat))) {
                            emitted = due;
                        } else {
                            free.offer(buf);
                            dropped++;
                        }
                    }
                }
            }
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, mainFbo); // возвращаем игре её фреймбуфер
        cur = prev;
    }

    /** Освобождает ресурсы OpenGL (только из потока рендера). */
    public void release() {
        if (released) return;
        released = true;
        for (int b : pbo) if (b != 0) GL15.glDeleteBuffers(b);
        if (scaleFbo != 0) GL30.glDeleteFramebuffers(scaleFbo);
        if (scaleRbo != 0) GL30.glDeleteRenderbuffers(scaleRbo);
        scaleFbo = scaleRbo = 0;
    }

    // ------------------------------------------------------------------ завершение

    /**
     * Просит поток записи дописать файл и закрыть его. Не блокирует; по завершении вызывается {@code onDone}
     * (из потока записи) с текстом ошибки или null.
     */
    public void finish(java.util.function.Consumer<String> onDone) {
        release();
        Thread t = new Thread(() -> {
            try {
                jobs.put(STOP);
                worker.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            onDone.accept(error);
        }, "OCL-Replay-Finish");
        t.setDaemon(false); // не даём JVM оборвать запись файла при выходе из игры
        t.start();
    }

    private void run() {
        try {
            while (true) {
                Job j = jobs.take();
                if (j == STOP) break;
                try {
                    if (error == null) sink.accept(j.data, j.repeat);
                } catch (IOException | RuntimeException e) {
                    if (error == null) error = e.getMessage() == null ? e.toString() : e.getMessage();
                } finally {
                    free.offer(j.data);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                sink.close();
            } catch (IOException | RuntimeException e) {
                if (error == null) error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            finished = true;
        }
    }

    public boolean isFinished() { return finished; }
}
