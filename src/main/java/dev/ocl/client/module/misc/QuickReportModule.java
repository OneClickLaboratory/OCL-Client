package dev.ocl.client.module.misc;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.FightLog;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** QuickReport: после смерти в чат приходит кликабельная кнопка «пожаловаться» на убийцу-игрока. */
public class QuickReportModule extends Module {
    public static QuickReportModule INSTANCE;

    private final TextSetting command = add(new TextSetting("Команда жалобы ({player} — ник убийцы)", "/report {player}", 64));
    private final BoolSetting notify = add(new BoolSetting("Уведомление с ником убийцы", true));

    public QuickReportModule() {
        super("QuickReport", "Кликабельная кнопка жалобы на убийцу сразу после смерти (клик работает при открытом чате)", Category.UTIL);
        INSTANCE = this;
    }

    /** Команда жалобы на игрока по настройке модуля (по умолчанию /report ник). Нужна и колесу взаимодействия. */
    public static String reportCommand(String player) {
        QuickReportModule m = INSTANCE;
        String raw = m != null ? m.command.get() : "/report {player}";
        String cmd = raw.trim().replace("{player}", player);
        return cmd.startsWith("/") ? cmd : "/" + cmd;
    }

    /** Вызывается из FightLog в момент смерти. */
    public static void onReport(FightLog.Report r) {
        QuickReportModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return;
        String killer = m.findPlayerKiller(r);
        if (killer == null) return;

        String cmd = m.command.get().trim().replace("{player}", killer);
        if (cmd.isEmpty()) return;
        if (!cmd.startsWith("/")) cmd = "/" + cmd;

        MutableText button = Text.literal("[Пожаловаться]").setStyle(net.minecraft.text.Style.EMPTY
                .withColor(Formatting.RED).withBold(true)
                .withClickEvent(Compat.runCommand(cmd))
                .withHoverEvent(Compat.showText(Text.literal(cmd))));
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud != null) {
            mc.inGameHud.getChatHud().addMessage(Text.literal("Вас убил " + killer + " ").formatted(Formatting.GRAY).append(button));
        }
        if (m.notify.get()) Toasts.push("Вас убил " + killer + " — жалоба в чате");
    }

    /** Ник игрока из последних ударов (с конца): убивает чаще всего он, но смерть могла быть от падения после удара. */
    private String findPlayerKiller(FightLog.Report r) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getNetworkHandler() == null) return null;
        for (int i = r.hits.size() - 1; i >= 0; i--) {
            String a = r.hits.get(i).attacker;
            if (a == null || a.isEmpty() || a.equals(ChatUtil.myName())) continue;
            if (mc.getNetworkHandler().getPlayerListEntry(a) != null) return a;
        }
        return null;
    }
}
