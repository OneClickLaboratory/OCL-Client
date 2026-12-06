package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.gui.RowsEditorScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.CoordsMenu;
import dev.ocl.client.util.DataStore;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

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
    private final BoolSetting coords = add(new BoolSetting("Расширенные действия над координатами в чате", true));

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
        add(new ButtonSetting("Игнор-лист…", () -> Mc26.setScreen(new RowsEditorScreen(Mc26.screen(), "Игнор-лист",
                "Ники игроков, чьи сообщения скрываются", new String[]{"Ник"}, data.ignore, this::save))));
        add(new ButtonSetting("Спам-фразы…", () -> Mc26.setScreen(new RowsEditorScreen(Mc26.screen(), "Спам-фразы",
                "Сообщения с этими фразами скрываются (без учёта регистра)", new String[]{"Фраза"}, data.spam, this::save))));
    }

    /** Включены ли расширенные действия над координатами (ПКМ-меню, ЛКМ — копирование). */
    public boolean coordActions() { return coords.get(); }

    private void save() { DataStore.save("chat.json", data); }

    /** @return null — сообщение нужно скрыть. */
    public Component filter(Component text) {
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

    private Component highlightNick(Component text, String plain) {
        String me = ChatUtil.myName();
        if (me == null || me.isEmpty() || !plain.toLowerCase(Locale.ROOT).contains(me.toLowerCase(Locale.ROOT))) return text;
        if (ChatUtil.isOwn(plain)) return text;
        Pattern p = Pattern.compile("(?i)(?<![\\w])" + Pattern.quote(me) + "(?![\\w])");
        MutableComponent out = Component.empty();
        text.visit((style, s) -> {
            Matcher m = p.matcher(s);
            int last = 0;
            while (m.find()) {
                if (m.start() > last) out.append(Component.literal(s.substring(last, m.start())).setStyle(style));
                out.append(Component.literal(m.group()).setStyle(style.withColor(ChatFormatting.GOLD).withBold(true)));
                last = m.end();
            }
            if (last < s.length()) out.append(Component.literal(s.substring(last)).setStyle(style));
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

    public Component decorate(Component t, int count) {
        MutableComponent out = Component.empty();
        if (timestamps.get()) {
            DateTimeFormatter f = tsMode.is("ЧЧ:мм") ? SHORT : FULL;
            out.append(Component.literal("[" + f.format(LocalTime.now()) + "] ").withStyle(ChatFormatting.GRAY));
        }
        out.append(coords.get() ? markCoords(t) : t);
        if (count > 1) out.append(Component.literal(" (x" + count + ")").withStyle(ChatFormatting.GRAY));
        return out;
    }

    // ---------- координаты в чате ----------
    private static final class Span {
        final int start, end; final String value;
        Span(int start, int end, String value) { this.start = start; this.end = end; this.value = value; }
    }

    private static int mix(int base, int gray, double k) {
        int r = (int) (((base >> 16) & 255) * (1 - k) + ((gray >> 16) & 255) * k);
        int g = (int) (((base >> 8) & 255) * (1 - k) + ((gray >> 8) & 255) * k);
        int b = (int) ((base & 255) * (1 - k) + (gray & 255) * k);
        return (r << 16) | (g << 8) | b;
    }

    private List<Span> findCoords(String plain) {
        List<Span> spans = new ArrayList<>();
        for (Pattern p : new Pattern[]{CoordsMenu.LABELED, CoordsMenu.TRIPLE}) {
            Matcher m = p.matcher(plain);
            while (m.find()) {
                String v = CoordsMenu.normalize(m);
                if (v == null) continue;
                boolean overlap = false;
                for (Span o : spans) if (m.start() < o.end && m.end() > o.start) { overlap = true; break; }
                if (!overlap) spans.add(new Span(m.start(), m.end(), v));
            }
        }
        spans.sort((a, b) -> a.start - b.start);
        return spans;
    }

    /** Координаты становятся чуть сероватыми, ЛКМ копирует их, ПКМ открывает меню (см. ChatScreenMixin). */
    private Component markCoords(Component text) {
        String plain = text.getString();
        List<Span> spans = findCoords(plain);
        if (spans.isEmpty()) return text;
        MutableComponent out = Component.empty();
        AtomicInteger off = new AtomicInteger();
        text.visit((style, s) -> {
            int segStart = off.get(), segEnd = segStart + s.length();
            int pos = segStart;
            for (Span sp : spans) {
                if (sp.end <= pos || sp.start >= segEnd) continue;
                int a = Math.max(sp.start, pos), b = Math.min(sp.end, segEnd);
                if (a > pos) out.append(Component.literal(plain.substring(pos, a)).setStyle(style));
                TextColor c = style.getColor();
                int gray = mix(c == null ? 0xFFFFFF : c.getValue(), 0x7F858F, 0.5);
                Style st = style.withColor(gray)
                        .withClickEvent(Compat.copyToClipboard(sp.value))
                        .withHoverEvent(Compat.showText(
                                Component.literal(sp.value + "\nЛКМ — копировать\nПКМ — меню действий").withStyle(ChatFormatting.GRAY)));
                out.append(Component.literal(plain.substring(a, b)).setStyle(st));
                pos = b;
            }
            if (pos < segEnd) out.append(Component.literal(plain.substring(pos, segEnd)).setStyle(style));
            off.set(segEnd);
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }
}
