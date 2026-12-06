package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.FightLog;
import dev.ocl.client.util.Toasts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** QuickReport: после смерти в чат приходит кликабельная кнопка «пожаловаться» на убийцу-игрока. */
public class QuickReportModule extends Module {
    public static QuickReportModule INSTANCE;

    private final TextSetting command = add(new TextSetting("Команда жалобы ({player} — ник убийцы)", "/report {player}", 64));
    private final BoolSetting notify = add(new BoolSetting("Уведомление с ником убийцы", true));

    public QuickReportModule() {
        super("QuickReport", "Кликабельная кнопка жалобы на убийцу сразу после смерти (клик работает при открытом чате)", Category.UTIL);
        INSTANCE = this;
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

        MutableComponent button = Component.literal("[Пожаловаться]").setStyle(net.minecraft.network.chat.Style.EMPTY
                .withColor(ChatFormatting.RED).withBold(true)
                .withClickEvent(Compat.runCommand(cmd))
                .withHoverEvent(Compat.showText(Component.literal(cmd))));
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) {
            Mc26.chat(Component.literal("Вас убил " + killer + " ").withStyle(ChatFormatting.GRAY).append(button));
        }
        if (m.notify.get()) Toasts.push("Вас убил " + killer + " — жалоба в чате");
    }

    /** Ник игрока из последних ударов (с конца): убивает чаще всего он, но смерть могла быть от падения после удара. */
    private String findPlayerKiller(FightLog.Report r) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) return null;
        for (int i = r.hits.size() - 1; i >= 0; i--) {
            String a = r.hits.get(i).attacker;
            if (a == null || a.isEmpty() || a.equals(ChatUtil.myName())) continue;
            if (mc.getConnection().getPlayerInfo(a) != null) return a;
        }
        return null;
    }
}
