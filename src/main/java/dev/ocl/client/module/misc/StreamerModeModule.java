package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;

/**
 * Прячет свой ник и адрес сервера во всём тексте игры (HUD, таб, скорборд, чат, ники над головами).
 * Замена идёт по глобальному пути отрисовки текста и сохраняет длину строки.
 */
public class StreamerModeModule extends Module {
    public static StreamerModeModule INSTANCE;

    private final BoolSetting hideNick = add(new BoolSetting("Скрывать мой ник", true));
    private final BoolSetting hideIp = add(new BoolSetting("Скрывать IP сервера", true));
    private final ModeSetting mask = add(new ModeSetting("Символ", "*", "*", "#", "•", "?"));

    private String nick, addr, host;
    private long refreshed;

    public StreamerModeModule() {
        super("Streamer mode", "Скрывает ник и IP сервера на экране", Category.UTIL);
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

    /** Вызывается из миксина TextVisitFactory для каждой отображаемой строки. */
    public static String mask(String s) {
        StreamerModeModule m = INSTANCE;
        if (m == null || !m.isEnabled() || s == null || s.length() < 3) return s;
        m.refresh();
        char mc = m.mask.get().charAt(0);
        char[] out = null;
        out = m.replace(s, out, m.addr, false, mc);
        out = m.replace(s, out, m.host, false, mc);
        out = m.replace(s, out, m.nick, true, mc);
        return out == null ? s : new String(out);
    }

    private char[] replace(String s, char[] out, String t, boolean word, char mc) {
        if (t == null || t.isEmpty() || s.length() < t.length()) return out;
        int i = 0;
        while (i <= s.length() - t.length()) {
            if (s.regionMatches(true, i, t, 0, t.length())) {
                boolean ok = true;
                if (word) {
                    if (i > 0 && isWord(s.charAt(i - 1))) ok = false;
                    int e = i + t.length();
                    if (e < s.length() && isWord(s.charAt(e))) ok = false;
                }
                if (ok) {
                    if (out == null) out = s.toCharArray();
                    for (int k = i; k < i + t.length(); k++) out[k] = mc;
                    i += t.length();
                    continue;
                }
            }
            i++;
        }
        return out;
    }

    private static boolean isWord(char c) { return Character.isLetterOrDigit(c) || c == '_'; }
}
