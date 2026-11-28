package dev.ocl.client.module.misc;

import com.google.gson.JsonObject;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.DiscordIpc;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.network.ServerInfo;

import java.util.Objects;

/**
 * Discord Rich Presence: в профиле Discord показывает «Играет в OCL-Client» + где игрок сейчас.
 * Нужен Client ID приложения Discord с названием OCL-Client (discord.com/developers → New Application):
 * вписать в config/oclclient/discord.json → "clientId". Файл создаётся при первом запуске.
 */
public class DiscordRpcModule extends Module {
    private static final String FILE = "discord.json";

    private static final class Cfg {
        String clientId = "";
        String largeImage = "ocl_logo";
        String largeText = "OCL-Client";
    }

    private final BoolSetting showServer = add(new BoolSetting("Показывать сервер", true));
    private final BoolSetting showTime = add(new BoolSetting("Показывать время игры", true));

    private Cfg cfg;
    private Thread worker;
    private volatile boolean running;
    private volatile String details = "Играет в OCL-Client";
    private volatile String state = "";
    private volatile boolean useTime = true;
    private final long startedAt = System.currentTimeMillis() / 1000;
    private int tick;
    private boolean warned;

    public DiscordRpcModule() {
        super("Discord RPC", "Показывает в Discord, что ты играешь в OCL-Client (нужен Client ID в config/oclclient/discord.json)", Category.UTIL);
    }

    @Override
    public void onEnable() {
        cfg = DataStore.load(FILE, Cfg.class, new Cfg());
        if (cfg.clientId == null) cfg.clientId = "";
        DataStore.save(FILE, cfg); // создаёт файл с полями для заполнения
        if (cfg.clientId.isBlank()) {
            if (!warned) Toasts.push("Discord RPC: впиши clientId в config/oclclient/discord.json");
            warned = true;
            return;
        }
        start();
    }

    @Override public void onDisable() { stop(); }

    public void shutdown() { stop(); }

    private void start() {
        if (running) return;
        running = true;
        worker = new Thread(this::loop, "OCL-DiscordRPC");
        worker.setDaemon(true);
        worker.start();
    }

    private void stop() {
        running = false;
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
    }

    @Override
    public void onTick() {
        if (++tick % 20 != 0) return;
        compute();
    }

    private void compute() {
        useTime = showTime.get();
        details = "Играет в OCL-Client";
        if (mc.world == null) { state = "В главном меню"; return; }
        ServerInfo si = mc.getCurrentServerEntry();
        if (mc.isInSingleplayer()) state = "Одиночная игра";
        else if (si != null && showServer.get()) state = "Сервер: " + StreamerModeModule.mask(si.address);
        else state = "Играет по сети";
    }

    private JsonObject activity() {
        JsonObject a = new JsonObject();
        a.addProperty("details", details);
        if (!state.isEmpty()) a.addProperty("state", state);
        if (useTime) {
            JsonObject ts = new JsonObject();
            ts.addProperty("start", startedAt);
            a.add("timestamps", ts);
        }
        if (cfg.largeImage != null && !cfg.largeImage.isBlank()) {
            JsonObject as = new JsonObject();
            as.addProperty("large_image", cfg.largeImage);
            as.addProperty("large_text", cfg.largeText == null ? "OCL-Client" : cfg.largeText);
            a.add("assets", as);
        }
        return a;
    }

    /** Фоновый поток: подключается к Discord, отправляет статус не чаще раза в 15 секунд и только при изменении. */
    private void loop() {
        DiscordIpc ipc = new DiscordIpc();
        String lastSent = null;
        try {
            while (running) {
                try {
                    if (!ipc.connected()) {
                        if (!ipc.connect(cfg.clientId.trim())) { Thread.sleep(10_000); continue; }
                        lastSent = null;
                    }
                    JsonObject a = activity();
                    String s = a.toString();
                    if (!Objects.equals(s, lastSent)) {
                        ipc.setActivity(a);
                        lastSent = s;
                    }
                    Thread.sleep(15_000);
                } catch (InterruptedException e) {
                    break;
                } catch (Throwable t) {
                    ipc.close(); // Discord закрыли — попробуем снова позже
                    try { Thread.sleep(10_000); } catch (InterruptedException e) { break; }
                }
            }
            try { if (ipc.connected()) ipc.setActivity(null); } catch (Throwable ignored) {}
        } finally {
            ipc.close();
        }
    }
}
