package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Chat Corrector: исправляет команды, случайно набранные в русской раскладке.
 * Любое сообщение, начинающееся с точки, считается командой:
 * .ызфцт -> /spawn, .рги -> /hub. Также чинит команды через / (/ызфцт -> /spawn).
 */
public class ChatCorrectorModule extends Module {
    public static ChatCorrectorModule INSTANCE;

    private static final Map<Character, Character> RU_TO_EN = new HashMap<>();

    static {
        String ru = "йцукенгшщзхъфывапролджэячсмитьбюё";
        String en = "qwertyuiop[]asdfghjkl;'zxcvbnm,.`";
        for (int i = 0; i < ru.length() && i < en.length(); i++) {
            RU_TO_EN.put(ru.charAt(i), en.charAt(i));
        }
    }

    private final BoolSetting dotCommands = add(new BoolSetting("Команды через . (заменять на /)", true));
    private final BoolSetting slashCommands = add(new BoolSetting("Исправлять команды / в русской раскладке", true));
    private final BoolSetting notify = add(new BoolSetting("Показывать исправление", true));

    public ChatCorrectorModule() {
        super("Chat Corrector",
                "Исправляет команды, набранные в русской раскладке: .ызфцт → /spawn, .рги → /hub и любые другие с точкой",
                Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
    }

    /**
     * Исправляет введённое в чат сообщение.
     *
     * @return исправленную команду (начинается с "/") или null, если менять ничего не нужно.
     */
    public String correctInput(String message) {
        if (message == null || message.isEmpty()) return null;
        String normalized = message.trim();
        if (normalized.isEmpty()) return null;

        if (normalized.startsWith(".") && dotCommands.get()) {
            if (normalized.length() == 1) return null;
            String body = normalized.substring(1).trim();
            if (body.isEmpty()) return null;
            String converted = convertCommandToken(body);
            String result = "/" + converted;
            if (result.equals(normalized)) return null;
            return result;
        }

        if (normalized.startsWith("/") && slashCommands.get()) {
            if (normalized.length() == 1) return null;
            String body = normalized.substring(1);
            String converted = convertCommandToken(body);
            String result = "/" + converted;
            if (result.equals(normalized)) return null;
            return result;
        }
        return null;
    }

    /** Переводит только название команды (до первого пробела) из русской раскладки в английскую. */
    private static String convertCommandToken(String body) {
        int space = indexOfWhitespace(body);
        String token = space < 0 ? body : body.substring(0, space);
        String rest = space < 0 ? "" : body.substring(space);
        return convertRuToEn(token) + rest;
    }

    private static int indexOfWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return i;
        }
        return -1;
    }

    public static String convertRuToEn(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            char lower = Character.toLowerCase(current);
            Character mapped = RU_TO_EN.get(lower);
            if (mapped == null) {
                result.append(current);
            } else if (Character.isUpperCase(current)) {
                result.append(Character.toUpperCase(mapped));
            } else {
                result.append(mapped);
            }
        }
        return result.toString();
    }

    public void showCorrection(String from, String to) {
        if (!notify.get()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        mc.player.sendMessage(Text.literal("Chat Corrector: ")
                .formatted(Formatting.GRAY)
                .append(Text.literal(from).formatted(Formatting.RED))
                .append(Text.literal(" -> ").formatted(Formatting.DARK_GRAY))
                .append(Text.literal(to).formatted(Formatting.GREEN)), false);
    }
}
