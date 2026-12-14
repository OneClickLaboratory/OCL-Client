package dev.ocl.client.module.misc;

import dev.ocl.client.config.AutoConfig;
import dev.ocl.client.gui.AutoLoginScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Автовход на серверы с паролем (AuthMe и похожие плагины).
 * Пароль запоминается для адреса сервера и вводится сам после подключения.
 * Если сервер снова просит войти, команда повторяется — с ограничением попыток,
 * чтобы не спамить чат.
 */
public class AutoLoginModule extends Module {
    public static AutoLoginModule INSTANCE;

    private static final Pattern PROMPT = Pattern.compile(
            "(?iu)(/login\\b|/l\\b|/reg\\b|/register\\b|введите\\s+(пароль|/l|/login)|"
                    + "авториз|зарегистрир|войдите|вход\\s+в\\s+(игру|аккаунт)|пароль\\s*[:：]|"
                    + "please\\s+(log\\s*in|login)|type\\s+[/]?login|password\\s*[:：])");
    private static final Pattern SUCCESS = Pattern.compile(
            "(?iu)(успешн\\w*\\s+(вход|авториз)|вход\\s+выполнен|вы\\s+вошли|авторизован\\w*|"
                    + "logged\\s+in|login\\s+successful|successfully\\s+logged)");

    private final NumberSetting delay = add(new NumberSetting("Задержка после входа (тиков)", 40, 0, 200, 1));
    private final TextSetting command = add(new TextSetting("Команда", "/l {password}", 64));
    private final BoolSetting retry = add(new BoolSetting("Повторять, если сервер снова просит вход", true));
    private final NumberSetting retryDelay = add(new NumberSetting("Повтор через (сек)", 6, 1, 60, 1));
    private final ButtonSetting passwords = add(new ButtonSetting("Пароли серверов…", this::openScreen));

    private String joinedKey;
    private String password;
    private long tick;
    private long sendAt = -1;
    private long retryAt = -1;
    private int attempts;
    private long retryCooldownUntil;

    public AutoLoginModule() {
        super("Автовход по паролю", "Запоминает пароль сервера и сам вводит /l пароль после входа; повторяет, если сервер просит войти снова",
                Category.UTIL);
        INSTANCE = this;
    }

    @Override
    public void onDisable() {
        sendAt = -1;
        retryAt = -1;
    }

    @Override
    public void onEnable() {
        if (joinedKey != null && password != null && attempts == 0) sendAt = tick + delay.getInt();
    }

    // ------------------------------------------------------------------ события

    /** Вызывается из OCLClient после подключения к серверу. */
    public static void onJoinEvent() {
        AutoLoginModule m = INSTANCE;
        if (m != null) m.onJoin();
    }

    /** Вызывается из OCLClient при выходе с сервера. */
    public static void onLeaveEvent() {
        AutoLoginModule m = INSTANCE;
        if (m != null) m.onLeave();
    }

    /** Вызывается из ChatHudMixin: по тексту сообщения сервера решаем, не пора ли повторить вход. */
    public static void onChat(String message) {
        AutoLoginModule m = INSTANCE;
        if (m != null) m.handleChat(message);
    }

    private void onJoin() {
        joinedKey = currentServerKey();
        password = joinedKey == null ? null : AutoLoginStore.get(joinedKey);
        attempts = 0;
        retryAt = -1;
        sendAt = -1;
        retryCooldownUntil = 0;
        if (isEnabled() && password != null && !password.isEmpty()) sendAt = tick + delay.getInt();
    }

    private void onLeave() {
        joinedKey = null;
        password = null;
        sendAt = -1;
        retryAt = -1;
        attempts = 0;
        retryCooldownUntil = 0;
    }

    @Override
    public void onTick() {
        tick++;
        if (joinedKey == null || mc.player == null || mc.getNetworkHandler() == null) return;
        if (!isEnabled()) return;
        if (password == null || password.isEmpty()) password = AutoLoginStore.get(joinedKey);
        if (password == null || password.isEmpty()) return;
        if (sendAt >= 0 && tick >= sendAt) {
            sendAt = -1;
            sendPassword();
        } else if (retryAt >= 0 && tick >= retryAt) {
            retryAt = -1;
            sendPassword();
        }
    }

    private void handleChat(String message) {
        if (message == null || joinedKey == null) return;
        String text = message.toLowerCase(Locale.ROOT);
        if (SUCCESS.matcher(text).find()) {
            password = null;
            sendAt = -1;
            retryAt = -1;
            return;
        }
        if (!isEnabled() || !retry.get() || password == null || password.isEmpty()) return;
        if (attempts >= 5 || !PROMPT.matcher(text).find()) return;
        long now = System.currentTimeMillis();
        if (now < retryCooldownUntil) return;
        retryCooldownUntil = now + 4000L;
        retryAt = tick + retryDelay.getInt() * 20L;
    }

    // ------------------------------------------------------------------ вход

    /** Адрес сервера, к которому мы подключены сейчас (или null). */
    public static String currentServerKey() {
        MinecraftClient mc = MinecraftClient.getInstance();
        ServerInfo si = mc.getCurrentServerEntry();
        return si == null ? null : AutoConfig.keyOf(si);
    }

    /** Кнопка «Войти сейчас» в окне паролей. */
    public static void loginNow() {
        AutoLoginModule m = INSTANCE;
        if (m == null) return;
        String key = currentServerKey();
        if (key == null) {
            Toasts.push("Сначала подключись к серверу");
            return;
        }
        String pass = AutoLoginStore.get(key);
        if (pass == null || pass.isEmpty()) {
            Toasts.push("Для этого сервера пароль не сохранён");
            return;
        }
        m.joinedKey = key;
        m.password = pass;
        m.attempts = 0;
        m.retryAt = -1;
        m.sendAt = -1;
        m.sendPassword();
    }

    private void sendPassword() {
        if (mc.player == null || mc.getNetworkHandler() == null || password == null || password.isEmpty()) return;
        String cmd = command.get().trim();
        if (cmd.isEmpty()) cmd = "/l {password}";
        if (cmd.contains("{password}")) cmd = cmd.replace("{password}", password);
        else cmd = cmd + " " + password;
        while (cmd.startsWith("/")) cmd = cmd.substring(1).trim();
        if (cmd.isEmpty()) return;
        attempts++;
        mc.getNetworkHandler().sendChatCommand(cmd);
    }

    private void openScreen() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(new AutoLoginScreen(mc.currentScreen));
    }
}
