package dev.ocl.client.module.misc;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.gui.RowsEditorScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.DataStore;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Чат+: время, склейка повторов, подсветка ника, игнор-лист и фильтр спама. Вызывается из миксина ChatHud. */
public class ChatToolsModule extends Module {
    public static ChatToolsModule INSTANCE;

    public static class Data {
        public List<String[]> ignore = new ArrayList<>();
        public List<String[]> spam = new ArrayList<>();
    }

    private static final Pattern LINK = Pattern.compile("(?i)(https?://|www\\.|\\b[a-z0-9-]+\\.(com|ru|net|org|gg|xyz|io|me)\\b)");
    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("HH:mm");

    private final BoolSetting timestamps = add(new BoolSetting("Время сообщений", true));
    private final ModeSetting tsMode = add(new ModeSetting("Формат времени", "ЧЧ:мм:сс", "ЧЧ:мм:сс", "ЧЧ:мм"));
    private final BoolSetting stack = add(new BoolSetting("Склеивать одинаковые", true));
    private final NumberSetting stackWindow = add(new NumberSetting("Окно склейки (с)", 60, 5, 600, 5));
    private final BoolSetting highlight = add(new BoolSetting("Подсвечивать мой ник", true));
    private final BoolSetting ignoreOn = add(new BoolSetting("Игнор-лист", true));
    private final BoolSetting spamOn = add(new BoolSetting("Фильтр спама", true));
    private final BoolSetting blockLinks = add(new BoolSetting("Скрывать ссылки/рекламу", false));
    private final BoolSetting blockCaps = add(new BoolSetting("Скрывать КРИК (CAPS)", false));

    private Data data;
    private String lastPlain;
    private long lastTime;
    private int lastCount;

    public ChatToolsModule() {
        super("Чат+", "Время, склейка, подсветка ника, игнор и антиспам", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
        data = DataStore.load("chat.json", new TypeToken<Data>() {}.getType(), new Data());
        if (data.ignore == null) data.ignore = new ArrayList<>();
        if (data.spam == null) data.spam = new ArrayList<>();
        add(new ButtonSetting("Игнор-лист…", () -> mc.setScreen(new RowsEditorScreen(mc.currentScreen, "Игнор-лист",
                "Ники игроков, чьи сообщения скрываются", new String[]{"Ник"}, data.ignore, this::save))));
        add(new ButtonSetting("Спам-фразы…", () -> mc.setScreen(new RowsEditorScreen(mc.currentScreen, "Спам-фразы",
                "Сообщения с этими фразами скрываются (без учёта регистра)", new String[]{"Фраза"}, data.spam, this::save))));
    }

    private void save() { DataStore.save("chat.json", data); }

    /** @return null — сообщение нужно скрыть. */
    public Text filter(Text text) {
        String plain = text.getString();
        if (ignoreOn.get() && isIgnored(plain)) return null;
        if (spamOn.get() && isSpam(plain)) return null;
        if (highlight.get()) text = highlightNick(text, plain);
        return text;
    }

    private boolean isIgnored(String plain) {
        String sender = ChatUtil.senderPart(plain);
        if (sender.isEmpty()) return false;
        for (String[] r : data.ignore) {
            if (r.length > 0 && r[0] != null && !r[0].isBlank() && ChatUtil.containsWord(sender, r[0].trim())) return true;
        }
        return false;
    }

    private boolean isSpam(String plain) {
        if (ChatUtil.isOwn(plain)) return false;
        String lower = plain.toLowerCase(Locale.ROOT);
        for (String[] r : data.spam) {
            if (r.length > 0 && r[0] != null && !r[0].isBlank() && lower.contains(r[0].toLowerCase(Locale.ROOT))) return true;
        }
        if (blockLinks.get() && LINK.matcher(plain).find()) return true;
        if (blockCaps.get()) {
            int letters = 0, upper = 0;
            for (int i = 0; i < plain.length(); i++) {
                char c = plain.charAt(i);
                if (Character.isLetter(c)) { letters++; if (Character.isUpperCase(c)) upper++; }
            }
            if (letters >= 14 && upper * 10 >= letters * 7) return true;
        }
        return false;
    }

    private Text highlightNick(Text text, String plain) {
        String me = ChatUtil.myName();
        if (me == null || me.isEmpty() || !plain.toLowerCase(Locale.ROOT).contains(me.toLowerCase(Locale.ROOT))) return text;
        if (ChatUtil.isOwn(plain)) return text;
        Pattern p = Pattern.compile("(?i)(?<![\\w])" + Pattern.quote(me) + "(?![\\w])");
        MutableText out = Text.empty();
        text.visit((style, s) -> {
            Matcher m = p.matcher(s);
            int last = 0;
            while (m.find()) {
                if (m.start() > last) out.append(Text.literal(s.substring(last, m.start())).setStyle(style));
                out.append(Text.literal(m.group()).setStyle(style.withColor(Formatting.GOLD).withBold(true)));
                last = m.end();
            }
            if (last < s.length()) out.append(Text.literal(s.substring(last)).setStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /** Сколько раз подряд повторилось это сообщение (1 — новое). */
    public int nextCount(String plain) {
        long now = System.currentTimeMillis();
        if (stack.get() && lastPlain != null && plain.equals(lastPlain) && now - lastTime < stackWindow.get() * 1000) {
            lastCount++;
        } else {
            lastCount = 1;
        }
        lastPlain = plain;
        lastTime = now;
        return lastCount;
    }

    public void resetStack() { lastCount = 1; }

    public Text decorate(Text t, int count) {
        MutableText out = Text.empty();
        if (timestamps.get()) {
            DateTimeFormatter f = tsMode.is("ЧЧ:мм") ? SHORT : FULL;
            out.append(Text.literal("[" + f.format(LocalTime.now()) + "] ").formatted(Formatting.GRAY));
        }
        out.append(t);
        if (count > 1) out.append(Text.literal(" (x" + count + ")").formatted(Formatting.GRAY));
        return out;
    }
}
