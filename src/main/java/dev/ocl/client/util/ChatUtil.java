package dev.ocl.client.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.util.regex.Pattern;

public final class ChatUtil {
    private ChatUtil() {}

    public static String myName() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.getSession() == null ? null : mc.getSession().getUsername();
    }

    /** Локальное сообщение только для тебя. */
    public static void info(String msg) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud != null) mc.inGameHud.getChatHud().addMessage(Text.literal(msg));
    }

    public static boolean containsWord(String s, String word) {
        if (s == null || word == null || word.isEmpty()) return false;
        return Pattern.compile("(?i)(?<![\\w])" + Pattern.quote(word) + "(?![\\w])").matcher(s).find();
    }

    /** Часть сообщения до первого ':' '>' или '»' — там обычно ранг и ник отправителя. */
    public static String senderPart(String plain) {
        String p = plain.length() > 90 ? plain.substring(0, 90) : plain;
        int cut = -1;
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (c == ':' || c == '>' || c == '»') { cut = i; break; }
        }
        return cut < 0 ? "" : p.substring(0, cut);
    }

    public static boolean isOwn(String plain) {
        String me = myName();
        return me != null && containsWord(senderPart(plain), me);
    }
}
