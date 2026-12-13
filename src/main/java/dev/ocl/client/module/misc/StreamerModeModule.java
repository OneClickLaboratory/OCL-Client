package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.mixin.extra.ChatHudInvoker;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.TextSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Style;

/**
 * Прячет свой ник и адрес сервера во всём тексте игры (HUD, таб, скорборд, чат, ники над головами).
 * Замена идёт по глобальному пути отрисовки текста и сохраняет длину строки.
 */
public class StreamerModeModule extends Module {
    public static StreamerModeModule INSTANCE;

    private final BoolSetting hideNick = add(new BoolSetting("Скрывать мой ник", true));
    private final BoolSetting hideIp = add(new BoolSetting("Скрывать IP сервера", true));
    private final TextSetting alias = add(new TextSetting("Псевдоним вместо ника (пусто — символы)", "Streamer", 16));
    private final BoolSetting hideCoords = add(new BoolSetting("Скрывать координаты (F3 и HUD «Координаты»)", true));
    private final BoolSetting maskPasswords = add(new BoolSetting("Прятать пароль при вводе /login, /register и похожих", true));
    private final ModeSetting mask = add(new ModeSetting("Символ", "*", "*", "#", "•", "?"));

    // ---- размытие чата ----
    private final BoolSetting blurChat = add(new BoolSetting("Размывать чат", false));
    private final ModeSetting blurStyle = add(new ModeSetting("Вид размытия чата", "Гаусс", "Гаусс", "Шум", "Блоки"));
    private final NumberSetting blurStrength = add(new NumberSetting("Сила размытия (Гаусс)", 1.5, 0.5, 4.0, 0.25));
    private final BoolSetting blurReveal = add(new BoolSetting("Показывать чат, пока открыто поле ввода", true));
    private final KeybindSetting blurKey = add(new KeybindSetting("Клавиша: подсмотреть чат (удерживать)", KeybindSetting.NONE));

    /** true только пока игра строит строки чата (ставит ChatMessagesBlurMixin) — размытие не должно задевать остальной текст. */
    public static boolean buildingChat;
    private boolean blurState;

    private String nick, addr, host;
    private long refreshed;

    public StreamerModeModule() {
        super("Streamer mode", "Скрывает ник, координаты, IP сервера и пароли на экране для стрима или записи", Category.UTIL);
        INSTANCE = this;
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        if (now - refreshed < 500) return;
        refreshed = now;
        MinecraftClient c = MinecraftClient.getInstance();
        nick = hideNick.get() && c.getSession() != null ? c.getSession().getUsername() : null;
        if (nick != null && nick.length() < 3) nick = null;
        addr = null;
        host = null;
        ServerInfo si = c.getCurrentServerEntry();
        if (hideIp.get() && si != null && si.address != null && !si.address.isEmpty()) {
            addr = si.address;
            int colon = addr.lastIndexOf(':');
            host = colon > 0 ? addr.substring(0, colon) : null;
        }
    }

    @Override
    public void onTick() {
        boolean now = blurChat.get() && !revealed();
        if (now != blurState) { blurState = now; refreshChat(); }
    }

    @Override
    public void onDisable() {
        if (blurState) { blurState = false; refreshChat(); }
    }

    private boolean revealed() {
        if (blurReveal.get() && mc.currentScreen instanceof ChatScreen) return true;
        return blurKey.get() >= 0 && mc.getWindow() != null && blurKey.isDown(mc.getWindow().getHandle());
    }

    /** Перестраивает строки чата: уже показанные сообщения тоже размываются / снова читаются. */
    private void refreshChat() {
        if (mc.inGameHud == null) return;
        try {
            ((ChatHudInvoker) mc.inGameHud.getChatHud()).ocl$refresh();
        } catch (Throwable ignored) {}
    }

    /** Гауссово размытие чата активно прямо сейчас (рисует ChatBlur в overlay 1.21.11). */
    public static boolean gaussActive() {
        StreamerModeModule m = INSTANCE;
        return m != null && m.isEnabled() && m.blurState && m.blurStyle.is("Гаусс");
    }

    /** Шаг сетки гаусса в пикселях чата. */
    public static float gaussSpread() {
        StreamerModeModule m = INSTANCE;
        return m == null ? 1.5f : (float) m.blurStrength.get();
    }

