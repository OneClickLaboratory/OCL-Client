package dev.ocl.client.multi;

/** Описание запущенного инстанса OCL Client (хранится в общем файле-heartbeat). */
public final class InstanceInfo {
    public String id = "";
    public String account = "";
    public String instance = "";
    public String gameDir = "";
    public long pid;
    public int port;
    public long started;
    public long heartbeat;
    public boolean inWorld;
    public String controlling = "";
    public String controlledBy = "";
    public String controlledByName = "";

    /** Отображаемое имя инстанса. */
    public String label() {
        if (instance != null && !instance.isEmpty()) return instance;
        if (account != null && !account.isEmpty()) return account;
        return "инстанс";
    }
}
