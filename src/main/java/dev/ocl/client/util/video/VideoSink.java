package dev.ocl.client.util.video;

import java.io.IOException;

/** Приёмник кадров записи. Все методы вызываются из потока записи, не из потока рендера. */
public interface VideoSink {
    /**
     * Кадр RGBA, строки снизу вверх (как отдаёт OpenGL), размер = ширина*высота*4 исходного кадра.
     * Кадр нужно записать {@code repeat} раз подряд (так выдерживается постоянная частота кадров).
     */
    void accept(byte[] rgba, int repeat) throws IOException;

    /** Дописывает файл и закрывает его. */
    void close() throws IOException;

    /** Сколько байт уже записано на диск (примерно, для индикатора). */
    long bytesWritten();

    /** Имя основного файла для сообщений пользователю. */
    String fileName();
}