    /** Стиль для текста чата: в режиме «Шум» буквы превращаются в бегущий шум (§k), длина слов сохраняется. */
    public static Style blurStyle(Style s) {
        StreamerModeModule m = INSTANCE;
        if (s == null || !buildingChat || m == null || !m.isEnabled() || !m.blurState || !m.blurStyle.is("Шум")) return s;
        return s.withObfuscated(true);
    }

    private static String blocks(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§' && i + 1 < s.length()) { sb.append(c).append(s.charAt(i + 1)); i++; continue; } // коды цвета не трогаем
            sb.append(Character.isWhitespace(c) ? c : '▒');
        }
        return sb.toString();
    }

    private static final String[] COORD_PREFIXES = {"XYZ: ", "Block: ", "Chunk: "};
    private static final java.util.Set<String> PASSWORD_CMDS = java.util.Set.of(
            "login", "l", "log", "register", "reg", "changepassword", "changepass", "cp", "unregister", "passwd");

    /** Вызывается из миксина TextVisitFactory для каждой отображаемой строки. */
    public static String mask(String s) {
        StreamerModeModule m = INSTANCE;
        if (m == null || !m.isEnabled() || s == null) return s;
        String out = s.length() < 3 ? s : m.maskIdentity(s);
        if (buildingChat && m.blurState && m.blurStyle.is("Блоки")) out = blocks(out);
        return out;
    }

    private String maskIdentity(String s) {
        StreamerModeModule m = this;
        m.refresh();
        String out = s;
        if (m.hideCoords.get()) {
            for (String p : COORD_PREFIXES) {
                if (out.startsWith(p)) { out = p + "*** *** ***"; break; }
            }
        }
        char mc = m.mask.get().charAt(0);
        out = m.replace(out, m.addr, false, mc, null);
        out = m.replace(out, m.host, false, mc, null);
        String al = m.alias.get().trim();
        out = m.replace(out, m.nick, true, mc, al.isEmpty() ? null : al);
        return out;
    }

    /**
     * Строка в поле чата: пароль после /login, /register и т.п. рисуется звёздочками.
     * full — весь текст поля, shown — видимая часть, first — индекс её первого символа. null — маскировать нечего.
     */
    public static String maskPassword(String full, String shown, int first) {
        StreamerModeModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.maskPasswords.get() || full == null || shown == null) return null;
        if (!full.startsWith("/")) return null;
        int sp = full.indexOf(' ');
        if (sp < 0) return null;
        String cmd = full.substring(1, sp).toLowerCase(java.util.Locale.ROOT);
        int ns = cmd.indexOf(':');
        if (ns >= 0) cmd = cmd.substring(ns + 1);
        if (!PASSWORD_CMDS.contains(cmd)) return null;
        char mc = m.mask.get().charAt(0);
        char[] out = shown.toCharArray();
        for (int i = 0; i < out.length; i++) {
            if (first + i > sp && out[i] != ' ') out[i] = mc;
        }
        return new String(out);
    }

    /** Заменяет все вхождения t: псевдонимом (если задан) или символами той же длины. */
    private String replace(String s, String t, boolean word, char mc, String repl) {
        if (t == null || t.isEmpty() || s.length() < t.length()) return s;
        StringBuilder sb = null;
        int i = 0, last = 0;
        while (i <= s.length() - t.length()) {
            if (s.regionMatches(true, i, t, 0, t.length())) {
                boolean ok = true;
                if (word) {
                    if (i > 0 && isWord(s.charAt(i - 1))) ok = false;
                    int e = i + t.length();
                    if (e < s.length() && isWord(s.charAt(e))) ok = false;
                }
                if (ok) {
                    if (sb == null) sb = new StringBuilder();
                    sb.append(s, last, i);
                    if (repl != null) sb.append(repl);
                    else for (int k = 0; k < t.length(); k++) sb.append(mc);
                    i += t.length();
                    last = i;
                    continue;
                }
            }
            i++;
        }
        if (sb == null) return s;
        sb.append(s, last, s.length());
        return sb.toString();
    }

    private static boolean isWord(char c) { return Character.isLetterOrDigit(c) || c == '_'; }
}
