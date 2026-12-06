package dev.ocl.client.util;

/**
 * Статус подключения клиента к серверу OCL. Показывается в шапке меню: зелёный «Онлайн» / красный «Оффлайн».
 * СЕЙЧАС ЗАГЛУШКА: всегда онлайн. Когда появится сервер — достаточно вызывать {@link #setOnline(boolean)}
 * из кода подключения (успешно подключились → true, соединение потеряно / не вышло → false).
 */
public final class ServerStatus {
    private static volatile boolean online = true;

    private ServerStatus() {}

    public static boolean isOnline() { return online; }

    public static void setOnline(boolean value) { online = value; }
}
