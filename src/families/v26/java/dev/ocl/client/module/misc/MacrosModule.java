package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ocl.client.gui.RowsEditorScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** Макросы на клавиши и автоответы на сообщения в чате. Всё клиентское: просто отправляет обычные сообщения. */
public class MacrosModule extends Module {
    public static MacrosModule INSTANCE;

    public static class Data {
        public List<String[]> macros = new ArrayList<>();
        public List<String[]> replies = new ArrayList<>();
    }

    private record Pending(long runAt, String text) {}

    private final BoolSetting macrosOn = add(new BoolSetting("Макросы на клавиши", true));
    private final BoolSetting autoOn = add(new BoolSetting("Автоответы", true));
    private final NumberSetting ruleCd = add(new NumberSetting("Пауза правила (с)", 10, 2, 120, 1));
    private final NumberSetting delay = add(new NumberSetting("Задержка ответа (тики)", 20, 5, 100, 5));

    private Data data;
    private final Map<Integer, Boolean> down = new HashMap<>();
    private final Map<String, Integer> keyCache = new HashMap<>();
    private final Map<String, Long> ruleLast = new HashMap<>();
    private final List<Pending> queue = new ArrayList<>();
    private final List<Long> sent = new ArrayList<>();
    private long tick;

    public MacrosModule() {
        super("Макросы и автоответы", "Клавиши с готовыми сообщениями и автоответы в чате", Category.UTIL);
        INSTANCE = this;
        data = DataStore.load("macros.json", new TypeToken<Data>() {}.getType(), new Data());
        if (data.macros == null) data.macros = new ArrayList<>();
        if (data.replies == null) data.replies = new ArrayList<>();
        add(new ButtonSetting("Макросы…", () -> Mc26.setScreen(new RowsEditorScreen(Mc26.screen(), "Макросы",
                "Клавиша: G, F6, keypad.1, left.shift. Текст: сообщение или /команда. {x} {y} {z} {me}",
                new String[]{"Клавиша", "Текст / команда"}, data.macros, this::save))));
        add(new ButtonSetting("Автоответы…", () -> Mc26.setScreen(new RowsEditorScreen(Mc26.screen(), "Автоответы",
                "Если в чате встретился триггер (без учёта регистра), отправится ответ. {me} — твой ник",
                new String[]{"Триггер", "Ответ"}, data.replies, this::save))));
    }

    private void save() { DataStore.save("macros.json", data); }

    private int parseKey(String s) {
        if (s == null || s.isBlank()) return -1;
        return keyCache.computeIfAbsent(s, k -> {
            try {
                return InputConstants.getKey("key.keyboard." + k.trim().toLowerCase(Locale.ROOT).replace(' ', '.')).getValue();
            } catch (Exception e) {
                return -1;
            }
        });
    }

    /** Вызывается из миксина чата для каждого входящего сообщения. */
    public static void onIncoming(String plain) {
        MacrosModule m = INSTANCE;
        if (m != null && m.isEnabled() && m.autoOn.get()) m.handle(plain);
    }

    private void handle(String plain) {
        if (mc.player == null || plain == null || ChatUtil.isOwn(plain)) return;
        String lower = plain.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        sent.removeIf(t -> now - t > 60_000);
        if (sent.size() >= 5 || queue.size() >= 3) return; // защита от зацикливания и спама
        for (String[] r : data.replies) {
            if (r.length < 2 || r[0] == null || r[0].isBlank() || r[1] == null || r[1].isBlank()) continue;
            if (!lower.contains(r[0].toLowerCase(Locale.ROOT))) continue;
            Long last = ruleLast.get(r[0]);
            if (last != null && now - last < ruleCd.get() * 1000) return;
            ruleLast.put(r[0], now);
            queue.add(new Pending(tick + delay.getInt(), r[1]));
            return;
        }
    }

    private void send(String text) {
        ClientPacketListener h = mc.getConnection();
        if (h == null || mc.player == null) return;
        text = text.replace("{x}", String.valueOf(mc.player.getBlockX()))
                .replace("{y}", String.valueOf(mc.player.getBlockY()))
                .replace("{z}", String.valueOf(mc.player.getBlockZ()))
                .replace("{me}", String.valueOf(ChatUtil.myName()));
        if (text.startsWith("/")) h.sendCommand(text.substring(1));
        else h.sendChat(text);
    }

    @Override
    public void onTick() {
        tick++;
        if (mc.player == null) return;
        long now = System.currentTimeMillis();
        if (!queue.isEmpty() && queue.get(0).runAt <= tick) {
            Pending p = queue.remove(0);
            send(p.text);
            sent.add(now);
        }
        if (!macrosOn.get() || Mc26.screen() != null) { down.clear(); return; }
        long win = mc.getWindow().handle();
        for (String[] m : data.macros) {
            if (m.length < 2 || m[1] == null || m[1].isBlank()) continue;
            int key = parseKey(m[0]);
            if (key < 0) continue;
            boolean d = GLFW.glfwGetKey(win, key) == GLFW.GLFW_PRESS;
            boolean was = down.getOrDefault(key, false);
            down.put(key, d);
            if (d && !was) send(m[1]);
        }
    }
}
